package com.saif.downloader

import java.io.File

private const val MAX_AGE_MS = 24L * 60 * 60 * 1000
private val verifiedName = Regex("""Velox-([0-9]{1,8}(?:\.[0-9]{1,8}){2})\.apk""")
private val partialName = Regex("""update-?[0-9]+\.apk""")

// Only verified packages live under the FileProvider root. Leave unrelated files,
// symlinks, in-progress downloads and recent installer handoffs alone.
internal fun pruneUpdates(root: File, installed: String, now: Long, keep: File? = null) {
    for (directory in listOf(root, File(root, "verified"))) {
        if (!directory.isDirectory || directory.canonicalFile != directory.absoluteFile) continue
        for (file in directory.listFiles().orEmpty()) {
            if (file == keep || !file.isFile || file.canonicalFile != file.absoluteFile) continue
            val version = verifiedName.matchEntire(file.name)?.groupValues?.get(1)
            val stale = now - file.lastModified() >= MAX_AGE_MS
            val remove = when {
                version != null -> stale || version == installed || isUpgrade(version, installed)
                directory == root && partialName.matches(file.name) -> stale
                else -> false
            }
            if (remove) file.delete()
        }
    }
}
