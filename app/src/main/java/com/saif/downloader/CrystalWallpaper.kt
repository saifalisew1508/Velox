package com.saif.downloader

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

// Rasterize the supplied SVG turbulence once at asset creation, then move only the viewport.
@Composable
internal fun crystalFrame(name: String, preview: Boolean): State<ImageBitmap?> = key(name, preview) {
    val resources = LocalContext.current.resources
    produceState<ImageBitmap?>(null, resources) {
        value = withContext(Dispatchers.IO) {
            val id = if (name == CRYSTAL_NIGHT) R.drawable.veil_night else R.drawable.veil_day
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inSampleSize = if (preview) 4 else 1
            }
            BitmapFactory.decodeResource(resources, id, options)?.asImageBitmap()
        }
    }
}

internal fun DrawScope.drawCrystal(frame: ImageBitmap, phase: Float) {
    val progress = .5f - .5f * cos(phase)
    val scale = max(size.width / 390f, size.height / 844f)
    val zoom = scale * (1f + .07f * progress)
    val w = 470 * zoom
    val h = 924 * zoom
    val x = (size.width - w) / 2 + 24 * scale * progress
    val y = (size.height - h) / 2 - 22 * scale * progress
    drawImage(frame, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
        dstSize = IntSize(w.roundToInt(), h.roundToInt()))
}

@Composable
internal fun CrystalPreviews(state: SceneState) {
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(CRYSTAL_DAY, CRYSTAL_NIGHT).forEach { name ->
            val night = name == CRYSTAL_NIGHT
            val selected = name == (if (night) state.night else state.day)
            val image = crystalFrame(name, true)
            Box(Modifier.weight(1f).aspectRatio(.72f).clip(shape)
                .drawBehind { image.value?.let { drawCrystal(it, 0f) } }
                .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                .selectable(selected) { state.select(name, night) },
                contentAlignment = Alignment.BottomCenter) {
                Text(name, Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .62f)).padding(12.dp),
                    color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
