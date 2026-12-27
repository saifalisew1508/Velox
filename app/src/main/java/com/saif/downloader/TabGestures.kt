package com.saif.downloader

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun Modifier.sideDismiss(dismiss: () -> Unit): Modifier {
    var offset by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    var settle by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val trigger by rememberUpdatedState(dismiss)
    val motion by rememberUpdatedState(LocalMotion.current.enabled)
    val tick = rememberTick()
    fun release(width: Int) {
        if (closing || offset == 0f) return
        closing = shouldDismiss(offset, width)
        if (closing) tick()
        settle = scope.launch {
            val target = if (!closing) 0f else if (offset < 0f) -width.toFloat() else width.toFloat()
            if (motion) {
                animate(
                    initialValue = offset, targetValue = target,
                    animationSpec = if (closing) tween(135) else spring(.85f, 580f),
                ) { position, _ -> offset = position }
            }
            if (closing) trigger() else offset = 0f
        }
    }
    return graphicsLayer {
        translationX = offset
        alpha = 1f - (abs(offset) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }.pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragStart = { if (!closing) settle?.cancel() },
            onDragCancel = { release(0) },
            onDragEnd = { release(size.width) },
        ) { change, dx ->
            if (!closing) {
                change.consume()
                offset = (offset + dx).coerceIn(-size.width.toFloat(), size.width.toFloat())
            }
        }
    }
}

internal class TabDrag(private val grid: LazyGridState, private val inset: Float) {
    var source by mutableStateOf<GeckoTab?>(null)
    var target by mutableStateOf<GeckoTab?>(null)
    var pointer by mutableStateOf(Offset.Zero)

    fun hit(point: Offset, tabs: List<GeckoTab>): GeckoTab? {
        val x = point.x - inset
        val y = point.y + grid.layoutInfo.viewportStartOffset
        val item = grid.layoutInfo.visibleItemsInfo.firstOrNull {
            x >= it.offset.x && x < it.offset.x + it.size.width &&
                y >= it.offset.y && y < it.offset.y + it.size.height
        } ?: return null
        return tabs.firstOrNull { it.previewKey == item.key }
    }
}

internal fun Modifier.reorderActions(
    item: GeckoTab, tabs: List<GeckoTab>, move: (GeckoTab, GeckoTab) -> Boolean,
): Modifier = semantics {
    val index = tabs.indexOf(item)
    customActions = buildList {
        tabs.getOrNull(index - 1)?.let { add(CustomAccessibilityAction("Move earlier") { move(item, it) }) }
        tabs.getOrNull(index + 1)?.let { add(CustomAccessibilityAction("Move later") { move(item, it) }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabGridLayout(
    list: Boolean,
    tabs: List<GeckoTab>,
    enabled: Boolean,
    move: (GeckoTab, GeckoTab) -> Boolean,
    content: LazyGridScope.(TabDrag) -> Unit,
) {
    val grid = rememberLazyGridState()
    val inset = with(LocalDensity.current) { 16.dp.toPx() }
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val drag = remember(grid, inset) { TabDrag(grid, inset) }
    val tick = rememberTick()
    // The grid owns a hold across item recycling. Ordinary swipes and scrolls win before timeout.
    val gestures = if (!enabled) Modifier else Modifier.pointerInput(drag, tabs, list) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val source = drag.hit(down.position, tabs) ?: return@awaitEachGesture
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            drag.source = source
            drag.pointer = held.position
            drag.target = source
            tick()
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != held.id || change.isConsumed) break
                    drag.pointer = change.position
                    drag.target = drag.hit(change.position, tabs)
                    change.consume()
                    if (!change.pressed) {
                        drag.target?.let { if (move(source, it)) tick() }
                        break
                    }
                }
            } finally {
                drag.source = null
                drag.target = null
            }
        }
    }
    LaunchedEffect(drag.source, tabs, edge) {
        if (drag.source == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (drag.source != null) {
            val frame = withFrameNanos { it }
            val height = grid.layoutInfo.viewportSize.height
            val y = drag.pointer.y
            val strength = when {
                y < edge -> (y - edge) / edge
                y > height - edge -> (y - height + edge) / edge
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (strength != 0f) {
                val seconds = (frame - last).coerceAtMost(40_000_000L) / 1_000_000_000f
                grid.scrollBy(strength * edge * 10 * seconds)
                drag.target = drag.hit(drag.pointer, tabs)
            }
            last = frame
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(148.dp),
            state = grid,
            modifier = gestures.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(16.dp),
        ) { content(drag) }
        // Keep a lightweight label under the finger, even after the source scrolls off screen.
        drag.source?.let { item ->
            Surface(
                Modifier.offset {
                    IntOffset((drag.pointer.x - 74.dp.toPx()).roundToInt(),
                        (drag.pointer.y - 48.dp.toPx()).roundToInt())
                }.width(148.dp).clearAndSetSemantics {},
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 5.dp,
            ) {
                Text(if (item.privateMode) "Private tab" else item.title.ifBlank { "Move tab" },
                    Modifier.padding(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
