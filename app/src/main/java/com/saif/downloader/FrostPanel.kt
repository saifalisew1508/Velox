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
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.dp

internal val LocalWallpaperFrame = compositionLocalOf<State<ImageBitmap?>?> { null }
internal val LocalPanelOrigin = compositionLocalOf<State<Offset>?> { null }

// Popups and sheets have their own window. Record the raw colors here so lenses
// never reference a graphics layer owned by another window or blur their labels.
@Composable
internal fun FrostPanel(
    modifier: Modifier = Modifier,
    radius: Int = 0,
    content: @Composable BoxScope.() -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val panel = modifier.clip(RoundedCornerShape(radius.dp))
    if (!LocalGlass.current) {
        Box(panel.background(surface), content = content)
        return
    }
    val dark = surface.luminance() < .38f
    val scene = LocalScene.current
    val hasWallpaper = LocalPlane.current != null
    val picture = LocalWallpaperFrame.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    val layer = rememberGraphicsLayer()
    val blur = LocalOptics.current.backgroundBlur
    val fallback = remember(dark) {
        Brush.linearGradient(if (dark) listOf(Color(0xff294769), Color(0xff383355), Color(0xff623749))
            else listOf(Color(0xffbbddff), Color(0xffdedaff), Color(0xffffd7df)))
    }
    Box(panel.onGloballyPositioned { origin.value = it.positionOnScreen() }) {
        Box(Modifier.matchParentSize().blur(blur.dp).drawWithContent {
            val frame = if (hasWallpaper) picture?.value else null
            layer.record {
                when {
                    frame != null -> wallFrame(frame, dark)
                    hasWallpaper && scene.name in scenes -> paintScene(scene.name, 0f, dark)
                    else -> drawRect(fallback)
                }
                drawRect(surface.copy(alpha = .32f))
            }
            drawLayer(layer)
            drawContent()
        })
        Box(Modifier.matchParentSize().background(surface.copy(alpha = .47f)))
        CompositionLocalProvider(LocalPlane provides layer, LocalPanelOrigin provides origin) {
            content()
        }
    }
}
