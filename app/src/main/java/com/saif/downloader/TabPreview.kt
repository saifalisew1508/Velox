package com.saif.downloader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoView

internal fun View.pageSurface(): SurfaceView? {
    if (this is SurfaceView && holder.surface.isValid) return this
    if (this is ViewGroup) for (i in 0 until childCount) {
        getChildAt(i).pageSurface()?.let { return it }
    }
    return null
}

private fun thumbnail(frame: Bitmap): Bitmap? {
    val source = if (frame.config == Bitmap.Config.HARDWARE)
        frame.copy(Bitmap.Config.ARGB_8888, false) ?: return null else frame
    val h = minOf(source.width, source.height)
    val height = (320L * h / source.width).toInt().coerceAtLeast(1)
    if (source.width == 320 && source.height == height) return nonBlank(source)
    val result = Bitmap.createBitmap(320, height, Bitmap.Config.ARGB_8888)
    Canvas(result).drawBitmap(source, Rect(0, 0, source.width, h),
        Rect(0, 0, result.width, height), Paint(Paint.FILTER_BITMAP_FLAG))
    return nonBlank(result)
}

private fun nonBlank(result: Bitmap): Bitmap? {
    val height = result.height
    val first = result.getPixel(0, 0)
    for (y in 0 until height step 6) for (x in 0 until 320 step 6) {
        if (result.getPixel(x, y) != first) return result
    }
    return null
}

// Only request pixels from this tab's Gecko surface, never the activity window.
internal fun takeTabPreview(view: GeckoView, tab: GeckoTab, browser: GeckoBrowser) {
    if (tab.privateMode || tab.url.isBlank() || view.session !== tab.session ||
        !view.isAttachedToWindow || view.width < 2 || view.height < 2 ||
        !browser.previewsEnabled) return
    val url = tab.url
    val generation = tab.generation
    val serial = ++tab.snapshotSerial
    fun current() = serial == tab.snapshotSerial && generation == tab.generation &&
        tab.url == url && tab in browser.tabs

    fun receive(frame: Bitmap?, fallback: () -> Unit) {
        if (!current()) return
        if (frame == null || frame.width < 2 || frame.height < 2) return fallback()
        browser.fileScope.launch(Dispatchers.Default) {
            val image = runCatching { thumbnail(frame) }.getOrNull()
            withContext(Dispatchers.Main) {
                if (current()) {
                    if (image == null) fallback() else tab.previewImage = image
                }
            }
        }
    }
    fun captureGecko() {
        if (!current() || view.session !== tab.session || !view.isAttachedToWindow) return
        runCatching { view.capturePixels().accept({ receive(it) {} }, { }) }
    }
    val surface = view.pageSurface() ?: return captureGecko()
    val bounds = surface.holder.surfaceFrame
    val height = minOf(bounds.width(), bounds.height())
    if (height < 2) return captureGecko()
    val dest = Bitmap.createBitmap(320, (320L * height / bounds.width()).toInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888)
    runCatching {
        PixelCopy.request(surface, Rect(0, 0, bounds.width(), height), dest, { status ->
            receive(dest.takeIf { status == PixelCopy.SUCCESS }, ::captureGecko)
        }, Handler(Looper.getMainLooper()))
    }.onFailure { captureGecko() }
}

internal fun GeckoBrowser.clearPreviews() {
    cachedTabs().forEach {
        it.snapshotSerial++
        it.previewImage = null
    }
}
