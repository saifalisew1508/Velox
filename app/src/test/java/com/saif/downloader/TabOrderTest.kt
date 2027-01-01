package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class TabOrderTest {
    @Test fun restoredGroupsStayAssociatedWithTabSlots() {
        val groups = listOf("2|Work", "0|", "1|Work")
        assertEquals("Work", restoredGroup(groups,0,2))
        assertEquals("", restoredGroup(groups,1,0))
        assertEquals("", restoredGroup(groups,2,0))
        assertEquals("", restoredGroup(emptyList(),0,0))
        assertTrue(isInactiveTab(1L,1L+14L*86400000))
        assertFalse(isInactiveTab(1L,14L*86400000))
    }
    private val tabs = listOf("A", "private1", "B", "private2", "C")

    @Test fun movesBothWaysWithoutDisplacingPrivateSessions() {
        val moved = moveInGroup(tabs, "A", "C") { it.length == 1 }!!
        assertEquals(listOf("B", "private1", "C", "private2", "A"), moved)
        assertEquals(tabs, moveInGroup(moved, "A", "B") { it.length == 1 })
        assertEquals(listOf("A", "private2", "B", "private1", "C"),
            moveInGroup(tabs, "private2", "private1") { it.length > 1 })
    }

    @Test fun rejectsMissingAndCrossModeTargets() {
        for (target in listOf("A", "private1", "closed"))
            assertNull(moveInGroup(tabs, "A", target) { it.length == 1 })
    }

    @Test fun restoresSlotsAfterActiveFirstLoadingAndExpiry() {
        val order = restoredSlots(listOf("2|33", "0|11", "1|22"), 3)
        assertEquals(listOf(2, 0, 1), order)
        val kept = listOf("C", "A", "B").zip(order).filterNot { it.first == "A" }
        assertEquals(listOf("B", "C"), kept.sortedBy { it.second }.map { it.first })
    }

    @Test fun legacyAndIncompleteIndicesKeepSavedOrder() {
        for (times in listOf(listOf("0|12", "1|13"), listOf("1|1"), listOf("1|1","1|2"), emptyList()))
            assertEquals(listOf(0, 1), restoredSlots(times, 2))
    }
}
