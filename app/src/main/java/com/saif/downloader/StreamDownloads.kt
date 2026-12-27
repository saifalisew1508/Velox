package com.saif.downloader

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Bounded transfers for direct files and clear on-demand HLS and DASH tracks. */
// Keep single-use addresses in memory. Persist transfer state independently of this cache.
internal object LiveTransfers {
    data class Links(val link:String, val page:String?, val poster:String?=null, val frame:String?=null)
    val links=java.util.Collections.synchronizedMap(object:LinkedHashMap<Long,Links>(){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Long,Links>?)=size>48
    })
}

internal fun JSONObject.runnableBy(workId: String): Boolean =
    optString("work") == workId && when (optInt("status")) {
        DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING -> true
        else -> false
    }

internal fun JSONObject.markPaused(detail: String = "Paused") {
    put("pause", false).put("status", DownloadManager.STATUS_PAUSED).put("detail", detail)
}

internal fun JSONObject.queueAs(workId: String) {
    put("work", workId).put("pause", false).put("status", DownloadManager.STATUS_PENDING)
        .put("detail", "Queued")
}

internal fun JSONObject.pauseForSystemStop(workId: String, reason: Int, startDenied: Boolean) {
    if (!runnableBy(workId)) return
    when {
        optBoolean("pause") -> markPaused()
        reason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT ->
            markPaused("Background time limit reached. Open Velox and resume.")
        startDenied -> markPaused("Android blocked background work. Open Velox and resume.")
    }
}

private class TransferStillClosing : IllegalStateException()

class StreamStore(private val context: Context) {
    private val prefs=context.getSharedPreferences("stream_jobs",Context.MODE_PRIVATE)
    companion object {
        private val lock = Any()
        private val secrets = TransferSecrets()
        private val active = mutableMapOf<String, TransferControl>()
    }

    // Admission and pause share the record lock. A redelivered or obsolete request
    // must not open the network or touch a destination after Pause/Resume.
    internal fun begin(id: Long, workId: String, control: TransferControl): JSONObject? = synchronized(lock) {
        val job = get(id) ?: return@synchronized null
        if (!job.runnableBy(workId)) return@synchronized null
        if (workId in active) throw TransferStillClosing()
        if (job.optBoolean("pause")) {
            job.markPaused()
            check(put(id, job))
            return@synchronized null
        }
        active[workId] = control
        job
    }

    internal fun end(id: Long, workId: String, reason: Int, startDenied: Boolean) = synchronized(lock) {
        active.remove(workId)
        val job = get(id) ?: return@synchronized
        if (!job.runnableBy(workId)) return@synchronized
        job.pauseForSystemStop(workId, reason, startDenied)
        if (job.optInt("status") == DownloadManager.STATUS_PAUSED) check(put(id, job))
    }
    // Called on first read of a legacy row, including worker redelivery before
    // the UI opens. Never replace the previous row if encryption fails.
    private fun readRecord(id: Long, raw: String): JSONObject {
        val saved = JSONObject(raw)
        return try {
            if (secrets.legacy(saved)) {
                val converted = secrets.encode(id, saved)
                check(prefs.edit().putString(id.toString(), converted).commit())
                secrets.decode(id, JSONObject(converted))
            } else secrets.decode(id, saved)
        } catch (_: Exception) {
            // The output URI and progress are still usable without the source.
            // Keep the original ciphertext for recovery, never write a blank URL.
            val visible = JSONObject(raw)
            if (visible.runnableBy(visible.optString("work"))) {
                visible.markPaused("Download key unavailable. Unlock the device and resume.")
                if (!secrets.legacy(visible)) prefs.edit().putString(id.toString(), visible.toString()).commit()
            }
            for (key in listOf("url", "audioTrack", "referer", "userAgent", "dashKey", "validator")) visible.remove(key)
            visible.put("sourceLocked", true)
        }
    }

    fun get(id: Long): JSONObject? = synchronized(lock) {
        prefs.getString(id.toString(), null)?.let { readRecord(id, it) }
    }

    fun put(id: Long, record: JSONObject): Boolean = synchronized(lock) {
        check(!record.optBoolean("sourceLocked")) { "Download key unavailable. Unlock the device and retry." }
        val encoded = secrets.encode(id, record)
        if (record.optBoolean("private") && record.optInt("status") == DownloadManager.STATUS_SUCCESSFUL) {
            LiveTransfers.links.remove(id)
            PlayerFiles.pending.remove(id)
        }
        prefs.edit().putString(id.toString(), encoded).commit()
    }
    fun update(id:Long,block:(JSONObject)->Unit)=synchronized(lock){
        val record=get(id)?:return@synchronized
        block(record);put(id,record)
    }
    private val cachedRows=mutableMapOf<Long,Pair<String,Transfer>>()
    fun list():List<Transfer> = synchronized(lock) {
        val data=prefs.all
        cachedRows.keys.removeAll{it.toString() !in data}
        data.mapNotNull{(key,raw)->
            val id=key.toLongOrNull()?:return@mapNotNull null
            if(raw !is String)return@mapNotNull null
            cachedRows[id]?.takeIf{it.first==raw}?.let{return@mapNotNull it.second}
            val j = readRecord(id, raw)
            // Process death between storing a pause request and closing its worker.
            if (j.optBoolean("pause") && j.optString("work") !in active && j.runnableBy(j.optString("work"))) {
                j.markPaused()
                check(put(id, j))
            }
            val hidden = j.optBoolean("private")
            val source = j.optString("url")
            Transfer(id,j.optString("title"),if (hidden) "" else source,j.optString("mime","video/mp2t"),j.optInt("status",DownloadManager.STATUS_PENDING),
                0,j.optLong("bytes"),j.optLong("total",-1),!j.optBoolean("player")&&!j.optBoolean("file"),j.optString("detail").takeIf{it.isNotBlank()},
                !j.optBoolean("restartRequired") && (j.has("trackSet") ||
                    (j.has("output") && j.optLong("bytes")>0 && (j.optInt("next")>0 || j.optString("validator").isNotEmpty()))),
                site=if (hidden) "" else j.optString("site"),icon=if (hidden) "" else j.optString("icon"),
                qualities=j.qualityChoices(), privateDownload=hidden,
                hasRecoveryLink=source.isNotBlank() || LiveTransfers.links[id] != null,
                httpDownload=usesHttp(j.optString("url"),j.optString("audioTrack"),
                    PlayerFiles.pending[id], LiveTransfers.links[id]?.link)).also {
                    if (!j.optBoolean("sourceLocked")) cachedRows[id] = (prefs.getString(key, null) ?: raw) to it
                }
        }
    }
    fun source(id:Long,page:String?,icon:String?){
        val host=page?.let{Uri.parse(it).host}?:return
        val logo=icon?.let{Uri.parse(it)}?.takeIf{it.scheme=="https" && it.host==host && it.userInfo==null}
        update(id){it.put("site",host).put("icon",logo?.buildUpon()?.clearQuery()?.fragment(null)?.build()?.toString())}
    }
    fun enqueue(url:String,title:String,headers:MediaRequestContext=MediaRequestContext()):Long {
        require(validatedUrl(url)!=null){"Invalid stream URL"}
        headers.audioTrack?.let{require(validatedUrl(it)!=null){"Invalid audio URL"}}
        val id=synchronized(lock){var id=-System.currentTimeMillis();while(get(id)!=null)id--;id}
        val request=work(id)
        check(put(id,JSONObject().put("private",headers.privateMode).put("url",url).put("title",safeFileName(title.ifBlank{"Video"}))
            .put("dashKey",headers.dashKey).put("audioTrack",headers.audioTrack).put("directPair",headers.directPair)
            .put("location",AppSettings(context).destination()).put("referer",publicOrigin(headers.referer)).put("userAgent",headers.userAgent).put("work",request.id.toString()).put("status",DownloadManager.STATUS_PENDING))) { "Could not securely record transfer" }
        WorkManager.getInstance(context).enqueue(request)
        return id
    }
    fun enqueueAttachment(response:org.mozilla.geckoview.WebResponse,name:String,mime:String,length:Long,page:String?=null,icon:String?=null,privateMode:Boolean=false){
        val settings=AppSettings(context)
        val id=synchronized(lock){
            var key=-System.currentTimeMillis()
            while(get(key)!=null)key--
            key
        }
        // The connection is already open. Do not wait for a new network constraint.
        val request=requestFor(id).build()
        val job=JSONObject().put("private",privateMode).put("file",true).put("attachment",true).put("title",name).put("mime",mime)
            .put("total",length).put("location",settings.destination()).put("folder",settings.destinationLabel())
            .put("work",request.id.toString()).put("status",DownloadManager.STATUS_PENDING)
        LiveTransfers.links[id]=LiveTransfers.Links(response.uri, page.takeUnless { privateMode })
        Attachments.register(id,response)
        try{
            check(put(id,job)){"Could not record transfer"}
            if(!privateMode)source(id,page,icon)
            settings.markQueued(id)
            WorkManager.getInstance(context).enqueue(request).result.get()
        }catch(e:Exception){
            Attachments.close(id)
            update(id){it.put("status",DownloadManager.STATUS_FAILED).put("detail","Could not schedule file download")}
            throw e
        }
    }
    fun enqueueFile(url:String,name:String,mime:String?,location:String,headers:MediaRequestContext):Long{
        val id=synchronized(lock){var key=-System.currentTimeMillis();while(get(key)!=null)key--;key}
        val request=work(id)
        check(put(id,JSONObject().put("private",headers.privateMode).put("file",true).put("url",url).put("title",name).put("mime",mime?:"application/octet-stream")
            .put("location",location).put("referer",publicOrigin(headers.referer)).put("userAgent",headers.userAgent)
            .put("work",request.id.toString()).put("status",DownloadManager.STATUS_PENDING))) { "Could not securely record transfer" }
        WorkManager.getInstance(context).enqueue(request)
        return id
    }
    fun enqueuePlayer(item:MediaLinkResult):Long{
        val id=synchronized(lock){var key=-System.currentTimeMillis();while(get(key)!=null)key--;key}
        val request=work(id)
        val title=safeFileName(item.title.substringBefore('?').ifBlank{"Video"}).take(42)+(item.fileQuality()?.let{" "+it+"p"}?:"")
        PlayerFiles.pending[id]=item.url
        check(put(id,JSONObject().put("private",item.request.privateMode).put("player",true).put("title",title).put("mime","video/mp4")
            .put("location",AppSettings(context).destination()).put("work",request.id.toString()).put("status",DownloadManager.STATUS_PENDING))) { "Could not securely record transfer" }
        WorkManager.getInstance(context).enqueue(request)
        return id
    }
    private fun requestFor(id: Long) = OneTimeWorkRequestBuilder<StreamWorker>()
        .setInputData(workDataOf("id" to id))
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)

    private fun work(id: Long) = requestFor(id)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(
                if(AppSettings(context).wifiOnly)NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .build()

    fun recover(id:Long,restart:Boolean)=synchronized(lock){
        val job=get(id)?:error("Download no longer exists")
        check(job.optInt("status")==DownloadManager.STATUS_FAILED){"Download is no longer failed"}
        check(!job.optBoolean("sourceLocked")) { "Unable to unlock the download source" }
        val link=job.optString("url").ifBlank{LiveTransfers.links[id]?.link.orEmpty()}
        check(validatedUrl(link)!=null){"Reopen the source page to obtain a fresh download link"}
        val request=work(id)
        if(restart){
            job.optString("output").takeIf{it.isNotBlank()}?.let{removeOutput(context,Uri.parse(it))}
            trackDirectory(context.cacheDir, id).deleteRecursively()
            listOf("output","identity","next","validator","bytes","total","restartRequired","paired","trackSet","Video","Audio","hlsKey","hlsChoices").forEach{job.remove(it)}
            if(job.optBoolean("player"))PlayerFiles.pending[id]=link
        }else check(!job.optBoolean("restartRequired") && (job.has("trackSet") || (job.has("output") && job.optLong("bytes")>0))){"No saved partial file"}
        job.put("recover",true).put("pause",false).put("work",request.id.toString())
            .put("status",DownloadManager.STATUS_PENDING).put("detail","Queued")
        check(put(id,job))
        try { WorkManager.getInstance(context).enqueue(request).result.get() }
        catch(e:Exception){update(id){it.put("status",DownloadManager.STATUS_FAILED).put("detail","Could not queue transfer")};throw e}
        Unit
    }

    fun pause(id: Long) {
        val running = synchronized(lock) {
            val job = get(id) ?: return
            if (job.optInt("status") != DownloadManager.STATUS_RUNNING) return
            val control = active[job.optString("work")]
            val segmented = !job.optBoolean("file") && !job.optBoolean("player") && !job.optBoolean("paired")
            if (control == null) job.markPaused()
            else job.put("pause", true).put("detail", if (segmented) "Pausing after current segments" else "Pausing…")
            check(put(id, job)) { "Could not save pause" }
            control?.takeUnless { segmented }
        }
        running?.stop()
    }

    fun resume(id: Long, qualityKey: String? = null) = synchronized(lock) {
        val job = get(id) ?: error("Transfer no longer exists")
        check(job.optInt("status") == DownloadManager.STATUS_PAUSED) { "Transfer is not paused" }
        check(!job.optBoolean("sourceLocked")) { "Download key unavailable. Unlock the device and resume." }
        val previousChoices = job.optJSONArray("hlsChoices")
        job.chooseQuality(qualityKey)
        val link = job.optString("url").ifBlank { PlayerFiles.pending[id] ?: LiveTransfers.links[id]?.link.orEmpty() }
        if (validatedUrl(link) == null) {
            job.put("status", DownloadManager.STATUS_FAILED)
                .put("detail", "Session link expired. Reopen the website for a new link.")
            check(put(id, job))
            return@synchronized
        }
        val request = work(id)
        if (job.optBoolean("player")) PlayerFiles.pending[id] = link
        if (job.optBoolean("attachment")) job.put("recover", true)
        job.queueAs(request.id.toString())
        check(put(id, job)) { "Could not save resume" }
        try {
            WorkManager.getInstance(context).enqueue(request).result.get()
        } catch (e: Exception) {
            if (previousChoices != null) job.put("hlsChoices", previousChoices)
            job.markPaused("Could not queue transfer. Try again.")
            check(put(id, job))
            throw e
        }
        Unit
    }
    fun remove(id:Long) {
        LiveTransfers.links.remove(id)
        Attachments.close(id)
        PlayerFiles.pending.remove(id)
        val record=get(id)?:return
        if(record.optInt("status")==DownloadManager.STATUS_SUCCESSFUL){
            record.optString("output").takeIf{it.isNotBlank()}?.let{removeOutput(context,Uri.parse(it))}
            record.remove("output")
        }
        synchronized(lock){secrets.forget(id);prefs.edit().remove(id.toString()).commit()}
        synchronized(lock) { active[record.optString("work")] }?.stop()
        trackDirectory(context.cacheDir, id).deleteRecursively()
        record.optString("work").takeIf{it.isNotBlank()}?.let{WorkManager.getInstance(context).cancelWorkById(UUID.fromString(it))}
        record.optString("output").takeIf{it.isNotBlank()}?.let{runCatching{removeOutput(context,Uri.parse(it))}}
    }
    fun open(id:Long) {
        val j=get(id)?:error("Stream file unavailable")
        val uri=j.optString("output").takeIf{it.isNotBlank()}?.let(Uri::parse)?:error("Stream file unavailable")
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,j.optString("mime","video/mp2t")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}

internal data class MediaPart(val url:String,val range:LongRange?=null){
    fun identity()=if(range==null)url else "$url ${range.first}-${range.last}"
}
internal data class ClearPlaylist(val parts:List<MediaPart>,val init:MediaPart?){
    val segments get()=parts.map{it.url}
    fun ordered()=listOfNotNull(init)+parts
}
private fun byteSpan(spec:String,implicit:Long?):LongRange{
    val length=spec.substringBefore('@').toLongOrNull()?:error("Invalid byte count")
    val start=if('@' in spec)spec.substringAfter('@').toLongOrNull() else implicit
    require(start!=null && start>=0 && length>0 && length<=Long.MAX_VALUE-start){"Invalid byte range"}
    return start until start+length
}
internal fun parseClearVodHls(text:String,base:String):ClearPlaylist {
    val lines=text.lineSequence().map{it.trim()}.filter{it.isNotEmpty()}.toList()
    require(lines.firstOrNull()=="#EXTM3U"){"Not an HLS playlist"}
    require(lines.any{it=="#EXT-X-ENDLIST"}){"Live streams cannot be saved as a completed video"}
    require(lines.none{it.startsWith("#EXT-X-STREAM-INF")||it.startsWith("#EXT-X-MEDIA:")}){"Select a single muxed video quality"}
    require(lines.none(::encryptedHls)){"Encrypted stream not supported"}
    require(lines.none{it.startsWith("#EXT-X-DISCONTINUITY")||it.startsWith("#EXT-X-GAP")}){"This playlist requires a more advanced muxer"}
    require(lines.any{it.startsWith("#EXTINF:")}){"No media segments"}
    fun resolve(value:String)=resolveMediaRedirect(base,value)?:error("Invalid media URL")
    val maps=lines.filter{it.startsWith("#EXT-X-MAP:")}
    require(maps.distinct().size<=1){"Multiple initialization sections are unsupported"}
    val init=maps.firstOrNull()?.let{
        val map=hlsAttributes(it)
        MediaPart(resolve(map["URI"]?:error("Invalid initialization section")),map["BYTERANGE"]?.let{spec->byteSpan(spec,null)})
    }
    val parts=mutableListOf<MediaPart>()
    var range:String?=null
    for(line in lines){
        if(line.startsWith("#EXT-X-BYTERANGE:")){
            require(range==null){"Duplicate byte range"}
            range=line.substringAfter(':')
        }else if(!line.startsWith("#")){
            val url=resolve(line)
            val implicit=parts.lastOrNull()?.takeIf{it.url==url}?.range?.last?.plus(1L)
            parts+=MediaPart(url,range?.let{byteSpan(it,implicit)})
            range=null
        }
    }
    require(range==null&&parts.size==lines.count{it.startsWith("#EXTINF:")}){"Missing media segment"}
    require(parts.isNotEmpty()&&parts.size<=30000){"Invalid segment count"}
    return ClearPlaylist(parts,init)
}

// Fetch a bounded batch in parallel. awaitAll preserves the playlist order.
internal suspend fun <I,T> orderedBatch(items:List<I>,fetch:suspend (I)->T):List<T> = coroutineScope {
    require(items.size<=3)
    items.map{link->async(Dispatchers.IO){fetch(link)}}.awaitAll()
}

internal fun playlistIdentity(links:List<String>):String =
    MessageDigest.getInstance("SHA-256").digest(links.joinToString("\n").toByteArray())
        .joinToString(""){"%02x".format(it)}

internal fun resumeIndex(samePlaylist:Boolean,index:Int,count:Int,recorded:Long,actual:Long):Int =
    if(samePlaylist && index in 1 until count && actual>0 && recorded==actual)index else 0

class StreamWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    private val control = TransferControl()
    private val workerParamsId=params.id
    private fun systemStopReason(): Int =
        if (Build.VERSION.SDK_INT >= 35) stopReason else WorkInfo.STOP_REASON_NOT_STOPPED
    private val store=StreamStore(context)
    private val id=inputData.getLong("id",0)
    private val requestContext by lazy { val j=store.get(id);MediaRequestContext(j?.optString("referer")?.takeIf{it.isNotBlank()},j?.optString("userAgent")?.takeIf{it.isNotBlank()}) }
    private fun disconnect(connection: HttpURLConnection) {
        control.forget(connection)
        connection.disconnect()
    }

    private fun connection(url:String,offset:Long=0,key:String="",span:LongRange?=null):HttpURLConnection {
        var current=validatedUrl(url)?:error("Invalid URL")
        repeat(5){
            val c=URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects=false;c.connectTimeout=15000;c.readTimeout=20000
            c.useCaches = false
            requestContext.headers(current).forEach{(name,value)->c.setRequestProperty(name,value)}
            c.setRequestProperty("Accept-Encoding","identity")
            if(span!=null)c.setRequestProperty("Range","bytes=${span.first}-${span.last}")
            else if(offset>0){
                c.setRequestProperty("Range","bytes=$offset-")
                c.setRequestProperty("If-Range",key)
            }
            control.track(c) { c.disconnect() }
            val code=try{networkRead { c.responseCode }}catch(e:Exception){disconnect(c);throw e}
            if(code in 300..399){
                val next=c.getHeaderField("Location");disconnect(c)
                current=resolveMediaRedirect(current,next)?:error("Invalid redirect")
            } else {
                if(code !in 200..299){disconnect(c);throw MediaHttpException(code)}
                return c
            }
        }
        error("Too many redirects")
    }
    private fun manifest(url:String):Pair<String,String>{
        val c=connection(url)
        try{val data=networkRead { c.inputStream }.use{input->
            val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
            while(true){val n=networkRead { input.read(buf) };if(n<0)break;require(out.size()+n<=2*1024*1024){"Playlist too large"};out.write(buf,0,n)}
            checkBodyLength(out.size().toLong(), c.contentLengthLong)
            out.toString("UTF-8")
        };return data to c.url.toString()}finally{disconnect(c)}
    }
    private suspend fun fetchSegment(part:MediaPart,folder:File,ts:Boolean):File {
        val file=File.createTempFile("chunk-", ".part",folder)
        val range=part.range
        val c=connection(part.url,span=range)
        try{
            if(range!=null){
                val reply=c.getHeaderField("Content-Range").orEmpty()
                require(c.responseCode==206&&reply.startsWith("bytes ${range.first}-${range.last}/",true)){
                    "Server did not return the requested media range"
                }
            }else if(c.responseCode==206)require(fullFileRange(c.getHeaderField("Content-Range"))!=null){"Only part of the track was returned"}
            val type=c.contentType.orEmpty().lowercase()
            require(!type.startsWith("text/html") && !type.contains("json") && (!type.startsWith("text/") || ts)){"Invalid segment response"}
            networkRead { c.inputStream }.use{input->file.outputStream().use{out->
                val buf=ByteArray(64*1024)
                while(true){
                    currentCoroutineContext().ensureActive()
                    control.checkRunning()
                    val n=networkRead { input.read(buf) }
                    if(n<0)break
                    if(n==0)continue
                    if(ts && out.channel.position()==0L)require((buf[0].toInt() and 255)==0x47){"Invalid MPEG-TS segment"}
                    out.write(buf,0,n)
                }
            }}
            if (range != null) checkBodyLength(file.length(), range.last - range.first + 1)
            checkBodyLength(file.length(), c.contentLengthLong)
            return file
        }finally{disconnect(c)}
    }
    // Never pass a remote playlist or a server-controlled filename to FFmpeg.
    private suspend fun muxMp4(folder:File,video:ClearPlaylist,audio:ClearPlaylist?,direct:Boolean):File{
        folder.deleteRecursively()
        check(folder.mkdirs()){"Cannot create track cache"}
        val tracks = TrackCache(
            trackDirectory(applicationContext.cacheDir, id), store, id, control,
            { url, offset, key -> connection(url, offset, key) }, ::disconnect
        ) { part -> fetchSegment(part, folder, false) }
        tracks.prepare(video, audio)
        val picture = tracks.save("Video", video)
        val sound = audio?.let { tracks.save("Audio", it) }
        control.checkRunning()
        currentCoroutineContext().ensureActive()
        store.update(id){it.put("detail","Combining video and audio")}
        val output=File(folder,"joined.mp4")
        val formats=if(direct)"mov" else "mov,mpegts,aac,mp3,ac3,eac3"
        val inputs=arrayOf("-protocol_whitelist","file","-format_whitelist",formats)
        val extra=if(sound==null)emptyArray<String>() else arrayOf(*inputs,"-i",sound.absolutePath)
        val audioMap=if(sound==null)"0:a:0?" else "1:a:0"
        fun mux(codec:String):Boolean{
            val session=com.arthenica.ffmpegkit.FFmpegSession.create(arrayOf(
                "-v","error","-nostdin","-y",*inputs,"-i",picture.absolutePath,
                *extra,"-map","0:v:0","-map",audioMap,"-c:v","copy","-c:a",codec,
                "-movflags","+faststart","-f","mp4",output.absolutePath))
            // Track the specific native session, never cancel other conversions.
            control.track(session) { session.cancel() }
            try {
                control.checkRunning()
                com.arthenica.ffmpegkit.FFmpegKitConfig.ffmpegExecute(session)
                control.checkRunning()
                return com.arthenica.ffmpegkit.ReturnCode.isSuccess(session.returnCode) && output.length() > 0
            } finally {
                control.forget(session)
            }
        }
        val copied=mux("copy")
        currentCoroutineContext().ensureActive()
        control.checkRunning()
        check(copied || mux("aac")){
            "Cannot combine these tracks into MP4. Try another quality."
        }
        control.checkRunning()
        return output
    }
    private fun foreground(title:String):ForegroundInfo {
        val manager=applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("stream_downloads","Video downloads",NotificationManager.IMPORTANCE_LOW))
        val note=NotificationCompat.Builder(applicationContext,"stream_downloads").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText("Downloading").setOngoing(true).setProgress(0,0,true).build()
        return if(Build.VERSION.SDK_INT>=29)ForegroundInfo(id.hashCode(),note,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)else ForegroundInfo(id.hashCode(),note)
    }
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val record = try {
            store.begin(id, workerParamsId.toString(), control)
        } catch (_: TransferStillClosing) {
            return@withContext Result.retry()
        } ?: return@withContext Result.success()
        val recovering=record.optBoolean("recover")
        val resolver=applicationContext.contentResolver
        var output:Uri?=record.optString("output").takeIf{it.isNotBlank()}?.let(Uri::parse)
        val folder=File(applicationContext.cacheDir,"stream-"+workerParamsId)
        // CoroutineWorker.onStopped is final. Closing the socket in a child also
        // interrupts blocking network reads when WorkManager cancels the parent.
        val closer = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                control.stop()
            }
        }
        var startDenied = false
        try {
            try {
                setForeground(foreground(if (record.optBoolean("private")) "Private download" else record.optString("title")))
            } catch (failure: Exception) {
                if (Build.VERSION.SDK_INT < 31 || generateSequence<Throwable>(failure) { it.cause }
                        .none { it is android.app.ForegroundServiceStartNotAllowedException }) throw failure
                startDenied = true
                return@withContext Result.success()
            }
            if(record.optBoolean("attachment") && !recovering && output==null){
                output?.let{runCatching{removeOutput(applicationContext,it)}}
                output=null
                Attachments.write(applicationContext,store,id,record,control)
                return@withContext Result.success()
            }
            if(record.optBoolean("file") || (record.optBoolean("player") && output!=null)){
                store.update(id) { it.put("status", DownloadManager.STATUS_RUNNING).put("detail", "Connecting") }
                control.checkRunning()
                val old=output
                val key=record.optString("validator")
                val offset=if(old==null)0L else resolver.openFileDescriptor(old,"r")?.use{it.statSize}?:-1L
                checkOffset(offset, record.optLong("total", -1), key)
                val link=record.optString("url").ifBlank{PlayerFiles.pending[id] ?: LiveTransfers.links[id]?.link?:error("Link expired. Reopen source page.")}
                check(validatedUrl(link)!=null){"Original link unavailable"}
                val c=connection(link,offset,key)
                try{
                    val tag = c.transferValidator()
                    val total = c.transferLength(offset, record.optLong("total", -1), key, tag)
                    val declared=record.getString("mime")
                    val reported=c.contentType?.substringBefore(';')?.trim()
                    val mime=reported?.takeUnless{it.equals("application/octet-stream",true)}?:declared
                    if(record.getString("mime").substringBefore('/') in listOf("video","audio","image")){
                        check(!mime.startsWith("text/",true)&&!mime.contains("json",true)){"Expected media, received a web page"}
                    }
                    check(!mime.startsWith("text/html",true)||record.optString("mime").startsWith("text/html")){"Server returned a webpage"}
                    val filename=if(old==null)responseFileName(record.getString("title"),mime,c.url.toString(),c.getHeaderField("Content-Disposition"),declared) else record.getString("title")
                    val dest=old?:createOutput(applicationContext,record.getString("location"),filename,mime)
                    output=dest
                    store.update(id){it.put("title",filename).put("output",dest.toString()).put("status",DownloadManager.STATUS_RUNNING).put("mime",mime).put("detail","Downloading").put("validator", tag ?: key.takeIf { offset > 0 }).put("total",total).put("bytes",offset)}
                    var bytes=offset
                    var last=0L
                    networkRead { c.inputStream }.use{input->
                        val stream=if(old==null)checkNotNull(resolver.openOutputStream(dest,"wt")) else {
                            val fd=checkNotNull(resolver.openFileDescriptor(dest,"rw"))
                            android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd).also{ out->
                                try{check(out.channel.size()==offset);out.channel.position(offset)}
                                catch(e:Exception){out.close();throw e}
                            }
                        }
                        stream.use{out->
                        val buf=ByteArray(65536)
                        while(true){
                            currentCoroutineContext().ensureActive()
                            control.checkRunning()
                            val n=networkRead { input.read(buf) }
                            if(n<0)break
                            out.write(buf,0,n);bytes+=n
                            val now=android.os.SystemClock.elapsedRealtime()
                            if(now-last>800){last=now;store.update(id){it.put("bytes",bytes)}}
                        }
                    }}
                    control.checkRunning()
                    checkBodyLength(bytes, total)
                    currentCoroutineContext().ensureActive()
                    finishOutput(applicationContext,dest)
                    store.update(id){it.put("status",DownloadManager.STATUS_SUCCESSFUL).put("bytes",bytes).put("total",bytes).put("detail","")}
                    PlayerFiles.pending.remove(id)
                    return@withContext Result.success()
                }finally{disconnect(c)}
            }
            if(record.optBoolean("player")){
                output?.let{runCatching{removeOutput(applicationContext,it)}}
                output=null
                PlayerFiles.save(applicationContext,store,id,record,control)
                PlayerFiles.pending.remove(id)
                return@withContext Result.success()
            }
            store.update(id){it.put("status",DownloadManager.STATUS_RUNNING).put("detail","Reading playlist")}
            val directPair=record.optBoolean("directPair")
            var audio=record.optString("audioTrack").takeIf{it.isNotBlank()}
            var dash:DashPlan?=null
            val playlist=if(directPair){
                require(audio!=null){"Missing audio track"}
                ClearPlaylist(listOf(MediaPart(record.getString("url"))),null)
            }else{
                var raw=manifest(record.getString("url"))
                val body=raw.first.removePrefix("\uFEFF").trimStart()
                if(body.startsWith("<")){
                    val selection=record.optString("dashKey").takeIf{it.isNotBlank()}
                    val plan=DashDocument(body,raw.second).select(selection)
                    dash=plan
                    plan.video
                }else{
                    require(!record.has("dashKey")){"DASH source changed. Scan the page again."}
                    val master=parseHls(body,raw.second)?:error("Invalid media playlist")
                    require(!master.isProtected){"Encrypted stream not supported"}
                    if(master.variants.isNotEmpty()){
                        val options = hlsOptions(master.variants)
                        var selected: MediaVariant? = null
                        store.update(id) { job ->
                            if (job.optBoolean("pause")) throw TransferPaused()
                            selected = job.resolveQuality(options)
                        }
                        val variant = selected ?: return@withContext Result.success()
                        audio=variant.audioUrl?:audio
                        raw=manifest(checkNotNull(variant.url))
                    } else if (record.has("hlsKey")) {
                        throw RestartRequired("Master playlist changed. Choose Restart.")
                    }
                    parseClearVodHls(raw.first.removePrefix("\uFEFF"),raw.second)
                }
            }
            val audioUrl=audio
            if(dash!=null || audioUrl!=null){
                val sound=if(dash!=null)dash.audio else if(directPair)
                    ClearPlaylist(listOf(MediaPart(requireNotNull(audioUrl))),null)
                else {
                    val (body,base)=manifest(requireNotNull(audioUrl))
                    parseClearVodHls(body.removePrefix("\uFEFF"),base)
                }
                val joined=muxMp4(folder,playlist,sound,directPair||dash!=null)
                currentCoroutineContext().ensureActive()
                control.checkRunning()
                val filename=record.optString("title").take(140)+"-"+(-id).toString().takeLast(6)+".mp4"
                val dest=output ?: createOutput(applicationContext,record.optString("location","External storage"),filename,"video/mp4")
                output=dest
                store.update(id){it.put("output",dest.toString()).put("mime","video/mp4").put("detail","Saving MP4")}
                checkNotNull(resolver.openOutputStream(dest,"wt")).use{out->
                    joined.inputStream().use{input->
                        val buffer=ByteArray(128*1024)
                        while(true){
                            currentCoroutineContext().ensureActive()
                            control.checkRunning()
                            val n=input.read(buffer)
                            if(n<0)break
                            out.write(buffer,0,n)
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                control.checkRunning()
                finishOutput(applicationContext,dest)
                store.update(id){it.put("status",DownloadManager.STATUS_SUCCESSFUL).put("bytes",joined.length())
                    .put("total",joined.length()).put("detail","")}
                return@withContext Result.success()
            }
            if (record.has("trackSet")) throw RestartRequired("Media tracks changed. Choose Restart.")
            val mime=if(playlist.init!=null)"video/mp4"else "video/mp2t"
            val extension=if(playlist.init!=null)".mp4"else ".ts"
            val links=playlist.ordered()
            val identity=playlistIdentity(links.map{it.identity()})
            val size=output?.let{uri->runCatching{resolver.openFileDescriptor(uri,"r")?.use{it.statSize}}.getOrNull()}?:-1L
            var index = if (output == null) 0 else checkedSegmentIndex(
                identity == record.optString("identity"), record.optInt("next"), links.size,
                record.optLong("bytes"), size
            )
            folder.deleteRecursively()
            check(folder.mkdirs()){"Cannot create segment cache"}
            val filename=record.optString("title")+"-"+(-id).toString().takeLast(6)+extension
            val location=record.optString("location","External storage")
            val dest=output?:createOutput(applicationContext,location,filename,mime)
            output=dest
            var bytes=if(index==0)0L else size
            store.update(id){it.put("output",dest.toString()).put("mime",mime).put("identity",identity).put("bytes",bytes).put("next",index)}
            while(index<links.size){
                currentCoroutineContext().ensureActive()
                val batch=orderedBatch(links.subList(index,minOf(index+3,links.size))){link->
                    fetchSegment(link,folder,playlist.init==null)
                }
                checkNotNull(resolver.openOutputStream(dest,if(index==0)"wt" else "wa")).use{out->
                    for(chunk in batch){
                        currentCoroutineContext().ensureActive()
                        chunk.inputStream().use{bytes+=it.copyTo(out,64*1024)}
                        chunk.delete()
                    }
                }
                index+=batch.size
                var paused=false
                store.update(id){j->
                    j.put("next",index).put("bytes",bytes).put("detail","Segment $index / ${links.size}")
                    if(index<links.size && j.optBoolean("pause")){
                        j.put("status",DownloadManager.STATUS_PAUSED).put("detail","Paused").put("pause",false)
                        paused=true
                    }
                }
                if(paused)return@withContext Result.success()
            }
            currentCoroutineContext().ensureActive()
            require(bytes>0){"Empty stream"}
            finishOutput(applicationContext,dest)
            store.update(id){it.put("status",DownloadManager.STATUS_SUCCESSFUL).put("bytes",bytes).put("total",bytes).put("detail","")}
            Result.success()
        }catch(e:Exception){
            if (systemStopReason() == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT) {
                currentCoroutineContext().ensureActive()
                return@withContext Result.success()
            }
            val pending = store.get(id)
            if (pending != null && pending.runnableBy(workerParamsId.toString()) && pending.optBoolean("pause")) {
                if (pending.optBoolean("file") || pending.optBoolean("player")) {
                    pending.optString("output").takeIf { it.isNotBlank() }?.let { path ->
                        val actual = runCatching { resolver.openFileDescriptor(Uri.parse(path), "r")?.use { it.statSize } }.getOrNull()
                        if (actual != null && actual >= 0) store.update(id) { it.put("bytes", actual) }
                    }
                }
                return@withContext Result.success()
            }
            if (pending != null) {
                if (e is CancellationException) throw e
                currentCoroutineContext().ensureActive()
                if (!pending.runnableBy(workerParamsId.toString())) return@withContext Result.success()
            }
            val latest=store.get(id)
            val partial=latest?.optString("output")?.takeIf{it.isNotBlank()}?.let(Uri::parse)?:output
            val actual=partial?.let{uri->runCatching{resolver.openFileDescriptor(uri,"r")?.use{it.statSize}}.getOrNull()}?:-1L
            if (latest != null && retryable(e, runAttemptCount)) {
                val link = latest.optString("url").ifBlank { PlayerFiles.pending[id] ?: LiveTransfers.links[id]?.link.orEmpty() }
                if (latest.safeToReplay(actual, validatedUrl(link) != null)) {
                    store.update(id) { job ->
                        if (!job.optBoolean("pause")) {
                            if (job.optBoolean("attachment")) job.put("recover", true)
                            if ((job.optBoolean("file") || job.optBoolean("player")) && actual >= 0) {
                                job.put("bytes", actual)
                            }
                            val reason = if (e is MediaHttpException) "HTTP ${e.code}" else "Network interrupted"
                            job.put("status", DownloadManager.STATUS_PENDING)
                                .put("detail", "$reason · Retry ${runAttemptCount + 1}/$RETRY_LIMIT")
                        }
                    }
                    return@withContext Result.retry()
                }
            }
            // Do not turn a refused Range, lost grant or server error into data loss.
            // Only an explicit Restart/Delete may discard a nonempty destination.
            val keep = latest != null && partial != null && actual != 0L
            if (!keep) partial?.let { runCatching { removeOutput(applicationContext, it) } }
            if (e is CancellationException) throw e
            store.update(id) {
                if (it.optBoolean("pause") || !it.runnableBy(workerParamsId.toString())) return@update
                PlayerFiles.pending.remove(id)
                if (e is RestartRequired || (e is MediaHttpException && e.code == 416)) {
                    it.put("restartRequired", true)
                }
                if (!keep) {
                    it.remove("output")
                    if (!it.has("trackSet")) it.put("bytes", 0)
                } else if (actual > 0 && (it.optBoolean("player") || it.optBoolean("file"))) {
                    it.put("bytes", actual)
                }
                it.put("status",DownloadManager.STATUS_FAILED).put("detail",if(record.optBoolean("attachment") && !recovering)when(e){
                is SecurityException->"Folder permission lost. Choose the folder again."
                is java.io.IOException->"Transfer interrupted. Check storage and connection."
                else->e.message?.take(140)?:"File transfer failed"
            } else if(e is MediaHttpException)mediaHttpFailure(e.code) else if(record.optBoolean("player")&&e !is IllegalStateException&&e !is IllegalArgumentException)"Video transfer interrupted" else e.message?.take(180)?:"Stream download failed")}
            Result.failure()
        } finally {
            closer.cancel()
            try {
                control.stop()
                if (record.optBoolean("attachment")) Attachments.close(id)
                folder.deleteRecursively()
                val saved = store.get(id)
                if (saved == null || saved.optInt("status") == DownloadManager.STATUS_SUCCESSFUL) {
                    trackDirectory(applicationContext.cacheDir, id).deleteRecursively()
                }
            } finally {
                store.end(id, workerParamsId.toString(), systemStopReason(), startDenied)
            }
        }
    }
}

