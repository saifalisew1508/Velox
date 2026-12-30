package com.saif.downloader

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import org.mozilla.geckoview.GeckoView

// One ephemeral, menu-scoped sample. Never copy a window, private session or
// unrelated view. There is no disk cache or dependency on the tab thumbnail.
@Composable
internal fun menuBackdrop(
    tab: GeckoTab,
    home: Boolean,
    view: GeckoView?,
    visible: Boolean,
    modifier: Modifier,
): Pair<Modifier, Backdrop?> {
    if (!visible || tab.privateMode || !LocalGlass.current) return modifier to null
    val generation = tab.generation
    var image by remember(tab, tab.url, generation, view, home) { mutableStateOf<Backdrop?>(null) }
    if (home) {
        val layer = rememberGraphicsLayer()
        val drawn = remember(layer) { CompletableDeferred<Unit>() }
        var origin by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(layer) {
            drawn.await()
            withFrameNanos { }
            val snapshot = runCatching { layer.toImageBitmap() }.getOrNull()
            if (snapshot != null) image = Backdrop(snapshot, origin, IntSize(snapshot.width, snapshot.height))
        }
        val record = modifier.onGloballyPositioned { origin = it.positionOnScreen() }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                drawn.complete(Unit)
            }
        return record to image
    }
    DisposableEffect(tab, generation, view, tab.url) {
        var live = true
        val page = view?.pageSurface()
        if (view != null && page != null && view.session === tab.session &&
            page.isShown && page.width > 0 && page.height > 0) {
            val pos = IntArray(2)
            page.getLocationOnScreen(pos)
            val bounds = IntSize(page.width, page.height)
            val scale = minOf(1f, 768f / maxOf(page.width, page.height))
            val sample = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            runCatching {
                PixelCopy.request(page, sample, { status ->
                    if (live && status == PixelCopy.SUCCESS && view.session === tab.session &&
                        generation == tab.generation && page.isAttachedToWindow) {
                        image = Backdrop(sample.asImageBitmap(), Offset(pos[0].toFloat(), pos[1].toFloat()), bounds)
                    }
                }, Handler(Looper.getMainLooper()))
            }
        }
        onDispose { live = false }
    }
    return modifier to image
}
