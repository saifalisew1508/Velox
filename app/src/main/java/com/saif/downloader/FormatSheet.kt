package com.saif.downloader

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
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
    LaunchedEffect(tab, requestedId, tab.generation, data) {
        if (data == null) {
            delay(12000)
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
                if (!timeout) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
                Text(if (timeout) "No direct formats were found. This page may require playback, consent or sign-in, or provide only restricted streams."
                    else "Looking for available video and audio formats…", Modifier.padding(vertical = 12.dp))
                Row {
                    TextButton(onClick = close) { Text("View page") }
                    if (timeout) TextButton(onClick = {
                        timeout = false
                        browser.navigate(sharedVideoPage("https://youtu.be/$requestedId"))
                    }) { Text("Retry") }
                }
                if (timeout && youtubeId(tab.url) == requestedId && tab.videoPresent) {
                    TextButton(onClick = scanPage) { Text("Check media playing on this page") }
                }
            } else {
                val audioRows = remember(data) { data.rows.filter { it.audio } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Video", "Audio").forEach { label ->
                        FilterChip(category == label, { category = label; expanded = -1 }, { Text(label) })
                    }
                }
                Text("Only download media you have permission to save. Direct links expire.",
                    style = MaterialTheme.typography.bodySmall)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                Row {
                    TextButton(onClick = { browser.reload(); error = "" }) { Text("Refresh") }
                    TextButton(onClick = close) { Text("Close") }
                }
                val shown = data.rows.filter { category == "All" || (category == "Audio") == it.audio }
                if (shown.isEmpty()) Text("No $category formats available", Modifier.padding(16.dp))
                LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(shown, key = { data.rows.indexOf(it) }) { row ->
                        val index = data.rows.indexOf(row)
                        val partners = remember(row, audioRows) { row.partners(audioRows) }
                        var audioIndex by remember(row, partners) { mutableIntStateOf(0) }
                        val partner = partners.getOrNull(audioIndex)
                        val quality = row.quality.ifBlank { if (row.height > 0) "${row.height}p" else "" }
                        val kind = when {
                            row.manifest -> "Playlist"
                            row.audio -> "Audio"
                            row.adaptive -> "Video only"
                            else -> "Video + audio"
                        }
                        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Text(listOf(quality, row.container.uppercase(), kind).filter { it.isNotBlank() }
                                .joinToString(" · "), style = MaterialTheme.typography.titleMedium)
                            Text(listOf(row.language, row.codec,
                                if (row.fps > 0) "${row.fps} fps" else "",
                                if (row.bitrate > 0) "${row.bitrate / 1000} kbps" else "",
                                if (row.bytes > 0) Formatter.formatShortFileSize(context, row.bytes) else "")
                                .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            if (partner != null) {
                                if (partners.size > 1) {
                                    var choosing by remember { mutableStateOf(false) }
                                    Box {
                                        TextButton(onClick = { choosing = true }) {
                                            Text("Audio · " + partner.audioLabel + " ▾")
                                        }
                                        DropdownMenu(choosing, { choosing = false }, Modifier.heightIn(max = 280.dp)) {
                                            partners.forEachIndexed { number, track ->
                                                DropdownMenuItem(text = { Text(track.audioLabel) }, onClick = {
                                                    audioIndex = number
                                                    choosing = false
                                                })
                                            }
                                        }
                                    }
                                }
                                Button(onClick = { download(row, partner) }) { Text("Download with audio") }
                            }
                            if (row.manifest) {
                                PlaylistFormats(row, MediaRequestContext(publicOrigin(tab.url), data.agent,
                                    privateMode = tab.privateMode)) { download(row, variant = it) }
                            }
                            Row {
                                if (!row.manifest) TextButton(onClick = { download(row) }) {
                                    Text(if (row.adaptive && !row.audio) "Video only" else "Download")
                                }
                                if (!tab.privateMode) TextButton(onClick = { expanded = if (expanded == index) -1 else index }) {
                                    Text(if (expanded == index) "Hide link" else "Show link")
                                }
                            }
                            if (expanded == index && !tab.privateMode) {
                                Text("This personal link may include a temporary token. Keep it private.",
                                    style = MaterialTheme.typography.labelSmall)
                                SelectionContainer { Text(row.url, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                        HorizontalDivider()
                    }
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
