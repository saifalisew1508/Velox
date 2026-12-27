package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class ToolbarScrollTest {
    @Test fun slowDragsAndDirectionChanges() {
        val rule = ToolbarScroll()
        var hidden = false
        for (y in 135..165) hidden = rule.hidden(y, y + 1, hidden)
        assertTrue(hidden)
        repeat(10) {
            hidden = rule.hidden(166, 160, hidden)
            hidden = rule.hidden(160, 166, hidden)
        }
        assertTrue(hidden)
        for (y in 166 downTo 150) hidden = rule.hidden(y, y - 1, hidden)
        assertFalse(hidden)
    }

    @Test fun topAlwaysRestoresAndClearsTravel() {
        val rule = ToolbarScroll()
        assertFalse(rule.hidden(10, 130, false))
        assertTrue(rule.hidden(130, 220, false))
        assertFalse(rule.hidden(220, 10, true))
        assertFalse(rule.hidden(151, 154, false))
    }
}
