package com.saif.downloader

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Only transform the current Compose screen. Do not precompose web sessions behind it.
@Composable
internal fun Modifier.previewBack(enabled: Boolean = true, commit: () -> Unit): Modifier {
    val motion by rememberUpdatedState(LocalMotion.current.enabled)
    val currentCommit by rememberUpdatedState(commit)
    val scope = rememberCoroutineScope()
    var recovery by remember { mutableStateOf<Job?>(null) }
    var distance by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        recovery?.cancel()
        distance = 0f
        try {
            events.collect { event ->
                val sign = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                if (motion) distance = event.progress.coerceIn(0f, 1f) * sign
            }
        } catch (cancelled: CancellationException) {
            if (motion && distance != 0f) {
                recovery = scope.launch {
                    animate(distance, 0f, animationSpec = tween(135)) { value, _ -> distance = value }
                }
            } else distance = 0f
            throw cancelled
        }
        distance = 0f
        currentCommit()
    }
    return graphicsLayer {
        val fraction = if (motion) distance else 0f
        translationX = fraction * 32.dp.toPx()
        scaleX = 1f - kotlin.math.abs(fraction) * .04f
        scaleY = scaleX
    }
}

// Chromium UI Interpolators.STANDARD_INTERPOLATOR expressed as Compose easing.
private val browserEase = CubicBezierEasing(.2f, 0f, 0f, 1f)

@Composable
internal fun Modifier.sectionEntrance(section: String, anchor: Float = .5f): Modifier {
    val enabled = LocalMotion.current.enabled
    val entry = remember(section) { Animatable(if (enabled) 0f else 1f) }
    val pivot = remember(section) { if (section.isEmpty()) .5f else anchor.coerceIn(0f, 1f) }
    LaunchedEffect(entry, enabled) {
        if (enabled) entry.animateTo(1f, tween(285, easing = browserEase)) else entry.snapTo(1f)
    }
    return graphicsLayer {
        val remaining = if (enabled) 1f - entry.value else 0f
        transformOrigin = TransformOrigin(.5f, pivot)
        scaleX = 1f - .09f * remaining
        scaleY = 1f - (if (section.isEmpty()) .10f else .36f) * remaining
        translationY = 24.dp.toPx() * remaining
        alpha = 1f - .72f * remaining
    }
}

// Material owns the sheet's vertical travel and drag. Ease in the controls
// independently without a second sheet animation or changing measured height.
@Composable
internal fun Modifier.menuEntrance(): Modifier {
    if (!LocalMotion.current.enabled) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(300, easing = browserEase)) }
    return graphicsLayer {
        translationY = (1f - progress.value) * 32.dp.toPx()
        alpha = .45f + .55f * progress.value
    }
}

// Reveal the new mode through a solid tint, without retaining outgoing private content.
@Composable
internal fun Modifier.modeReveal(privateMode: Boolean, tint: Color): Modifier {
    val enabled = LocalMotion.current.enabled
    var previous by remember { mutableStateOf(privateMode) }
    val cover = remember(privateMode) { Animatable(if (enabled && previous != privateMode) 1f else 0f) }
    LaunchedEffect(cover, enabled) {
        previous = privateMode
        if (enabled && cover.value > 0f) cover.animateTo(0f, tween(195)) else cover.snapTo(0f)
    }
    return drawWithContent {
        drawContent()
        if (enabled && cover.value > 0f) drawRect(tint, alpha = cover.value)
    }
}
