package com.saif.downloader

import android.app.DownloadManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun TransferProgress(entry: Transfer) {
    val motion = LocalMotion.current.enabled
    val running = entry.status == DownloadManager.STATUS_RUNNING
    val bar = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
    val target = entry.progress
    if (target == null) {
        if (motion && running) LinearProgressIndicator(modifier = bar)
        else Spacer(bar.background(MaterialTheme.colorScheme.surfaceVariant).semantics {
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        })
        return
    }
    val fraction = remember(entry.id) { Animatable(target) }
    LaunchedEffect(target, running, motion) {
        if (motion && running && target > fraction.value) fraction.animateTo(target, tween(230))
        else fraction.snapTo(target)
    }
    LinearProgressIndicator(progress = { fraction.value }, modifier = bar)
}

// Existing history opens with a finished mark. Only a visible status change draws the stroke.
@Composable
internal fun CompletionMark(entry: Transfer, modifier: Modifier) {
    val motion = LocalMotion.current.enabled
    val stroke = remember(entry.id) { Animatable(if (entry.complete) 1f else 0f) }
    LaunchedEffect(entry.complete, motion) {
        when {
            !entry.complete -> stroke.snapTo(0f)
            !motion -> stroke.snapTo(1f)
            stroke.value < 1f -> stroke.animateTo(1f, tween(255))
        }
    }
    if (!entry.complete) return
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.semantics { contentDescription = "Completed" }) {
        val p = if (motion) stroke.value else 1f
        drawCircle(colors.primary)
        val a = Offset(size.width * .24f, size.height * .51f)
        val b = Offset(size.width * .43f, size.height * .69f)
        val c = Offset(size.width * .76f, size.height * .33f)
        fun segment(start: Offset, end: Offset, part: Float) {
            if (part > 0f) drawLine(colors.onPrimary, start, start + (end - start) * part.coerceAtMost(1f),
                2.dp.toPx(), StrokeCap.Round)
        }
        segment(a, b, p / .35f)
        segment(b, c, (p - .35f) / .65f)
    }
}
