package com.saif.downloader

import android.content.Intent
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSessionSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserMenu(
    browser: GeckoBrowser,
    settings: AppSettings,
    offerDefault: Boolean,
    menuImage: Backdrop?,
    navigate: (String) -> Unit,
) {
    val tab = browser.current
    val context = LocalContext.current
    val site = tab.surface != TabSurface.HOME && validatedUrl(tab.url) != null
    val colors = MaterialTheme.colorScheme
    var more by remember { mutableStateOf(false) }
    var expandedAddons by remember { mutableStateOf(false) }
    val installed = browser.addons.installedList
    val available =
        remember(installed, tab.privateMode) {
            installed.filter {
                it.metaData?.enabled == true &&
                    (!tab.privateMode || it.metaData?.allowedInPrivateBrowsing == true)
            }
        }
    val scene = LocalScene.current
    DisposableEffect(scene) {
        scene.pauseWallpaperSampling = true
        onDispose { scene.pauseWallpaperSampling = false }
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val showDefault = remember(site) { !site && offerDefault }
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val dispatch by rememberUpdatedState(navigate)
    var leaving by remember { mutableStateOf(false) }
    // Local actions such as share and reload still run in the original click event.
    // For a destination, finish the sheet's own transition before replacing the dialog.
    val open: (String) -> Unit = { destination ->
        if (!leaving) {
            if (destination.isEmpty() || !motion.enabled) dispatch(destination)
            else {
                leaving = true
                scope.launch {
                    try {
                        sheet.hide()
                        if (!sheet.isVisible) dispatch(destination)
                    } finally {
                        leaving = false
                    }
                }
            }
        }
    }
    @Composable
    fun RowScope.action(
        icon: ImageVector,
        name: String,
        enabled: Boolean = true,
        click: () -> Unit,
    ) {
        Column(
            Modifier.weight(1f)
                .glassMotion()
                .clickable(enabled = enabled, onClick = click)
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val tint = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = .38f)
            if (name == "Downloads") DownloadGlyph(tint) else Icon(icon, null, tint = tint)
            Spacer(Modifier.height(5.dp))
            Text(
                uiLabel(name),
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    @Composable
    fun entry(
        icon: ImageVector,
        name: String,
        detail: String = "",
        click: () -> Unit = { open(name) },
    ) {
        Row(
            Modifier.fillMaxWidth()
                .glassMotion()
                .clickable(onClick = click)
                .padding(horizontal = 17.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = colors.onSurfaceVariant)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(uiLabel(name), style = MaterialTheme.typography.titleMedium)
                if (detail.isNotBlank())
                    Text(
                        uiLabel(detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
            }
            if (name == "Desktop site") Text(uiLabel(if (tab.desktop) "On" else "Off"))
            if (name == "More")
                Icon(
                    if (more) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    null,
                )
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!leaving) dispatch("") },
        sheetState = sheet,
        containerColor = Color.Transparent,
        dragHandle = null,
    ) {
        FrostPanel(
            Modifier.fillMaxWidth(),
            overlay = menuImage,
            wallpaper = tab.surface == TabSurface.HOME && !tab.privateMode,
        ) {
            Column(
                Modifier.fillMaxWidth().menuEntrance()
                    .pointerInput(leaving) {
                        if (leaving) awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial)
                                .changes.forEach { it.consume() }
                        }
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp)
                    .size(34.dp, 4.dp).background(colors.onSurface.copy(alpha = .58f), CircleShape))
                if (showDefault)
                    Row(
                        Modifier.fillMaxWidth()
                            .glassMotion()
                            .lens(24)
                            .clickable {
                                open("")
                                defaultBrowser(context)
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                uiLabel("Make Velox your default"),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(uiLabel("Open links in Velox"), style = MaterialTheme.typography.bodySmall)
                        }
                        coil.compose.AsyncImage(
                            R.drawable.velox,
                            null,
                            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)),
                        )
                    }
                MenuShortcuts(
                    settings,
                    available.size,
                    expandedAddons,
                    if (site && !tab.privateMode) AdBlock.host(tab.url) else "",
                    open,
                ) {
                    if (available.isEmpty() || !site) {
                        browser.manageId = ""
                        open("Extensions")
                    } else expandedAddons = !expandedAddons
                }
                if (site)
                    Row(Modifier.fillMaxWidth()) {
                        action(Icons.Default.ArrowBack, "Back", browser.canReturn(tab)) {
                            open("")
                            browser.goBack(tab)
                        }
                        action(Icons.Default.ArrowForward, "Forward", tab.forward) {
                            open("")
                            tab.session.goForward()
                        }
                        action(Icons.Default.Share, "Share") {
                            open("")
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND)
                                        .setType("text/plain")
                                        .putExtra(Intent.EXTRA_TEXT, tab.url),
                                    "Share",
                                ),
                            )
                        }
                        action(Icons.Default.Refresh, "Refresh") {
                            open("")
                            browser.reload()
                        }
                    }
                if (site || more || expandedAddons)
                    Column(
                        Modifier.fillMaxWidth().lens(26, colors.surface, .83f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (expandedAddons) {
                            available.forEach { ext ->
                                val command = browser.addons.action(ext, tab.session)
                                fun manage() {
                                    browser.manageId = ext.id
                                    open("Extensions")
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        Modifier.weight(1f)
                                            .clickable {
                                                if (command == null) manage()
                                                else {
                                                    open("")
                                                    command.click()
                                                }
                                            }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AddonIcon(ext)
                                        Text(ext.metaData?.name ?: ext.id, Modifier.weight(1f))
                                        command
                                            ?.badgeText
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { Text(it, color = colors.primary) }
                                    }
                                    IconButton(onClick = { manage() }) {
                                        Icon(Icons.Default.Settings, "Extension settings")
                                    }
                                }
                            }
                            entry(Icons.Default.Settings, "Manage extensions") {
                                browser.manageId = ""
                                open("Extensions")
                            }
                        }
                        if (site) {
                            entry(Icons.Default.Star, "Bookmark page") {
                                settings.save(
                                    "bookmarks",
                                    listOf(tab.url) + settings.values("bookmarks"),
                                )
                                open("")
                            }
                            entry(Icons.Default.Search, "Find in page")
                            entry(Icons.Default.Settings, "Desktop site") {
                                tab.desktop = !tab.desktop
                                tab.session.settings.userAgentMode =
                                    if (tab.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                                    else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                                tab.session.settings.viewportMode =
                                    if (tab.desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                                    else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                                browser.reload()
                                open("")
                            }
                        }
                        if (site) entry(Icons.Default.MoreVert, "More") { more = !more }
                        if (more) {
                            entry(Icons.Default.Add, "New tab") {
                                browser.newTab()
                                open("")
                            }
                            entry(Icons.Default.Lock, "Private tab") {
                                browser.newTab(privateMode = true)
                                open("")
                            }
                            entry(Icons.Default.Home, "Home") {
                                browser.home()
                                open("")
                            }

                            if (site) {
                                if (settings.toolEnabled("translations"))
                                    entry(Icons.Default.Edit, "Translate page")
                                if (settings.toolEnabled("summaries"))
                                    entry(Icons.Default.List, "Summarize page") { open("Summary") }
                                if (settings.toolEnabled("listen"))
                                    entry(Icons.Default.PlayArrow, "Listen to page")
                                entry(Icons.Default.Warning, "Report broken site") {
                                    open("Report site")
                                }
                                entry(Icons.Default.Star, "Add to shortcuts") {
                                    settings.save(
                                        "shortcuts",
                                        listOf(tab.url) + settings.values("shortcuts"),
                                    )
                                    android.widget.Toast.makeText(
                                            context,
                                            "Shortcut saved",
                                            android.widget.Toast.LENGTH_SHORT,
                                        )
                                        .show()
                                    open("")
                                }
                                entry(Icons.Default.Home, "Add app to Home screen") {
                                    open("Pin page")
                                }
                                entry(Icons.Default.Add, "Save to collection") {
                                    open("Collections")
                                }
                                entry(Icons.Default.ArrowForward, "Open in app") {
                                    open("External app")
                                }
                                entry(Icons.Default.KeyboardArrowDown, "Save as PDF") {
                                    open("Save PDF")
                                }
                                entry(Icons.Default.List, "Print")
                                entry(Icons.Default.PlayArrow, "Find media")
                            } else entry(Icons.Default.List, "Collections")
                            entry(Icons.Default.List, "Files")
                            entry(Icons.Default.Refresh, "Legacy browser")
                        }
                    }
                Row(Modifier.fillMaxWidth().lens(24, colors.surface, .82f)) {
                    action(Icons.Default.DateRange, "History") { open("History") }
                    action(Icons.Default.Star, "Bookmarks") { open("Bookmarks") }
                    action(Icons.Default.KeyboardArrowDown, "Downloads") { open("Downloads") }
                    action(Icons.Default.Lock, "Passwords") { open("Passwords") }
                }
                Column(
                    Modifier.lens(26, colors.surface, .83f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!site) {

                        entry(Icons.Default.Edit, "Customize homepage")
                    }
                    entry(Icons.Default.Settings, "Settings")
                    if (!site) entry(Icons.Default.MoreVert, "More") { more = !more }
                    if (settings.flag("quit_clear", false))
                        entry(Icons.Default.Close, "Quit and clear data") {
                            open("Quit")
                        }
                }
            }
        }
    }
}
