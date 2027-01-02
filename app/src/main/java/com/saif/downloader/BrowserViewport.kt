package com.saif.downloader

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import org.mozilla.geckoview.GeckoView

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun BoxScope.BrowserViewport(
    browser: GeckoBrowser,
    settings: AppSettings,
    tab: GeckoTab,
    editing: Boolean,
    onAttach: (GeckoView) -> Unit,
    onDetach: (GeckoView) -> Unit,
    open: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    val domain = Uri.parse(tab.url).host.orEmpty().lowercase()
    val fill =
        settings.flag("autofill", true) &&
            (!tab.privateMode || settings.flag("privateFill", false)) &&
            domain.isNotBlank() &&
            settings.values("excludedFill").none {
                domain == it || domain.endsWith("." + it)
            }
    val typing by rememberUpdatedState(WindowInsets.isImeVisible)
    val touch =
        Modifier.pointerInput(tab) {
            awaitEachGesture {
                val start = awaitFirstDown(false)
                val atTop = !typing && tab.scrolled <= 0
                var last = start.position
                var single = true
                do {
                    val event =
                        awaitPointerEvent(
                            androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                        )
                    if (event.changes.size > 1) single = false
                    val point = event.changes.firstOrNull { it.id == start.id } ?: break
                    last = point.position
                } while (point.pressed)
                val delta = last - start.position
                if (
                    single &&
                        atTop &&
                        tab.scrolled <= 0 &&
                        delta.y > 105.dp.toPx() &&
                        kotlin.math.abs(delta.x) < 55.dp.toPx() &&
                        settings.flag("pull", false)
                )
                    browser.reload()
                if (delta.y > 20.dp.toPx()) tab.hideToolbar = false
            }
        }
    AndroidView(
        factory = { PageInput(it).also { view -> onAttach(view) } },
        modifier = Modifier.fillMaxSize().then(touch),
        update = { v ->
            v.leaveToolbar = { if (editing) focus.clearFocus(force = true) }
            v.compatibleSearch = settings.flag("searchIme", true)
            v.privateTab = tab.privateMode
            v.formPreferences = FormPreferences(
                passwords = settings.flag("fillLogins", true),
                addresses = settings.flag("fillAddresses", true),
                cards = settings.flag("fillCards", true)
            )
            if (v.session !== tab.session) {
                v.beforeSwitch()
                v.releaseSession()
                v.setAutofillEnabled(fill)
                v.setSession(tab.session)
            }
            if (v.getAutofillEnabled() != fill) v.setAutofillEnabled(fill)
            v.importantForAutofill =
                if (fill) android.view.View.IMPORTANT_FOR_AUTOFILL_YES
                else android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        },
        onRelease = {
            it.leaveToolbar = {}
            it.beforeSwitch()
            it.releaseSession()
            onDetach(it)
        },
    )
    PageProgress(tab, Modifier.align(Alignment.TopCenter))
    val showMedia =
        settings.flag("floating", true) &&
            tab.videoPresent &&
            tab.url.startsWith("http")
    val available = if (showMedia) tab.sources.values.count {
        it.kind == "Video" || it.kind == "HLS" || it.kind == "DASH"
    } else 0
    MediaHandle(available > 0, if (tab.feedMode) tab.slots.size else available) {
        open("Find media")
    }
}

@Composable
private fun PageProgress(tab: GeckoTab, modifier: Modifier) {
    val progress = tab.loadProgress
    if (progress < 100) {
        val value =
            androidx.compose.animation.core.animateFloatAsState(
                progress / 100f,
                animationSpec = if (LocalMotion.current.enabled) tween(160) else snap(),
                label = "Page load",
            )
        Canvas(modifier.fillMaxWidth().height(3.dp)) {
            drawRect(Color(0xff368aff), size = size.copy(width = size.width * value.value))
        }
    }
}

@Composable
private fun MediaHandle(visible: Boolean, count: Int, onClick: () -> Unit) {
    var x by androidx.compose.runtime.saveable.rememberSaveable { mutableFloatStateOf(.94f) }
    var y by androidx.compose.runtime.saveable.rememberSaveable { mutableFloatStateOf(.94f) }
    if (!visible) return
    val motion = LocalMotion.current.enabled
    val scale = remember { Animatable(if (motion) .78f else 1f) }
    LaunchedEffect(motion) {
        if (motion && scale.value < 1f) {
            scale.animateTo(1f, tween(170))
            scale.animateTo(1.055f, tween(200))
            scale.animateTo(1f, tween(240))
        } else scale.snapTo(1f)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val radius = with(LocalDensity.current) { 60.dp.toPx() }
        val w = (constraints.maxWidth - radius).coerceAtLeast(1f)
        val h = (constraints.maxHeight - radius).coerceAtLeast(1f)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.offset { IntOffset((x * w).roundToInt(), (y * h).roundToInt()) }
                    .size(58.dp)
                    .graphicsLayer {
                        scaleX = if (motion) scale.value else 1f
                        scaleY = scaleX
                        alpha = ((scaleX - .78f) / .22f).coerceIn(0f, 1f)
                    }
                    .pointerInput(w, h) {
                        detectDragGestures { change, delta ->
                            change.consume()
                            x = (x + delta.x / w).coerceIn(0f, 1f)
                            y = (y + delta.y / h).coerceIn(0f, 1f)
                        }
                    }
                    .glassMotion()
                    .mediaGlass()
                    .clickable(onClick = onClick)
                    .semantics { contentDescription = "Find media" },
        ) {
            BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                Canvas(Modifier.size(27.dp)) {
                    val pen = 2.2.dp.toPx()
                    fun stroke(x: Float, y: Float, u: Float, v: Float) =
                        drawLine(
                            Color.White,
                            androidx.compose.ui.geometry.Offset(size.width * x, size.height * y),
                            androidx.compose.ui.geometry.Offset(size.width * u, size.height * v),
                            pen,
                            StrokeCap.Round,
                        )
                    stroke(.5f, .10f, .5f, .67f)
                    stroke(.27f, .45f, .5f, .68f)
                    stroke(.73f, .45f, .5f, .68f)
                    stroke(.2f, .88f, .8f, .88f)
                }
            }
        }
    }
}

// Keep the white glyph legible even at 100% glass transparency.
@Composable
internal fun Modifier.mediaGlass(): Modifier =
    lens(29, Color(0xff101827), .36f, 6, crystal = true).background(Color(0x8A08101E))
