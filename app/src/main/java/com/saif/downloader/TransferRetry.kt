package com.saif.downloader

import org.json.JSONObject
import java.io.IOException
import javax.net.ssl.SSLException

internal const val RETRY_LIMIT = 3

internal class NetworkInterrupted(cause: Throwable? = null) :
    IOException("Network interrupted. Check your connection.", cause)

// Wrap only HTTP operations. A write to SAF, a permission error or a full disk
// must never be classified as a dropped connection just because it throws IOException.
internal inline fun <T> networkRead(read: () -> T): T = try {
    read()
} catch (e: IOException) {
    when (e) {
        is SSLException, is TransferPaused, is MediaHttpException, is NetworkInterrupted -> throw e
        else -> throw NetworkInterrupted(e)
    }
}

internal fun checkBodyLength(bytes: Long, expected: Long) {
    if (bytes <= 0 || (expected > 0 && bytes < expected)) throw NetworkInterrupted()
    check(expected < 0 || bytes == expected) { "Unexpected response length" }
}

internal fun retryable(e: Exception, attempt: Int): Boolean {
    if (attempt !in 0 until RETRY_LIMIT) return false
    return when (e) {
        is NetworkInterrupted -> true
        is MediaHttpException -> e.code in setOf(408, 425, 429, 500, 502, 503, 504)
        else -> false
    }
}

internal fun JSONObject.safeToReplay(actual: Long, linkAvailable: Boolean): Boolean {
    if (optBoolean("pause") || optBoolean("restartRequired")) return false
    if (!optBoolean("file") && !optBoolean("player")) {
        return !has("output") || (has("identity") && actual == optLong("bytes"))
    }
    if (!linkAvailable) return false
    // A Gecko attachment is a response, not a replayable request. Only continue
    // it with a validator and a non-empty saved prefix.
    if (!has("output") || actual == 0L) return !optBoolean("attachment")
    val total = optLong("total", -1)
    return actual > 0 && optString("validator").isNotBlank() && (total < 0 || actual < total)
}
