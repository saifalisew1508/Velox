package com.saif.downloader

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SharedVideoTest {
    private val id = "example_123"
    private val watch = "https://www.youtube.com/watch?v=$id"
    @Test fun normalizeShareTargets() {
        for (url in listOf(watch, "https://youtu.be/$id?si=abc", "https://m.youtube.com/shorts/$id",
            "https://music.youtube.com/watch?list=123&v=$id", "https://youtube.com/embed/$id")) {
            assertEquals(watch, sharedVideoPage(url))
            assertTrue(socialPage(url))
        }
        assertEquals(watch, sharedVideoPage("  $watch  "))
        assertEquals(watch, sharedVideoPage(sharedWebUrl("Title\nhttps://youtu.be/$id.")!!))
        listOf("https://youtu.be.evil.org/$id","https://youtube.com@evil.org/watch?v=$id",
            "$watch&v=$id", "https://youtube.com/playlist?list=$id", "https://youtu.be/short",
            "https://youtu.be:8888/$id").forEach { assertNull(youtubeId(it)) }
    }
    @Test fun requireCurrentTopLevelAndGoogleVideoOrigin() {
        fun row(url: String, mime: String) = JSONObject().put("url",url).put("mime",mime).put("adaptive",true)
        val url = "https://a.googlevideo.com/videoplayback?expire=123"
        val message = JSONObject().put("videoId",id).put("formats",JSONArray()
            .put(row(url, "video/mp4")).put(row(url, "video/mp4"))
            .put(row(url+"&itag=2","audio/mp4")).put(row(url+"&range=0-1","video/webm"))
            .put(row("https://googlevideo.com.invalid/path","video/mp4")))
        assertTrue(acceptsBridgeMessage(message,watch,watch,true))
        assertFalse(acceptsBridgeMessage(message,watch,watch,false))
        assertFalse(acceptsBridgeMessage(message,watch,"https://another.test/",true))
        assertNull(parseVideoCatalog("https://www.youtube.com/watch?v=wrong_id123",message))
        val rows = parseVideoCatalog(watch,message)!!.rows
        assertEquals(2,rows.size)
        assertTrue(rows.first().compatible(rows.last()))
        assertFalse(rows.first().expired(122))
        assertTrue(rows.first().expired(123))
        val defaultAudio = rows.last().copy(primary=true, bitrate=64000)
        val other = rows.last().copy(bitrate=128000)
        val webm = other.copy(mime="audio/webm")
        assertEquals(listOf(defaultAudio,other), rows.first().partners(listOf(other,defaultAudio,webm)))
        assertEquals(listOf(webm), rows.first().copy(mime="video/webm").partners(listOf(other,webm)))
        assertEquals(MediaKind.AUDIO, kindOf("sound.webm","audio/webm"))
    }

    @Test fun statusMessagesMustMatchTheTopVideo() {
        val status = JSONObject().put("formatStatus","restricted").put("videoId",id)
        assertTrue(acceptsBridgeMessage(status, watch, watch, true))
        assertFalse(acceptsBridgeMessage(status, watch, watch, false))
        assertFalse(acceptsBridgeMessage(status, watch, watch + "2", true))
        status.put("formatStatus","fake")
        assertFalse(acceptsBridgeMessage(status, watch, watch, true))
    }

    @Test fun preferPlayable720AndIncludeAudioInSize() {
        val base = VideoFormat("https://a.googlevideo.com/file","video/mp4",true,
            "avc1","720p","",true,720,30,1000000,5000000)
        val audio = base.copy(mime="audio/mp4",height=0,bytes=0,estimate=500000)
        val high = base.copy(height=1080)
        val low = base.copy(height=360,adaptive=false)
        assertEquals(base, suggestedFormat(listOf(high,base,low,audio)))
        assertEquals(low, suggestedFormat(listOf(high,base,low)))
        assertEquals(audio, suggestedFormat(listOf(audio)))
        assertEquals(5500000L to true, base.downloadSize(audio))
        assertEquals(5000000L to false, base.downloadSize(null))
        assertNull(base.downloadSize(audio.copy(estimate=0)))
    }
}
