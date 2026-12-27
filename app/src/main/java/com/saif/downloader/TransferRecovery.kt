package com.saif.downloader

internal fun validator(etag:String?,modified:String?):String? =
    etag?.trim()?.takeIf{it.length>2 && it.startsWith('"') && it.endsWith('"') && it.length<=512}
        ?:modified?.trim()?.takeIf{it.endsWith(" GMT") && it.length in 20..64}

internal fun remainingTotal(status:Int,range:String?,start:Long,total:Long,key:String,reply:String?,length:Long):Long? {
    if(status!=206 || start<=0 || key.isBlank() || (reply!=null && reply!=key))return null
    val parts=Regex("""bytes (\d+)-(\d+)/(\d+)""",RegexOption.IGNORE_CASE).matchEntire(range.orEmpty().trim())?.groupValues?:return null
    val end=parts[2].toLongOrNull()?:return null
    val size=parts[3].toLongOrNull()?:return null
    return size.takeIf{it>start && parts[1].toLongOrNull()==start && end==it-1 &&
        (total<=0 || total==it) && (length<0 || length==it-start)}
}

internal class SpeedMeter {
    private data class Sample(val bytes:Long,val time:Long,val speed:Long)
    private val samples=mutableMapOf<Long,Sample>()
    fun sample(id:Long,bytes:Long,time:Long):Long {
        val old=samples[id]
        if(old==null || old.bytes>bytes || time<old.time){
            samples[id]=Sample(bytes,time,0)
            return 0
        }
        val elapsed=time-old.time
        if(elapsed<600)return old.speed
        val rate=(bytes-old.bytes)*1000/elapsed
        val speed=if(old.speed==0L || rate==0L)rate else (old.speed+rate*2)/3
        samples[id]=Sample(bytes,time,speed)
        return speed
    }
    fun retain(ids:Set<Long>){samples.keys.retainAll(ids)}
}


internal class RestartRequired(message: String) : IllegalStateException(message)

internal fun checkOffset(actual: Long, total: Long, key: String) {
    if (actual < 0 || (actual > 0 && key.isBlank()) || (total > 0 && actual >= total)) {
        throw RestartRequired("Cannot validate partial file. Choose Restart.")
    }
}

internal fun checkedSegmentIndex(same: Boolean, next: Int, count: Int, saved: Long, actual: Long): Int {
    if (same && next == 0 && saved == 0L && actual == 0L) return 0
    if (same && next == count && saved > 0 && saved == actual) return count
    return resumeIndex(same, next, count, saved, actual).takeIf { it > 0 }
        ?: throw RestartRequired("Playlist or file changed. Choose Restart.")
}
