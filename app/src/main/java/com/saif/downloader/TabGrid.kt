package com.saif.downloader

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoView

@Composable
internal fun TabGrid(
    browser: GeckoBrowser,
    previews: Boolean,
    settings: AppSettings,
    open: (String) -> Unit,
    close: () -> Unit,
) {
    var privateMode by remember { mutableStateOf(browser.current.privateMode) }
    var filter by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(settings.choice("tabsLayout", "Grid") == "List") }
    val colors = MaterialTheme.colorScheme
    val back = Modifier.previewBack {
        if (search) {
            search = false
            filter = ""
        } else close()
    }
    val undo = browser.undoKey
    DisposableEffect(privateMode) { onDispose { browser.dismissUndo() } }
    LaunchedEffect(undo, privateMode) {
        if (undo != null) {
            kotlinx.coroutines.delay(4500)
            browser.dismissUndo()
        }
    }
    Scaffold(
        modifier = back,
        snackbarHost = {
            if (undo != null)
                key(undo) {
                    Snackbar(
                        modifier = Modifier.padding(12.dp).sideDismiss { browser.dismissUndo() },
                        action = {
                            TextButton(onClick = { browser.undoClose() }) {
                                Text("UNDO", color = colors.inversePrimary)
                            }
                        },
                    ) {
                        Text("Tab closed")
                    }
                }
        },
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(shape = CircleShape, color = colors.surfaceVariant) {
                    Row {
                        IconButton(
                            onClick = {
                                search = !search
                                filter = ""
                            },
                        ) {
                            Icon(Icons.Default.Search, "Search tabs")
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Default.MoreVert, "Tab options")
                            }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Close overview") },
                                    onClick = {
                                        menu = false
                                        close()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Tab settings") },
                                    onClick = {
                                        menu = false
                                        open("Tab settings")
                                    },
                                )
                            }
                        }
                    }
                }
                FloatingActionButton(
                    onClick = {
                        browser.newTab(privateMode = privateMode)
                        close()
                    },
                    containerColor = colors.primaryContainer,
                ) {
                    Icon(Icons.Default.Add, "New tab")
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).modeReveal(privateMode, colors.background)) {
            Row(
                Modifier.fillMaxWidth().background(colors.surface),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(true, false).forEach { mode ->
                    Column(
                        Modifier.weight(1f).clickable {
                            privateMode = mode
                            filter = ""
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(54.dp), contentAlignment = Alignment.Center) {
                            if (mode) Icon(Icons.Default.Lock, "Private tabs")
                            else
                                Text(
                                    browser.tabs.count { !it.privateMode }.toString(),
                                    Modifier.border(
                                            1.6.dp,
                                            colors.onSurface,
                                            RoundedCornerShape(6.dp),
                                        )
                                        .padding(horizontal = 8.dp),
                                )
                        }
                        Spacer(
                            Modifier.size(32.dp, 3.dp)
                                .background(
                                    if (mode == privateMode) colors.primary else Color.Transparent,
                                    CircleShape,
                                ),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        list = !list
                        settings.choose("tabsLayout", if (list) "List" else "Grid")
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    if (list) Icon(Icons.Default.List, "Switch to grid")
                    else Text("⊞", style = MaterialTheme.typography.headlineMedium)
                }
                IconButton(onClick = { open("History") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.DateRange, "Recently closed tabs")
                }
            }
            if (search)
                OutlinedTextField(
                    filter,
                    { filter = it },
                    Modifier.fillMaxWidth().padding(12.dp),
                    singleLine = true,
                    placeholder = { Text("Search tabs") },
                    shape = CircleShape,
                )
            val visible =
                browser.tabs.filter {
                    it.privateMode == privateMode &&
                        (it.title + " " + it.url).contains(filter, true)
                }
            if (visible.isEmpty())
                Text(
                    if (filter.isNotBlank()) "No matching tabs"
                    else if (privateMode) "No private tabs" else "No open tabs",
                    Modifier.padding(24.dp),
                )
            key(privateMode) {
                LazyVerticalGrid(
                    if (list) GridCells.Fixed(1) else GridCells.Adaptive(148.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    items(visible, key = { it.previewKey }) { item ->
                        val active = item == browser.current
                        Surface(
                            onClick = {
                                browser.activate(item)
                                close()
                            },
                            modifier =
                                Modifier.sideDismiss {
                                    browser.closeTab(browser.tabs.indexOf(item), true)
                                },
                            shape = RoundedCornerShape(16.dp),
                            border = if (active) BorderStroke(3.dp, colors.primary) else null,
                            color = colors.surface,
                            shadowElevation = 2.dp,
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val domain = Uri.parse(item.url).host.orEmpty().removePrefix("www.")
                                    Column(
                                        Modifier.weight(1f)
                                            .padding(start = 12.dp, top = 7.dp, bottom = 7.dp),
                                    ) {
                                        Text(
                                            item.title.ifBlank {
                                                item.pageTitle.ifBlank {
                                                    domain.ifBlank {
                                                        if (item.surface == TabSurface.HOME) "New tab"
                                                        else "Opening page…"
                                                    }
                                                }
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                        if (domain.isNotBlank())
                                            Text(
                                                domain,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                    }
                                    IconButton(
                                        onClick = {
                                            browser.closeTab(browser.tabs.indexOf(item), true)
                                        },
                                    ) {
                                        Icon(Icons.Default.Close, "Close tab", Modifier.size(18.dp))
                                    }
                                }
                                if (!list)
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .aspectRatio(1.06f)
                                            .background(colors.background),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val image = item.previewImage
                                        if (image != null && previews && !privateMode)
                                            Image(
                                                image.asImageBitmap(),
                                                "Page preview",
                                                Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop,
                                                alignment = Alignment.TopCenter,
                                            )
                                        else if (privateMode) Icon(Icons.Default.Lock, "Private tab")
                                        else if (item.surface == TabSurface.HOME)
                                            coil.compose.AsyncImage(
                                                R.drawable.velox,
                                                null,
                                                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
                                            )
                                        else if (item.url.isBlank()) Text("Opening page…")
                                        else {
                                            val uri = Uri.parse(item.url)
                                            val site = uri.host.orEmpty().removePrefix("www.")
                                            Column(
                                                Modifier.fillMaxWidth().padding(10.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = colors.primaryContainer,
                                                ) {
                                                    Text(
                                                        site.take(1).uppercase().ifBlank { "V" },
                                                        Modifier.padding(
                                                            horizontal = 15.dp,
                                                            vertical = 8.dp,
                                                        ),
                                                        style = MaterialTheme.typography.titleLarge,
                                                    )
                                                }
                                                Text(
                                                    site,
                                                    Modifier.padding(top = 5.dp),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.labelMedium,
                                                )
                                                Text(
                                                    uri.lastPathSegment.orEmpty().replace('-', ' '),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                    }
                            }
                        }
                    }
                    if (!privateMode && settings.flag("tabReport", true))
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TextButton(onClick = { open("Protection") }) {
                                    Icon(Icons.Default.Lock, null, Modifier.size(16.dp))
                                    Text("  Privacy report")
                                }
                            }
                        }
                }
            }
        }
    }
}

internal fun takeTabPreview(
    view: GeckoView,
    tab: GeckoTab,
    browser: GeckoBrowser,
) {
    if (
        tab.privateMode ||
            tab.url.isBlank() ||
            view.session !== tab.session ||
            !view.isAttachedToWindow ||
            view.width < 2
    ) {
        return
    }
    val url = tab.url
    val generation = tab.generation
    val serial = ++tab.snapshotSerial
    runCatching {
        view
            .capturePixels()
            .accept(
                { frame ->
                    if (frame == null || frame.width < 2 || frame.height < 2) {
                        return@accept
                    }
                    browser.fileScope.launch {
                        val thumb = runCatching {
                            val source =
                                if (
                                    android.os.Build.VERSION.SDK_INT >= 26 &&
                                        frame.config == android.graphics.Bitmap.Config.HARDWARE
                                )
                                    frame.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                                        ?: return@runCatching null
                                else frame
                            val h = minOf(source.height, source.width)
                            val result =
                                android.graphics.Bitmap.createBitmap(
                                    320,
                                    (320L * h / source.width).toInt().coerceAtLeast(1),
                                    android.graphics.Bitmap.Config.ARGB_8888,
                                )
                            android.graphics
                                .Canvas(result)
                                .drawBitmap(
                                    source,
                                    android.graphics.Rect(0, 0, source.width, h),
                                    android.graphics.Rect(0, 0, result.width, result.height),
                                    android.graphics.Paint(
                                        android.graphics.Paint.FILTER_BITMAP_FLAG,
                                    ),
                                )
                            val first = result.getPixel(0, 0)
                            result.takeIf {
                                (0 until result.height step 6).any { y ->
                                    (0 until result.width step 6).any { x ->
                                        result.getPixel(x, y) != first
                                    }
                                }
                            }
                        }
                            .getOrNull()
                        withContext(Dispatchers.Main) {
                            if (
                                thumb != null &&
                                    tab in browser.tabs &&
                                    tab.url == url &&
                                    generation == tab.generation &&
                                    serial == tab.snapshotSerial
                            )
                                tab.previewImage = thumb
                            }
                    }
                },
                { /* Keep the placeholder if Gecko cannot capture a frame. */ },
            )
    }
}

@Composable
private fun Modifier.sideDismiss(dismiss: () -> Unit): Modifier {
    var offset by remember { mutableFloatStateOf(0f) }
    val trigger by rememberUpdatedState(dismiss)
    return graphicsLayer { translationX = offset }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragCancel = { offset = 0f },
                onDragEnd = {
                    val close = shouldDismiss(offset, size.width)
                    offset = 0f
                    if (close) trigger()
                },
            ) { change, dx ->
                change.consume()
                offset += dx
            }
        }
}
