package com.saif.downloader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

// A single draw node per placeholder group. Stop pulsing even if a request stalls.
@Composable
internal fun LoadingRows(label: String, rows: Int) {
    val enabled = LocalMotion.current.enabled
    val opacity = remember { Animatable(.16f) }
    LaunchedEffect(enabled) {
        if (enabled) repeat(3) {
            opacity.animateTo(.09f, tween(500))
            opacity.animateTo(.16f, tween(500))
        }
    }
    val tint = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().height((rows * 60).dp).semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }) {
        val color = tint.copy(alpha = if (enabled) opacity.value else .16f)
        val start = 54.dp.toPx()
        val width = (size.width - start).coerceAtLeast(0f)
        repeat(rows) { index ->
            val y = (index * 60).dp.toPx()
            drawCircle(color, 19.dp.toPx(), Offset(23.dp.toPx(), y + 30.dp.toPx()))
            drawRoundRect(color, Offset(start, y + 15.dp.toPx()), Size(width * .74f, 11.dp.toPx()),
                CornerRadius(6.dp.toPx()))
            drawRoundRect(color, Offset(start, y + 35.dp.toPx()), Size(width * .48f, 8.dp.toPx()),
                CornerRadius(4.dp.toPx()))
        }
    }
}
