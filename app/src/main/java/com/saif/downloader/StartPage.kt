package com.saif.downloader

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StartPage(
    browser: GeckoBrowser,
    settings: AppSettings,
    addingShortcut: Boolean,
    open: (String) -> Unit,
) {
    val privateMode = browser.current.privateMode
    val ink = if (privateMode) Color.White else MaterialTheme.colorScheme.onBackground
    var shortcuts by remember { mutableStateOf(settings.values("shortcuts")) }
    val sites = shortcuts
    var remove by remember { mutableStateOf<String?>(null) }
    remove?.let { url ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text(uiLabel("Remove shortcut?")) },
            text = { Text(url) },
            confirmButton = {
                TextButton(
                    onClick = {
                        shortcuts = shortcuts - url
                        settings.save("shortcuts", shortcuts)
                        remove = null
                    },
                ) {
                    Text(uiLabel("Remove"))
                }
            },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(uiLabel("Cancel")) } },
        )
    }
    var input by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { open("Bookmarks") }) {
                Icon(Icons.Default.Star, "Bookmarks", tint = ink)
            }
            IconButton(onClick = { browser.newTab(privateMode = !privateMode) }) {
                Icon(
                    if (privateMode) Icons.Default.Home else Icons.Default.Lock,
                    "Switch browsing mode",
                    tint = ink,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (privateMode) Icon(Icons.Default.Lock, null)
            else
                coil.compose.AsyncImage(
                    R.drawable.velox,
                    null,
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)),
                )
            Text(
                if (privateMode) uiLabel("Private browsing") else "Velox",
                style = MaterialTheme.typography.headlineMedium,
                color = ink,
            )
        }
        Spacer(Modifier.height(36.dp))
        if (!privateMode && settings.flag("shortcuts_visible", true)) {
            (sites + "").chunked(4).forEach { line ->
                Row(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
                    line.forEach { url ->
                        val domain = Uri.parse(url).host.orEmpty().removePrefix("www.")
                        val label =
                            when (domain) {
                                "" -> "Add shortcut"
                                "youtube.com", "m.youtube.com" -> "YouTube"
                                "hdhub4u.eat" -> "HDHub4u"
                                "vegamovies.is" -> "VegaMovies"
                                "toonworld4all.me" -> "ToonWorld4All"
                                "mausam.imd.gov.in" -> "IMD"
                                "ptinews.com" -> "PTI"
                                "irctc.co.in" -> "IRCTC"
                                "vegrecipesofindia.com" -> "Veg Recipes"
                                else ->
                                    domain.substringBefore('.').replaceFirstChar { it.uppercase() }
                            }
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onLongClickLabel = "Remove shortcut",
                                    onLongClick = if (url.isEmpty()) null else ({ remove = url }),
                                    onClick = {
                                        if (url.isEmpty()) open("Add shortcut")
                                        else browser.navigate(url)
                                    },
                                )
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(62.dp)
                                    .glassMotion()
                                    .lens(31, MaterialTheme.colorScheme.surface, .94f),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (url.isBlank())
                                    Icon(
                                        Icons.Default.Add,
                                        null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                else if (label == "Google") ProviderIcon("Google")
                                else if (privateMode) Icon(Icons.Default.Star, null)
                                else
                                    coil.compose.SubcomposeAsyncImage(
                                        model = "https://" + Uri.parse(url).host + "/favicon.ico",
                                        contentDescription = null,
                                        modifier = Modifier.size(34.dp),
                                        error = { Icon(Icons.Default.Star, null) },
                                        loading = { Icon(Icons.Default.Star, null) },
                                    )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (url.isEmpty()) uiLabel("Add shortcut") else label,
                                color = ink,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else if (privateMode)
            Text(
                "These tabs are excluded from saved tabs and history. Downloads stay on your device.",
                color = ink,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        Spacer(Modifier.height(22.dp))
        if (settings.flag("protection_button", true))
            TextButton(
                onClick = { open("Protection") },
                modifier = Modifier.lens(26).padding(horizontal = 8.dp),
            ) {
                Icon(Icons.Default.Lock, null, Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (settings.choice("protection", "Standard") == "Off") uiLabel("Protection off")
                    else uiLabel("You’re protected"),
                )
            }
        if (!privateMode) HomeStories(browser, settings)
        if (!privateMode && settings.flag("continueTabs", false)) {
            val recent =
                browser.tabs
                    .filter {
                        !it.privateMode && it !== browser.current && validatedUrl(it.url) != null
                    }
                    .sortedByDescending { it.lastUse }
                    .distinctBy { it.url }
                    .take(4)
            if (recent.isNotEmpty())
                Text(
                    uiLabel("Continue browsing"),
                    Modifier.fillMaxWidth().padding(8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            recent.forEach { other ->
                Text(
                    other.title.ifBlank { other.url },
                    Modifier.fillMaxWidth().clickable { browser.activate(other) }.padding(12.dp),
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!privateMode)
            listOf("history" to "Recently visited", "bookmarks" to "Bookmarks").forEach {
                (key, title) ->
                val links =
                    if (settings.flag("home_" + key, false)) settings.firstLinks(key, 4)
                    else emptyList()
                if (links.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        title,
                        Modifier.fillMaxWidth().padding(8.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    links.forEach { link ->
                        Text(
                            Uri.parse(link).host.orEmpty(),
                            Modifier.fillMaxWidth()
                                .clickable { browser.navigate(link) }
                                .padding(12.dp),
                            maxLines = 1,
                        )
                    }
                }
            }
    }
    val candidate = if ("://" in input) input.trim() else "https://" + input.trim()
    if (addingShortcut)
        AlertDialog(
            onDismissRequest = { open("") },
            title = { Text(uiLabel("Add shortcut")) },
            text = {
                OutlinedTextField(
                    input,
                    { input = it },
                    singleLine = true,
                    label = { Text(uiLabel("Website URL")) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        shortcuts = (listOf(candidate) + sites).distinct()
                        settings.save("shortcuts", shortcuts)
                        input = ""
                        open("")
                    },
                    enabled = validatedUrl(candidate) != null,
                ) {
                    Text(uiLabel("Add"))
                }
            },
            dismissButton = { TextButton(onClick = { open("") }) { Text(uiLabel("Cancel")) } },
        )
}
