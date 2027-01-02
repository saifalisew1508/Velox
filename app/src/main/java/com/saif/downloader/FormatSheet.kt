package com.saif.downloader

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormatSheet(
    browser: GeckoBrowser,
    requestedId: String,
    close: () -> Unit,
    scanPage: () -> Unit,
    file: (MediaLinkResult) -> Unit,
    stream: (String, String, MediaRequestContext) -> Unit,
) {
    val tab = browser.current
    val context = LocalContext.current
    val data = tab.videoCatalog?.takeIf { it.id == requestedId && youtubeId(tab.url) == requestedId }
    var timeout by remember(tab, requestedId, tab.generation) { mutableStateOf(false) }
    var error by remember(data) { mutableStateOf("") }
    var expanded by remember(data) { mutableIntStateOf(-1) }
    var category by remember(data) { mutableStateOf("All") }
    val notice = when {
        browser.bridgeStatus.startsWith("Media detector failed") -> "Media detection failed to start. Reopen Velox."
        tab.formatStatus == "login" -> "YouTube requires sign-in. Open the page to continue."
        tab.formatStatus == "live" -> "Live broadcasts are not available as complete files."
        tab.formatStatus == "protected" -> "Protected streams cannot be saved."
        tab.formatStatus == "restricted" -> "The player only provided restricted formats. No direct file is available."
        tab.formatStatus == "unavailable" -> "YouTube marked this video as unavailable."
        timeout -> "No direct files found. Open the page to check for consent or start playback."
        else -> ""
    }
    LaunchedEffect(tab, requestedId, tab.generation, data) {
        if (data == null) {
            delay(18000)
            timeout = true
        }
    }
    fun download(row: VideoFormat, audio: VideoFormat? = null, variant: MediaVariant? = null) {
        if (data == null || data !== tab.videoCatalog || browser.current !== tab ||
            youtubeId(tab.url) != requestedId || (audio != null && !row.compatible(audio))) return
        val now = System.currentTimeMillis() / 1000
        if (row.expired(now) || audio?.expired(now) == true) {
            error = "This link expired. Reload the video for fresh links."
            return
        }
        val request = MediaRequestContext(publicOrigin(tab.url), data.agent, audio?.url,
            directPair = audio != null, privateMode = tab.privateMode,
            webmPair = audio != null && row.mime == "video/webm")
        val quality = row.quality.ifBlank { if (row.bitrate > 0) "${row.bitrate / 1000}k" else "" }
        val name = safeFileName(data.title.take(100) + " " + (variant?.label ?: quality) +
            (audio?.language ?: row.language).take(24).let { if (it.isBlank()) "" else " $it" })
        close()
        if (row.manifest) stream(variant?.url ?: row.url, name,
            request.copy(audioTrack = variant?.audioUrl, dashKey = variant?.dashKey))
        else if (audio != null) stream(row.url, name, request)
        else file(MediaLinkResult(row.url, if (row.audio) "Audio" else "Video",
            title = "$name.${row.container}", mime = row.mime, request = request))
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).navigationBarsPadding()) {
            Text(data?.title ?: "YouTube formats", style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (data == null) {
                if (notice.isEmpty()) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    Text(if (tab.loadProgress < 100) "Opening video · ${tab.loadProgress}%"
                        else "Checking available audio and video…")
                } else Text(notice, Modifier.padding(vertical = 12.dp))
                Row {
                    TextButton(onClick = close) { Text("View page") }
                    if (notice.isNotEmpty()) TextButton(onClick = {
                        timeout = false
                        browser.navigate(sharedVideoPage("https://youtu.be/$requestedId"))
                    }) { Text(uiLabel("Retry")) }
                }
                if (youtubeId(tab.url) == requestedId && tab.videoPresent && tab.formatStatus in setOf("", "missing")) {
                    TextButton(onClick = scanPage) { Text("Check media playing on this page") }
                }
            } else {
                val shown = remember(data, category) {
                    data.rows.filter { category == "All" || (category == "Audio") == it.audio }
                }
                val initial = remember(shown) { suggestedFormat(shown) }
                var selected by remember(data, category) { mutableStateOf(initial) }
                var track by remember(data, category, selected) {
                    mutableStateOf(selected?.partners(data.rows)?.firstOrNull())
                }
                val listState = rememberLazyListState()
                LaunchedEffect(data, category) {
                    listState.scrollToItem(initial?.let { shown.indexOf(it) }?.coerceAtLeast(0) ?: 0)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Video", "Audio").forEach { label ->
                        FilterChip(category == label, { category = label; expanded = -1 }, { Text(label) })
                    }
                }
                if (shown.isEmpty()) Text("No $category formats available", Modifier.padding(16.dp))
                LazyColumn(Modifier.weight(1f, fill = false), state = listState) {
                    items(shown, key = { data.rows.indexOf(it) }) { row ->
                        val index = data.rows.indexOf(row)
                        val partners = remember(data, row) { row.partners(data.rows) }
                        val active = selected == row
                        val audio = if (active) track else partners.firstOrNull()
                        val size = row.downloadSize(audio)
                        val quality = row.quality.ifBlank { if (row.height > 0) "${row.height}p" else "" }
                        val kind = when {
                            row.manifest -> "Playlist"
                            row.audio -> "Audio"
                            row.adaptive && audio == null -> "Video only"
                            else -> "Video + audio"
                        }
                        val title = listOf(quality, row.container.uppercase(), kind)
                            .filter { it.isNotBlank() }.joinToString(" · ")
                        Row(
                            Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton) {
                                selected = row
                                expanded = -1
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium)
                                Text(listOf(row.language, row.codec,
                                    if (row.fps > 0) "${row.fps} fps" else "",
                                    if (row.bitrate > 0) "${row.bitrate / 1000} kbps" else "")
                                    .filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (size != null) Text((if (size.second) "≈ " else "") +
                                Formatter.formatShortFileSize(context, size.first),
                                style = MaterialTheme.typography.labelMedium)
                            RadioButton(active, null, Modifier.padding(start = 10.dp))
                        }
                        if (active) {
                            if (partners.isNotEmpty()) {
                                var choosing by remember { mutableStateOf(false) }
                                Box {
                                    TextButton(onClick = { choosing = true }) {
                                        Text((track?.audioLabel ?: "Video only") + " ▾")
                                    }
                                    DropdownMenu(choosing, { choosing = false }, Modifier.heightIn(max = 280.dp)) {
                                        partners.forEach { choice ->
                                            DropdownMenuItem(text = { Text(choice.audioLabel) }, onClick = {
                                                track = choice
                                                choosing = false
                                            })
                                        }
                                        DropdownMenuItem(text = { Text("Video only") }, onClick = {
                                            track = null
                                            choosing = false
                                        })
                                    }
                                }
                            }
                            if (!tab.privateMode) {
                                TextButton(onClick = { expanded = if (expanded == index) -1 else index }) {
                                    Text(if (expanded == index) "Hide link" else "Show link")
                                }
                                if (expanded == index) {
                                    Text("Keep this temporary URL private.", style = MaterialTheme.typography.labelSmall)
                                    SelectionContainer { Text(row.url, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                selected?.let { row ->
                    if (row.manifest) {
                        PlaylistFormats(row, MediaRequestContext(publicOrigin(tab.url), data.agent,
                            privateMode = tab.privateMode)) { download(row, variant = it) }
                    } else {
                        val label = row.quality.ifBlank { if (row.height > 0) "${row.height}p" else "" }
                        val kind = when {
                            row.audio -> "Audio"
                            row.adaptive && track == null -> "Video only"
                            else -> "With audio"
                        }
                        Button(onClick = { download(row, track) }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Text("Download $label · ${row.container.uppercase()} · $kind")
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Save only with permission. ≈ means estimated.", Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = { browser.reload(); error = "" }) { Text(uiLabel("Refresh")) }
                    TextButton(onClick = close) { Text(uiLabel("Close")) }
                }
            }
        }
    }
}

@Composable
private fun PlaylistFormats(row: VideoFormat, request: MediaRequestContext, choose: (MediaVariant?) -> Unit) {
    var loading by remember(row) { mutableStateOf(false) }
    var result by remember(row) { mutableStateOf<MediaLinkResult?>(null) }
    LaunchedEffect(row, loading) {
        if (loading) {
            result = withContext(Dispatchers.IO) {
                MediaProbe.enrich(MediaLinkResult(row.url, row.container, request = request))
            }
            loading = false
        }
    }
    val info = result
    when {
        loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        info == null -> TextButton(onClick = { loading = true }) { Text("Show playlist qualities") }
        info.isProtected || info.live -> Text("Protected or live playlists cannot be saved.")
        !info.verified || info.kind != row.container -> {
            Text(info.failure ?: "No valid playlist was found.")
            TextButton(onClick = { loading = true }) { Text("Try again") }
        }
        info.variants.isEmpty() && info.kind == "HLS" ->
            TextButton(onClick = { choose(null) }) { Text("Download playlist") }
        info.variants.isEmpty() -> Text("No supported video representations.")
        else -> {
            var expanded by remember { mutableStateOf(true) }
            Box {
                TextButton(onClick = { expanded = true }) { Text("Choose video quality ▾") }
                DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 300.dp)) {
                    info.variants.forEach { variant ->
                        val rate = variant.bandwidth?.let { " · ${it / 1000} kbps" }.orEmpty()
                        DropdownMenuItem(
                            text = { Text(variant.label + rate + if (variant.audioMissing) " · Missing audio" else "") },
                            enabled = !variant.audioMissing &&
                                (if (info.kind == "DASH") variant.dashKey != null else variant.url != null),
                            onClick = { expanded = false; choose(variant) }
                        )
                    }
                }
            }
        }
    }
}
