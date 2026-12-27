package com.saif.downloader

import java.io.IOException

internal class TransferPaused : IOException("Transfer paused")

/** One instance per worker, never shared with its successor. Close handles outside
 * the monitor because disconnect can block behind an in-flight network read. */
internal class TransferControl {
    private val handles = mutableMapOf<Any, () -> Unit>()
    @Volatile private var stopped = false

    fun checkRunning() {
        if (stopped) throw TransferPaused()
    }

    fun track(handle: Any, close: () -> Unit) {
        synchronized(handles) {
            if (!stopped) {
                handles[handle] = close
                return
            }
        }
        runCatching(close)
        throw TransferPaused()
    }

    fun forget(handle: Any) {
        synchronized(handles) { handles.remove(handle) }
    }

    fun stop() {
        val outstanding = synchronized(handles) {
            stopped = true
            handles.values.toList().also { handles.clear() }
        }
        outstanding.forEach { runCatching(it) }
    }
}
