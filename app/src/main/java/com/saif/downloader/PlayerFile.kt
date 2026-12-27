package com.saif.downloader

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.*
import org.json.JSONObject
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.BufferedInputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// A loaded player is useful evidence of format, not permission to save.
// Never persist signed links in WorkManager input, history or notification text.
internal object PlayerFiles {
    val pending=ConcurrentHashMap<Long,String>()
    // GeckoWebExecutor defines bit masks but FetchFlags is an IntDef without
    // flag=true. Keep redirects manual, anonymous and private when requested.
    @android.annotation.SuppressLint("WrongConstant")
    private fun fetchPlayer(executor: GeckoWebExecutor, request: WebRequest, privateMode: Boolean):
        org.mozilla.geckoview.GeckoResult<WebResponse> {
        val flags = GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS or GeckoWebExecutor.FETCH_FLAGS_NO_REDIRECTS
        return executor.fetch(request, if (privateMode) flags or GeckoWebExecutor.FETCH_FLAGS_PRIVATE else flags)
    }

    private suspend fun fetchOnce(
        context: Context, url: String, control: TransferControl, privateMode: Boolean
    ): WebResponse = withContext(Dispatchers.Main) {
        val executor=GeckoWebExecutor(GeckoHost.get(context))
        val request=WebRequest.Builder(url).method("GET").build()
        val result=CompletableDeferred<WebResponse>()
        control.track(result) { result.completeExceptionally(TransferPaused()) }
        val requestResult = fetchPlayer(executor, request, privateMode)
        try {
            requestResult.accept({ response ->
                if (response == null) result.completeExceptionally(NetworkInterrupted())
                else if (!result.complete(response)) response.discardBody()
            }, { error ->
                val failure = if (error is WebRequestError && error.category == WebRequestError.ERROR_CATEGORY_NETWORK)
                    NetworkInterrupted(error) else IllegalStateException("Could not connect to the video server")
                result.completeExceptionally(failure)
            })
            withTimeout(30000) { result.await() }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw NetworkInterrupted(e)
        } finally {
            control.forget(result)
            result.cancel()
            if (result.isCancelled) runCatching { requestResult.cancel() }
        }
    }

    private suspend fun fetch(context: Context, url: String, control: TransferControl, privateMode: Boolean): WebResponse {
        var current = validatedUrl(url) ?: error("Invalid video link")
        repeat(5) {
            control.checkRunning()
            val response = fetchOnce(context, current, control, privateMode)
            if (response.statusCode !in 300..399) return response
            val next = response.header("Location")
            response.discardBody()
            current = resolveMediaRedirect(current, next) ?: error("Insecure or invalid video redirect")
        }
        error("Too many video redirects")
    }

    suspend fun save(context:Context,store:StreamStore,id:Long,record:JSONObject,control:TransferControl){
        val url=pending[id]?:error("Link expired. Start again from the video page.")
        store.update(id){it.put("status",DownloadManager.STATUS_RUNNING).put("detail","Connecting")}
        val response = fetch(context, url, control, record.optBoolean("private"))
        control.track(response) { response.body?.close() }
        if(response.statusCode!=200 && response.statusCode!=206){
            response.discardBody()
            throw MediaHttpException(response.statusCode)
        }
        fun header(name:String)=response.headers.entries.firstOrNull{it.key.equals(name,true)}?.value
        val expected=if(response.statusCode==206){
            val full=fullFileRange(header("Content-Range"))
            if(full==null){response.discardBody();error("Only a partial video was returned")}
            full
        }else if(header("Content-Encoding").orEmpty().let{it.isBlank()||it=="identity"})header("Content-Length")?.toLongOrNull() else null
        val resolver=context.contentResolver
        val location=record.getString("location")
        BufferedInputStream(checkNotNull(response.body){"Empty response"},65536).use{input->
            val prefix=ByteArray(64)
            input.mark(128)
            var length=0
            while(length<prefix.size){
                val read=networkRead { input.read(prefix,length,prefix.size-length) }
                if(read<=0)break
                length+=read
            }
            input.reset()
            val signature=String(prefix,0,length,Charsets.ISO_8859_1)
            val type=header("Content-Type").orEmpty().lowercase()
            require(!type.startsWith("text/")&&!type.contains("json")){"Server returned a page instead of video"}
            val ext=when{
                length>=12&&signature.substring(4,8)=="ftyp"->"mp4"
                length>=4&&signature.startsWith("\u001a\u0045\u00df\u00a3")->"webm"
                else->error("Response is not a standalone MP4 or WebM")
            }
            val mime="video/"+ext
            val name=record.getString("title").take(54)+"-"+(-id).toString().takeLast(8)+"."+ext
            val dest=createOutput(context,location,name,mime)
            var complete=false
            try{
                store.update(id){it.put("validator",response.resumeValidator()).put("output",dest.toString()).put("title",name).put("mime",mime).put("total",expected?:-1L).put("detail","Downloading")}
                var n=0L
                var last=0L
                checkNotNull(resolver.openOutputStream(dest,"wt")).use{out->
                    val bytes=ByteArray(65536)
                    while(true){
                        currentCoroutineContext().ensureActive()
                        control.checkRunning()
                        val count=networkRead { input.read(bytes) }
                        if(count<0)break
                        out.write(bytes,0,count)
                        n+=count
                        val now=android.os.SystemClock.elapsedRealtime()
                        if(now-last>850){
                            last=now
                            store.progress(id, record.getString("work"), n)
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                control.checkRunning()
                checkBodyLength(n, expected ?: -1L)
                finishOutput(context,dest)
                store.update(id){it.put("status",DownloadManager.STATUS_SUCCESSFUL).put("bytes",n).put("total",n).put("detail","")}
                complete=true
            }finally{if(!complete && store.get(id)?.optString("output").isNullOrBlank())runCatching{removeOutput(context,dest)}}
        }
    }
}
