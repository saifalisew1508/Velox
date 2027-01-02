package com.saif.downloader

import androidx.compose.material3.*
import androidx.compose.runtime.*

// A one-shot decision scoped to the current screen. Never save the callback,
// download URL or consent in a Bundle, preferences or a blanket exception.
@Composable
internal fun rememberDownloadApproval(
    locked: Boolean = false,
    httpLines: List<Int> = emptyList(),
): (Boolean, () -> Unit) -> Unit {
    var pending by remember(locked, httpLines) { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { start ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Download over HTTP?") },
            text = {
                if (httpLines.isEmpty()) Text(HTTP_DOWNLOAD_WARNING)
                else Text(
                    "Unencrypted links on lines " + httpLines.joinToString() +
                        ". Someone on the network could read those links or change the files. " +
                        "Continuing queues the entire list.",
                )
            },
            confirmButton = {
                TextButton(onClick = { pending = null; start() }) { Text("Download anyway") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(uiLabel("Cancel")) }
            }
        )
    }
    return { insecure, start ->
        if (!locked && pending == null) {
            if (insecure) pending = start else start()
        }
    }
}
