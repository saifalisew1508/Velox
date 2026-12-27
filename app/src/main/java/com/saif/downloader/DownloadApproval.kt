package com.saif.downloader

import androidx.compose.material3.*
import androidx.compose.runtime.*

// A one-shot decision scoped to the current screen. Never save the callback,
// download URL or consent in a Bundle, preferences or a blanket exception.
@Composable
internal fun rememberDownloadApproval(locked: Boolean = false): (Boolean, () -> Unit) -> Unit {
    var pending by remember(locked) { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { start ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Download over HTTP?") },
            text = { Text(HTTP_DOWNLOAD_WARNING) },
            confirmButton = {
                TextButton(onClick = { pending = null; start() }) { Text("Download anyway") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Cancel") }
            }
        )
    }
    return { insecure, start ->
        if (!locked && pending == null) {
            if (insecure) pending = start else start()
        }
    }
}
