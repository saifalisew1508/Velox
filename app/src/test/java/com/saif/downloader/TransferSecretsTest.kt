package com.saif.downloader

import android.app.DownloadManager
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import javax.crypto.KeyGenerator

class TransferSecretsTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun job() = JSONObject().put("work", "first").put("status", DownloadManager.STATUS_PAUSED)
        .put("url", "https://media.test/?secret=video").put("referer", "https://source.test/?secret=page")
        .put("audioTrack", "https://audio.test/?secret=sound").put("userAgent", "secret=agent")
        .put("validator", "secret=etag").put("bytes", 777).put("output", "content://downloads/9")

    @Test fun migrateAndReadAfterProcessRestart() {
        val secrets = TransferSecrets { key }
        val old = job()
        assertTrue(secrets.legacy(old))
        val raw = secrets.encode(-7, old)
        assertFalse(raw.contains("secret="))
        assertFalse(secrets.legacy(JSONObject(raw)))
        val restored = TransferSecrets { key }.decode(-7, JSONObject(raw))
        for (field in old.keys()) assertEquals(old.get(field), restored.get(field))
        assertEquals(777L, restored.getLong("bytes"))
        assertThrows(Exception::class.java) { secrets.decode(-8, JSONObject(raw)) }
    }

    @Test fun noPlaintextFallbackAndNoCrossRecordReuse() {
        val old = job()
        val locked = TransferSecrets { error("Keystore unavailable") }
        assertThrows(IllegalStateException::class.java) { locked.encode(1, old) }
        assertTrue(old.has("url"))
        val secrets = TransferSecrets { key }
        val a = JSONObject(secrets.encode(1, old))
        val b = JSONObject(secrets.encode(1, old.put("bytes", 888)))
        assertEquals(a.getString("protectedRequestV1"), b.getString("protectedRequestV1"))
        val c = JSONObject(secrets.encode(2, old))
        assertNotEquals(a.getString("protectedRequestV1"), c.getString("protectedRequestV1"))
        val value = a.getString("protectedRequestV1")
        a.put("protectedRequestV1", value.dropLast(8) + "AAAAAAAA")
        assertThrows(Exception::class.java) { secrets.decode(1, a) }
    }

    @Test fun finishedJobsRetireHeadersAndPrivateLinks() {
        val secrets = TransferSecrets { key }
        val complete = job().put("status", DownloadManager.STATUS_SUCCESSFUL)
        val normal = secrets.decode(9, JSONObject(secrets.encode(9, complete)))
        assertTrue(normal.has("url"))
        assertFalse(normal.has("audioTrack"))
        assertFalse(normal.has("referer"))
        val saved = JSONObject(secrets.encode(10, complete.put("private", true).put("site", "source.test")))
        assertFalse(saved.has("protectedRequestV1"))
        assertFalse(saved.has("site"))
        assertEquals("content://downloads/9", saved.getString("output"))
    }
}
