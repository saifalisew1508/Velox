package com.saif.downloader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.mozilla.geckoview.StorageController.ClearFlags

internal enum class DataCategory(
    val label: String,
    val quitKey: String,
    val mask: Long = 0L,
    val quitDefault: Boolean = true
) {
    TABS("Open tabs and groups", "quitTabs"),
    HISTORY("Browsing history and recently closed tabs", "quitHistory"),
    SEARCHES("Search history", "quitSearches"),
    COOKIES("Cookies and site data", "quitCookies",
        ClearFlags.COOKIES or ClearFlags.DOM_STORAGES or ClearFlags.AUTH_SESSIONS),
    CACHE("Cached images, files and tab previews", "quitCache", ClearFlags.ALL_CACHES),
    PERMISSIONS("Site permissions and settings", "quitPermissions", ClearFlags.SITE_SETTINGS),
    DOWNLOADS("Hide finished downloads from history", "quitDownloads", quitDefault = false);

    fun onQuit(settings: AppSettings): Boolean {
        // Older versions used the same preference for both kinds of history.
        val fallback = if (this == SEARCHES) settings.flag("quitHistory", true) else quitDefault
        return settings.flag(quitKey, fallback)
    }
}

@Composable
internal fun BrowsingDataControls(settings: AppSettings, browser: GeckoBrowser, onQuit: Boolean = false) {
    var enabled by remember { mutableStateOf(!onQuit || settings.flag("quit_clear", false)) }
    var selection by remember {
        mutableStateOf(
            if (onQuit) DataCategory.values().filter { it.onQuit(settings) }.toSet()
            else emptySet<DataCategory>()
        )
    }
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(settings.historyEnabled) }
    var searches by remember { mutableStateOf(settings.searchHistory) }

    if (onQuit) {
        Row(Modifier.settingsCapsule().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Show Quit and clear data in the menu", Modifier.weight(1f))
            Switch(enabled, {
                settings.setFlag("quit_clear", it)
                enabled = it
            })
        }
        Text("Only when you choose Quit in Velox. Swiping the app away does not trigger this.", Modifier.padding(16.dp))
    } else {
        Row(Modifier.settingsCapsule().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Do not save browsing history", Modifier.weight(1f))
            Switch(!history, { history = !it; settings.historyEnabled = history })
        }
        Row(Modifier.settingsCapsule().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Do not save search history", Modifier.weight(1f))
            Switch(!searches, { searches = !it; settings.searchHistory = searches })
        }
        Text("Disabling search history also clears previous searches.", Modifier.padding(16.dp))
    }
    if (!enabled) return
    Text("Choose what to clear in Gecko tabs. Downloads stay on your device. Hidden entries keep their file records. Clearing cookies can sign you out.", Modifier.padding(16.dp))
    DataCategory.values().forEach { category ->
        val checked = category in selection
        val count = when (category) {
            DataCategory.TABS -> browser.tabs.size
            DataCategory.HISTORY -> settings.values("history").size
            DataCategory.SEARCHES -> settings.values("searches").size
            else -> null
        }
        Row(
            Modifier.settingsCapsule().toggleable(checked, enabled = !busy, role = Role.Checkbox) { value ->
                status = ""
                if (onQuit) {
                    if (category == DataCategory.HISTORY)
                        settings.setFlag("quitSearches", DataCategory.SEARCHES in selection)
                    settings.setFlag(category.quitKey, value)
                }
                selection = if (value) selection + category else selection - category
            }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked, null, enabled = !busy)
            Text(category.label + (count?.let { " · $it" } ?: ""), Modifier.padding(start = 12.dp))
        }
    }
    if (onQuit) return
    Button(onClick = { ask = true }, enabled = selection.isNotEmpty() && !busy,
        modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(if (busy) "Clearing…" else "Delete browsing data")
    }
    if (status.isNotEmpty()) Text(status, Modifier.padding(16.dp))
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Clear selected data?") },
        text = { Text(selection.joinToString("\n") { it.label } + "\n\nSaved files and bookmarks will stay on this device.") },
        confirmButton = {
            TextButton(onClick = {
                ask = false
                busy = true
                browser.clearBrowsingData(selection) { success ->
                    busy = false
                    status = if (success) "Selection cleared" else "Some data could not be cleared. Try again."
                    if (success) selection = emptySet()
                }
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancel") } }
    )
}
