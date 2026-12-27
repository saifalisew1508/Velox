package com.saif.downloader

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONObject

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

internal class TransferStillClosing : IllegalStateException()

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
