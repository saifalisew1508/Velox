package com.saif.downloader

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex

@Composable
internal fun Modifier.addressActions(): Modifier =
    if (LocalMotion.current.enabled) animateContentSize(animationSpec = tween(175)) else this

// Resize the Gecko viewport once per toggle. The moving controls draw above it in a layer.
// A zero-height slot anchors the overlay to the correct edge even in bottom toolbar mode.
@Composable
internal fun ToolbarDock(visible: Boolean, bottom: Boolean, content: @Composable () -> Unit) {
    val enabled = LocalMotion.current.enabled
    val shown = remember { Animatable(if (visible) 1f else 0f) }
    var settled by remember { mutableStateOf(visible) }
    var mounted by remember { mutableStateOf(visible) }
    LaunchedEffect(visible, enabled) {
        mounted = true
        settled = false
        val target = if (visible) 1f else 0f
        if (enabled && shown.value != target) shown.animateTo(target, tween(if (visible) 185 else 150))
        else shown.snapTo(target)
        settled = visible
        mounted = visible
    }
    if (!visible && (!mounted || !enabled)) return
    val reserve = visible && (!enabled || settled)
    Column(
        Modifier.zIndex(1f).layout { measurable, constraints ->
            val bar = measurable.measure(constraints)
            layout(bar.width, if (reserve) bar.height else 0) {
                bar.placeRelativeWithLayer(0, 0) {
                    val progress = if (enabled) shown.value else 1f
                    translationY = when {
                        reserve -> 0f
                        bottom -> -bar.height * progress
                        else -> -bar.height * (1f - progress)
                    }
                }
            }
        },
    ) { content() }
}
