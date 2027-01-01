package com.saif.downloader

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun organizedTabs(
    browser: GeckoBrowser,
    settings: AppSettings,
    privateMode: Boolean,
    search: String,
): List<GeckoTab> {
    val tabs = browser.tabs.filter { it.privateMode == privateMode }
    if (privateMode) return tabs.filter { (it.title + " " + it.url).contains(search, true) }
    val groupsEnabled = settings.flag("tabGroups", true)
    val names = if (groupsEnabled) tabs.map { it.tabGroup }.filter(String::isNotBlank).distinct() else emptyList()
    val now = remember { System.currentTimeMillis() }
    val inactive = if (settings.flag("inactiveTabs", true)) tabs.filter {
        it !== browser.current && it.url.isNotBlank() && isInactiveTab(it.lastUse, now)
    } else emptyList()
    var selected by remember { mutableStateOf<String?>(null) }
    var archive by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    val group = selected?.takeIf { it in names }
    val showInactive = archive && inactive.isNotEmpty()
    if (groupsEnabled || inactive.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(group == null && !showInactive, { selected = null; archive = false },
                { Text(if (inactive.isEmpty()) "All" else "Active") })
            if (inactive.isNotEmpty()) FilterChip(showInactive, { archive = true; selected = null },
                { Text("Inactive · " + inactive.size) })
            if (groupsEnabled) TextButton(onClick = { manage = true }) { Text("Manage groups") }
            names.forEach { name ->
                FilterChip(group == name, { selected = name; archive = false }, { Text(name) })
            }
        }
    }
    if (manage) GroupEditor(tabs, names, group, { manage = false }) { chosen, name ->
        chosen.forEach { if (it in browser.tabs && !it.privateMode) it.tabGroup = name }
        browser.persist()
        selected = name.ifBlank { null }
        archive = false
        manage = false
    }
    return when {
        search.isNotBlank() -> tabs.filter {
            (it.title + " " + it.url).contains(search, true) ||
                (groupsEnabled && it.tabGroup.contains(search, true))
        }
        showInactive -> inactive
        group != null -> tabs.filter { it.tabGroup == group }
        else -> tabs.filterNot { it in inactive }
    }
}

@Composable
private fun GroupEditor(
    tabs: List<GeckoTab>,
    names: List<String>,
    group: String?,
    dismiss: () -> Unit,
    apply: (List<GeckoTab>, String) -> Unit,
) {
    var name by remember { mutableStateOf(group.orEmpty()) }
    val selected = remember { tabs.filter { it.tabGroup == group }.toMutableStateList() }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Organize tabs") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.filterNot(Char::isISOControl).take(40) },
                    singleLine = true, label = { Text("New or existing group") })
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    names.forEach { value -> TextButton(onClick = { name = value }) { Text(value) } }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    tabs.forEach { tab ->
                        Row(Modifier.fillMaxWidth().clickable {
                            if (tab in selected) selected.remove(tab) else selected.add(tab)
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(tab in selected, null)
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(tab.title.ifBlank { tab.url.ifBlank { "New tab" } },
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (tab.tabGroup.isNotBlank()) Text(tab.tabGroup, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                TextButton(enabled = selected.isNotEmpty(), onClick = { apply(selected.toList(), "") }) {
                    Text("Ungroup selected")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && selected.isNotEmpty(),
                onClick = { apply(selected.toList(), name.trim()) }) { Text("Move selected") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
