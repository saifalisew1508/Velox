package com.saif.downloader

import android.app.DownloadManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import javax.crypto.KeyGenerator

class TransferRecordsTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val id = -1_700_000_000_002L
    private val source = "https://media.test/movie?token=secret"
    private fun legacy() = JSONObject().put("work", "old").put("pause", true)
        .put("status", DownloadManager.STATUS_RUNNING).put("bytes", 5_000_000_000L)
        .put("output", "content://downloads/4").put("next", 34)
        .put("validator", "etag").put("url", source).put("paired", true)
        .put("Video", JSONObject().put("next", 2).put("bytes", 213))
        .put("hlsChoices", JSONArray().put("720p")).put("unknownField", "preserve")

    @Test fun legacyCheckpointsSurviveNewProcessAndLargeByteCounts() {
        val row = TransferSecrets { key }.importRow(id, legacy().toString())
        assertFalse(row.payload.contains("secret"))
        assertFalse(JSONObject(row.payload).has("bytes"))
        assertEquals(-1L, row.total)
        assertEquals(5_000_000_000L, row.bytes)
        val restored = TransferSecrets { key }.decode(id, row.protectedRecord())
        assertEquals("old", restored.getString("work"))
        assertEquals(source, restored.getString("url"))
        assertEquals("etag", restored.getString("validator"))
        assertEquals("content://downloads/4", restored.getString("output"))
        assertEquals(34, restored.getInt("next"))
        assertEquals(2, restored.getJSONObject("Video").getInt("next"))
        assertTrue(restored.getBoolean("pause"))
        assertEquals("720p", restored.getJSONArray("hlsChoices").getString(0))
        assertEquals("preserve", restored.getString("unknownField"))
    }

    @Test fun encryptedImportNeedsNoKeyAndPreservesTheEnvelope() {
        val existing = TransferSecrets { key }.encode(id, legacy())
        val locked = TransferSecrets { error("Key unavailable") }
        val row = locked.importRow(id, existing)
        assertEquals(JSONObject(existing).getString("protectedRequestV1"),
            JSONObject(row.payload).getString("protectedRequestV1"))
        assertEquals(source, TransferSecrets { key }.decode(id, row.protectedRecord()).getString("url"))
        assertThrows(IllegalStateException::class.java) { locked.importRow(id, legacy().toString()) }
        assertThrows(Exception::class.java) { locked.importRow(id, "{") }
    }

    @Test fun lockedOrPrivateCompletedRowsCannotPersistRequestData() {
        val secrets = TransferSecrets { key }
        val job = legacy().put("private", true).put("status", DownloadManager.STATUS_SUCCESSFUL)
        val row = secrets.toRow(id, job)
        assertFalse(row.payload.contains("protectedRequestV1"))
        assertFalse(row.payload.contains("secret"))
        assertFalse(row.protectedRecord().has("Video"))
        secrets.hideRequest(job)
        assertThrows(IllegalStateException::class.java) { secrets.toRow(id, job) }
    }
}
