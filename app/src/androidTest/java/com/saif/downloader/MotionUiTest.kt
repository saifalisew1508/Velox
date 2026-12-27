package com.saif.downloader

import android.app.DownloadManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MotionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shortSwipeReturnsAndLongSwipeClosesOnce() {
        var closes = 0
        compose.setContent {
            CompositionLocalProvider(LocalMotion provides MotionPolicy(true, false)) {
                Box(Modifier.size(220.dp, 100.dp).testTag("card").sideDismiss { closes++ })
            }
        }
        val card = compose.onNodeWithTag("card")
        card.performTouchInput { swipe(center, Offset(center.x * .6f, center.y)) }
        compose.runOnIdle { assertEquals(0, closes) }
        card.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, closes) }
    }

    @Test fun reducedMotionKeepsControlsAndCompletionState() {
        val shown = mutableStateOf(true)
        val entry = mutableStateOf(Transfer(-1, "test", "", null, DownloadManager.STATUS_PAUSED, 0, 25, 100))
        compose.setContent {
            CompositionLocalProvider(LocalMotion provides MotionPolicy(false, false)) {
                ToolbarDock(shown.value, bottom = true) {
                    Box(Modifier.size(64.dp).testTag("bar"))
                }
                CompletionMark(entry.value, Modifier.size(20.dp))
            }
        }
        compose.onNodeWithTag("bar").assertExists()
        compose.onNodeWithContentDescription("Completed").assertDoesNotExist()
        compose.runOnIdle {
            shown.value = false
            entry.value = entry.value.copy(status = DownloadManager.STATUS_SUCCESSFUL, bytes = 100)
        }
        compose.onNodeWithTag("bar").assertDoesNotExist()
        compose.onNodeWithContentDescription("Completed").assertExists()
        compose.runOnIdle { shown.value = true }
        compose.onNodeWithTag("bar").assertExists()
    }
}
