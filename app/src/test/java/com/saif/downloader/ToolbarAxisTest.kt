package com.saif.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolbarAxisTest {
    @Test fun tapsAndDiagonalsDoNotSelectAnAxis() {
        assertNull(toolbarAxis(4f, -6f, 8f))
        assertNull(toolbarAxis(8f, 0f, 8f))
        assertNull(toolbarAxis(61f, -60f, 8f))
    }

    @Test fun chooseTheDominantDirectionBeyondTouchSlop() {
        assertEquals(ToolbarAxis.Vertical, toolbarAxis(-2f, -20f, 8f))
        assertEquals(ToolbarAxis.Horizontal, toolbarAxis(20f, 2f, 8f))
        assertEquals(ToolbarAxis.Horizontal, toolbarAxis(-20f, 2f, 8f))
    }
}
