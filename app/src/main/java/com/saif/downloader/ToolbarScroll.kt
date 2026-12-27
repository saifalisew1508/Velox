package com.saif.downloader

// Small deltas from a slow drag count. Alternating jitter should never toggle the bar.
internal class ToolbarScroll {
    private var travel = 0

    fun hidden(before: Int, now: Int, hidden: Boolean): Boolean {
        if (now < 30) {
            travel = 0
            return false
        }
        val delta = now - before
        if ((delta > 0 && travel < 0) || (delta < 0 && travel > 0)) travel = 0
        travel = (travel + delta).coerceIn(-40, 40)
        return when {
            travel <= -16 -> false
            now > 150 && travel >= 24 -> true
            else -> hidden
        }
    }
}
