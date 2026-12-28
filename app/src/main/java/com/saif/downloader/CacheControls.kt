package com.saif.downloader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.mozilla.geckoview.StorageController

@Composable
internal fun CacheControls(browser: GeckoBrowser) {
    val context = LocalContext.current
    val images = browser.cachedTabs().mapNotNull { it.previewImage }
    val size = android.text.format.Formatter.formatShortFileSize(context,
        images.sumOf { it.allocationByteCount.toLong() })
    var clearing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Tab previews · " + images.size + " · " + size, style = MaterialTheme.typography.titleMedium)
        Text("Previews stay in memory. Private tabs never save previews.")
        OutlinedButton(onClick = { browser.clearPreviews() }, enabled = images.isNotEmpty()) {
            Text("Clear tab previews")
        }
        HorizontalDivider()
        Text("Website cache", style = MaterialTheme.typography.titleMedium)
        Text("Remove cached page files, previews and temporary media details. Keep cookies, history, passwords and downloads.")
        Button(enabled = !clearing, onClick = {
            clearing = true
            message = ""
            browser.clearPreviews()
            browser.cachedTabs().forEach { it.cache.clear() }
            browser.runtime.storageController.clearData(StorageController.ClearFlags.ALL_CACHES)
                .accept({
                    clearing = false
                    message = "Cache cleared"
                }, {
                    clearing = false
                    message = "Website cache could not be cleared. Try again."
                })
        }) { Text(if (clearing) "Clearing…" else "Clear cache") }
        if (message.isNotBlank()) Text(message)
    }
}
