package com.saif.downloader

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

// The host runs these phases separately. A real force-stop between them clears
// StreamStore.active, all in-memory links and the cached Keystore envelopes.
@RunWith(AndroidJUnit4::class)
class DownloadRestartTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val state get() = File(context.filesDir, "restart-fixture.json")
    private val origin = "http://127.0.0.1:8765"
    private val video = "$origin/already-cached.mp4"
    private val audio = "$origin/audio.m4a"

    private fun running(link: String) = JSONObject()
        .put("url", link).put("work", UUID.randomUUID().toString())
        .put("title", "Restart fixture").put("location", "In-app")
        .put("status", DownloadManager.STATUS_RUNNING)

    @Test fun prepare() {
        val directId = -System.currentTimeMillis()
        val pairId = directId - 1
        val destination = createOutput(context, "In-app", "restart.bin", "application/octet-stream")
        checkNotNull(context.contentResolver.openOutputStream(destination)).use {
            it.write(ByteArray(8192) { index -> index.toByte() })
        }
        val direct = running("$origin/resume.bin").put("file", true)
            .put("mime", "application/octet-stream").put("output", destination.toString())
            .put("validator", "\"fixture-v1\"").put("bytes", 8192).put("total", 262144)
        val tracks = trackDirectory(context.cacheDir, pairId)
        check(tracks.mkdirs())
        val cached = File(tracks, "Video")
        URL("$origin/sample.mp4").openConnection().apply {
            connectTimeout = 5000
            readTimeout = 10000
            useCaches = false
        }.getInputStream().use { input -> cached.outputStream().use { input.copyTo(it) } }
        check(cached.length() > 0)
        val identity = trackIdentity(
            ClearPlaylist(listOf(MediaPart(video)), null),
            ClearPlaylist(listOf(MediaPart(audio)), null)
        )
        val pair = running(video).put("paired", true).put("directPair", true)
            .put("audioTrack", audio).put("trackSet", identity).put("bytes", cached.length())
            .put("Video", JSONObject().put("next", 1).put("bytes", cached.length()))

        // A pre-encryption job and an encrypted v0.37.2 job in the same upgrade.
        val legacy = context.getSharedPreferences("stream_jobs", Context.MODE_PRIVATE)
        check(legacy.edit().putString(directId.toString(), direct.toString())
            .putString(pairId.toString(), TransferSecrets().encode(pairId, pair)).commit())
        val store = StreamStore(context)
        store.pause(directId)
        assertEquals(DownloadManager.STATUS_PAUSED, store.get(directId)?.getInt("status"))
        assertFalse(legacy.contains(directId.toString()))
        assertFalse(legacy.contains(pairId.toString()))
        // Halt while a paired worker has seen Pause but has not yet called end().
        assertNotNull(store.begin(pairId, pair.getString("work"), TransferControl()))
        store.pause(pairId)
        assertTrue(checkNotNull(store.get(pairId)).getBoolean("pause"))
        state.writeText(JSONObject().put("pid", Process.myPid()).put("direct", directId)
            .put("pair", pairId).put("output", destination.toString())
            .put("oldDirect", direct.getString("work")).put("oldPair", pair.getString("work")).toString())
    }

    @Test fun resumeInNewProcess() {
        val fixture = JSONObject(state.readText())
        assertNotEquals(fixture.getInt("pid"), Process.myPid())
        val directId = fixture.getLong("direct")
        val pairId = fixture.getLong("pair")
        val store = StreamStore(context)
        val recovered = store.list().associateBy { it.id }
        for (id in listOf(directId, pairId)) {
            assertTrue(recovered.getValue(id).pausedStream)
            assertTrue(recovered.getValue(id).bytes > 0L)
            assertNull(LiveTransfers.links[id])
            val old = fixture.getString(if (id == directId) "oldDirect" else "oldPair")
            assertNull(store.begin(id, old, TransferControl()))
        }

        // Keep the app foregrounded while it schedules real dataSync workers.
        ActivityScenario.launch(MainActivity::class.java).use {
            for (id in listOf(directId, pairId)) {
                val previous = checkNotNull(store.get(id)).getString("work")
                store.resume(id)
                val work = checkNotNull(store.get(id)).getString("work")
                assertNotEquals(previous, work)
                assertNotNull(WorkManager.getInstance(context).getWorkInfoById(UUID.fromString(work))
                    .get(10, TimeUnit.SECONDS))
                val saved = awaitComplete(store, id)
                if (id == directId) {
                    assertEquals(fixture.getString("output"), saved.getString("output"))
                    assertEquals(262144L, saved.getLong("bytes"))
                }
                val target = File(context.filesDir, if (id == directId) "resumed.bin" else "resumed.mp4")
                checkNotNull(context.contentResolver.openInputStream(Uri.parse(saved.getString("output")))).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                store.remove(id)
            }
        }
        check(state.delete())
    }

    private fun awaitComplete(store: StreamStore, id: Long): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val job = checkNotNull(store.get(id))
            when (job.getInt("status")) {
                DownloadManager.STATUS_SUCCESSFUL -> return job
                DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_FAILED -> error(job.optString("detail"))
            }
            SystemClock.sleep(150)
        }
        error("Timed out waiting for the resumed transfer")
    }
}
