package com.saif.downloader

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BatchDialogTest {
    @get:Rule val compose = createComposeRule()

    private fun waitForButton(label: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun httpCancellationQueuesNothingAndRetryUsesOnlyUnsavedLinks() {
        val first = "https://downloads.example.org/first.pdf"
        val second = "http://downloads.example.org/second.pdf"
        val calls = mutableListOf<List<String>>()
        compose.setContent {
            BatchDownloadDialog(
                initial = listOf(first, first, second).joinToString("\n"),
                enqueue = { batch ->
                    calls.add(batch.links.map { it.url })
                    BatchResult(1, emptyList(), batch.links.drop(1))
                },
                onRecorded = {},
                onClose = {},
            )
        }
        waitForButton("Queue 2")
        compose.onNodeWithText("Queue 2").performClick()
        compose.onNodeWithText("Download over HTTP?").assertExists()
        compose.onNodeWithText("Unencrypted links on lines 3.", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(0, calls.size) }
        compose.onNodeWithText("Queue 2").performClick()
        compose.onNodeWithText("Download anyway").performClick()
        waitForButton("Queue 1")
        compose.onNodeWithText("Queue 1").performClick()
        compose.onNodeWithText("Unencrypted links on lines 1.", substring = true).assertExists()
        compose.onNodeWithText("Download anyway").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(first, second), listOf(second)), calls)
        }
    }
}
