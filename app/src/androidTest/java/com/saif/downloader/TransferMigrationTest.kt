package com.saif.downloader

import android.app.DownloadManager
import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import javax.crypto.KeyGenerator

@RunWith(AndroidJUnit4::class)
class TransferMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-transfers-" + UUID.randomUUID()
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val db = Room.inMemoryDatabaseBuilder(context, TransferDatabase::class.java).build()
    private val jobs = db.jobs()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val secrets = TransferSecrets { key }
    private val old = JSONObject().put("url", "https://example.test/?token=old")
        .put("work", "original").put("status", DownloadManager.STATUS_RUNNING)
        .put("output", "content://downloads/4").put("bytes", 19).toString()

    @After fun tearDown() {
        db.close()
        context.deleteSharedPreferences(name)
    }

    @Test fun receiptSurvivesInterruptedCleanupAndExplicitDelete() {
        fun restorePreferences() {
            check(prefs.edit().putString("-1", old).putString("-2", "{")
                .putString("unrelated", "keep").commit())
        }
        restorePreferences()
        // Simulate death after SQLite commits but before preference cleanup.
        jobs.importLegacy(listOf(secrets.importRow(-1, old)))
        assertEquals(1, jobs.progress(-1, "original", DownloadManager.STATUS_RUNNING, 80L))
        TransferImport(prefs, jobs, secrets).run()
        assertEquals(80L, jobs.read(-1).bytes)
        assertFalse(jobs.read(-1).payload.contains("token=old"))
        assertFalse(prefs.contains("-1"))
        assertEquals("{", prefs.getString("-2", null))
        assertEquals("keep", prefs.getString("unrelated", null))
        jobs.remove(-1)
        restorePreferences()
        TransferImport(prefs, jobs, secrets).run()
        assertNull(jobs.read(-1))
        assertFalse(prefs.contains("-1"))
    }

    @Test fun failedTransactionLeavesNoReceiptAndNewerRoomDataWins() {
        check(prefs.edit().putString("-3", old).commit())
        val row = secrets.importRow(-3, old)
        try {
            db.runInTransaction(Runnable {
                jobs.importLegacy(listOf(row))
                throw IllegalStateException("Rollback")
            })
            fail("Transaction should have aborted")
        } catch (e: IllegalStateException) {
            assertEquals("Rollback", e.message)
        }
        assertFalse(jobs.imported(-3))
        assertNull(jobs.read(-3))
        assertTrue(prefs.contains("-3"))
        row.work = "replacement"
        row.bytes = 1_000L
        jobs.save(row)
        TransferImport(prefs, jobs, secrets).run()
        assertEquals(0, jobs.progress(-3, "original", DownloadManager.STATUS_RUNNING, 5))
        assertEquals(1_000L, jobs.read(-3).bytes)
        row.status = DownloadManager.STATUS_PAUSED
        jobs.save(row)
        assertEquals(0, jobs.progress(-3, "replacement", DownloadManager.STATUS_RUNNING, 5))
    }

    @Test fun unavailableKeyPreservesOldSourceAndDoesNotBlockOtherJobs() {
        val sealedJob = secrets.encode(-5, JSONObject(old))
        check(prefs.edit().putString("-4", old).putString("-5", sealedJob).commit())
        val locked = TransferImport(prefs, jobs, TransferSecrets { error("Locked") })
        locked.run()
        assertNull(jobs.read(-4))
        assertEquals(old, prefs.getString("-4", null))
        assertFalse(checkNotNull(locked.locked(-4)).has("url"))
        assertEquals(DownloadManager.STATUS_PAUSED, locked.locked(-4)?.getInt("status"))
        assertNotNull(jobs.read(-5))
        assertFalse(prefs.contains("-5"))
        TransferImport(prefs, jobs, secrets).run()
        assertFalse(prefs.contains("-4"))
        assertEquals(2, jobs.all().size)
        for (row in jobs.all()) {
            assertEquals(JSONObject(old).getString("url"), secrets.decode(row.id, row.protectedRecord()).getString("url"))
        }
    }

    @Test fun completionAndHistorySurviveInterruptedPreferenceCleanup() {
        fun seed() {
            check(prefs.edit().putBoolean("hidden_-1", true).putBoolean("queued_-1", true)
                .putBoolean("handled_9", true).putBoolean("queued_9", true)
                .putBoolean("wifi_only", true).commit())
        }
        seed()
        importTransferFlags(prefs, jobs)
        assertTrue(prefs.getBoolean("wifi_only", false))
        assertFalse(prefs.contains("queued_-1"))
        assertTrue(jobs.flags().single().hidden)
        assertEquals(0, jobs.claimCompletion(9))
        assertEquals(1, jobs.claimCompletion(-1))
        seed()
        importTransferFlags(prefs, jobs)
        assertEquals(0, jobs.claimCompletion(-1))
        jobs.remove(-1)
        assertTrue(jobs.flags().isEmpty())
        jobs.queue(secrets.importRow(-2, old))
        jobs.hide(-2)
        assertTrue(jobs.flags().single().hidden)
        assertEquals(1, jobs.claimCompletion(-2))
    }

    @Test fun databaseUpgradeLeavesPausedJobAndImportReceiptIntact() {
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { legacy ->
                legacy.execSQL("CREATE TABLE transfers (id INTEGER NOT NULL PRIMARY KEY, " +
                    "status INTEGER NOT NULL, work TEXT, pause INTEGER NOT NULL, bytes INTEGER NOT NULL, " +
                    "total INTEGER NOT NULL, nextSegment INTEGER NOT NULL, output TEXT, detail TEXT, payload TEXT NOT NULL)")
                legacy.execSQL("CREATE TABLE imported_transfers (id INTEGER NOT NULL PRIMARY KEY)")
                legacy.execSQL("INSERT INTO transfers VALUES(-6, 4, 'previous', 0, 50, 100, 0, 'content://files/6', 'Paused', '{}')")
                legacy.execSQL("INSERT INTO imported_transfers VALUES(-6)")
                legacy.version = 1
            }
            val upgraded = Room.databaseBuilder(context, TransferDatabase::class.java, name)
                .addMigrations(TransferDatabase.MIGRATION_1_2).build()
            try {
                val saved = upgraded.jobs().read(-6)
                assertEquals(DownloadManager.STATUS_PAUSED, saved.status)
                assertEquals(50L, saved.bytes)
                assertEquals("content://files/6", saved.output)
                assertTrue(upgraded.jobs().imported(-6))
                assertTrue(upgraded.jobs().flags().isEmpty())
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
