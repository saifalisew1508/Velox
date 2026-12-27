package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UpdateCacheTest {
    @Test fun pruneOnlyOldVeloxPackagesAndAbandonedPartials() {
        val root = Files.createTempDirectory("updates").toFile().canonicalFile
        val now = System.currentTimeMillis()
        val verified = File(root, "verified").apply { mkdirs() }
        fun apk(dir: File, name: String, old: Boolean = false) = File(dir, name).apply {
            writeText("package")
            if (old) check(setLastModified(now - 90_000_000))
        }
        try {
            val obsolete = apk(root, "Velox-0.36.0.apk")
            val installed = apk(verified, "Velox-0.37.1.apk")
            val expired = apk(verified, "Velox-0.39.0.apk", true)
            val pending = apk(verified, "Velox-0.38.0.apk", true)
            val fresh = apk(verified, "Velox-0.40.0.apk")
            val orphan = apk(root, "update1234.apk", true)
            val current = apk(root, "update555.apk")
            val unrelated = apk(root, "user.apk", true)
            pruneUpdates(root, "0.37.1", now, pending)
            for (file in listOf(obsolete, installed, expired, orphan)) assertFalse(file.exists())
            for (file in listOf(pending, fresh, current, unrelated)) assertTrue(file.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
