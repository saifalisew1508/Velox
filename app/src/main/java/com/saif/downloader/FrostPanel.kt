package com.saif.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.dp

internal val LocalWallpaperFrame = compositionLocalOf<State<ImageBitmap?>?> { null }
internal val LocalPanelOrigin = compositionLocalOf<State<Offset>?> { null }

@Composable
internal fun frostEffect(): RenderEffect? {
    val radius = with(androidx.compose.ui.platform.LocalDensity.current) {
        LocalOptics.current.backgroundBlur.dp.toPx()
    }
    return remember(radius) {
        if (android.os.Build.VERSION.SDK_INT >= 31 && radius > 0f)
            BlurEffect(radius, radius, TileMode.Clamp) else null
    }
}

// The root extends behind system bars. Keep controls inside their safe insets.
@Composable
internal fun FullScreenFrost(enabled: Boolean) {
    val scene = LocalScene.current
    if (enabled && LocalGlass.current) DisposableEffect(scene) {
        scene.frostUsers++
        onDispose { scene.frostUsers-- }
    }
}

@Composable
internal fun FrostPanel(
    modifier: Modifier = Modifier,
    radius: Int = 0,
    overlay: Backdrop? = null,
    wallpaper: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val panel = modifier.clip(RoundedCornerShape(radius.dp))
    if (!LocalGlass.current) {
        Box(panel.background(surface), content = content)
        return
    }
    val scene = LocalScene.current
    val name = scene.name
    val picture = LocalWallpaperFrame.current
    val origin = remember(scene) { derivedStateOf { scene.origin } }
    val layer = rememberGraphicsLayer()
    val effect = frostEffect()
    var location by remember { mutableStateOf(Offset.Zero) }
    Box(panel.onGloballyPositioned { location = it.positionOnScreen() }) {
        // A dialog owns a separate render tree. Record once in root coordinates,
        // then move only the viewport as the sheet slides. The effect belongs to
        // the shared layer so every child lens receives already frosted pixels.
        Box(Modifier.matchParentSize().drawWithCache {
            val bounds = scene.bounds
            val frame = if (wallpaper) picture?.value else null
            val phase = scene.phase
            val root = scene.origin
            val ready = bounds.width > 0 && bounds.height > 0
            if (ready) {
                layer.renderEffect = effect
                layer.record(density = this, layoutDirection = layoutDirection, size = bounds) {
                    drawRect(surface)
                    if (wallpaper) {
                        if (frame != null && (name == CRYSTAL_DAY || name == CRYSTAL_NIGHT)) drawCrystal(frame, phase)
                        else if (frame != null) wallFrame(frame, scene.dark)
                        else if (name in scenes && name != "Plain") paintScene(name, phase, scene.dark)
                    }
                    if (overlay != null) {
                        val shift = overlay.origin - root
                        translate(shift.x, shift.y) { drawImage(overlay.bitmap, dstSize = overlay.bounds) }
                    }
                    if (scene.dark) drawRect(Color(0x24020a18))
                    if (overlay != null) drawRect(surface.copy(alpha = if (scene.dark) .30f else .14f))
                }
            }
            onDrawBehind {
                if (ready) {
                    val shift = root - location
                    translate(shift.x, shift.y) { drawLayer(layer) }
                } else drawRect(surface)
            }
        })
        CompositionLocalProvider(LocalPlane provides layer, LocalPanelOrigin provides origin) {
            content()
        }
    }
}

// Reuse the root plane in the same window. Cover the page or shortcuts below
// suggestions without fitting a second copy of the wallpaper to this slot.
@Composable
internal fun SearchFrost(modifier: Modifier, privateTab: Boolean, content: @Composable BoxScope.() -> Unit) {
    val scene = LocalScene.current
    val plane = LocalPlane.current
    val surface = MaterialTheme.colorScheme.surface
    val show = LocalGlass.current && !privateTab && scene.frostUsers > 0 && plane != null
    var location by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.clipToBounds().onGloballyPositioned { location = it.positionOnScreen() }
        .drawBehind {
            drawRect(surface)
            if (show && plane != null) {
                val shift = scene.origin - location
                translate(shift.x, shift.y) { drawLayer(plane) }
            }
        }) {
        CompositionLocalProvider(LocalPlane provides if (show) plane else null) { content() }
    }
}
