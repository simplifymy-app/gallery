package app.simplifymy.gallery.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.ui.theme.GalleryTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class GridRows(fullSpan: List<Boolean>, columns: Int) {
    private val rowStarts = IntArray(fullSpan.size)
    val count: Int

    init {
        var row = -1
        var used = columns
        fullSpan.forEachIndexed { index, full ->
            if (full || used >= columns) {
                row++
                used = 0
            }
            rowStarts[index] = row
            used = if (full) columns else used + 1
        }
        count = row + 1
    }

    fun rowOf(index: Int): Int = rowStarts.getOrElse(index) { count }

    fun firstIndexIn(row: Int): Int {
        var low = 0
        var high = rowStarts.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (rowStarts[mid] < row) low = mid + 1 else high = mid
        }
        return low.coerceAtMost((rowStarts.size - 1).coerceAtLeast(0))
    }
}

fun List<Int>.sectionContaining(index: Int): Int? =
    binarySearch(index).let { if (it >= 0) it else -it - 2 }.takeIf { it >= 0 }?.let(::get)

@Composable
fun BoxScope.FastScroller(
    grid: LazyGridState,
    rows: GridRows,
    sections: List<Int>,
    label: String,
    modifier: Modifier = Modifier,
    sectionLabel: @Composable (Int) -> String,
) {
    val colors = GalleryTheme.colors
    val haptics = LocalHapticFeedback.current
    val thumbPx = with(LocalDensity.current) { THUMB_HEIGHT.toPx() }
    var trackPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(false) }

    val visibleRows by remember(rows) {
        derivedStateOf {
            val visible = grid.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) 0 else rows.rowOf(visible.last().index) - rows.rowOf(visible.first().index) + 1
        }
    }
    val worthShowing by remember(rows) {
        derivedStateOf { visibleRows > 0 && rows.count >= visibleRows * MIN_PAGES }
    }
    val progress by remember(rows) {
        derivedStateOf {
            val first = grid.layoutInfo.visibleItemsInfo.firstOrNull()
            val span = (rows.count - visibleRows).coerceAtLeast(1)
            val partial = first?.let { grid.firstVisibleItemScrollOffset.toFloat() / it.size.height.coerceAtLeast(1) } ?: 0f
            if (!grid.canScrollForward) 1f
            else ((rows.rowOf(grid.firstVisibleItemIndex) + partial) / span).coerceIn(0f, 1f)
        }
    }
    val section by remember(sections) { derivedStateOf { sections.sectionContaining(grid.firstVisibleItemIndex) } }

    val currentRows by rememberUpdatedState(rows)
    val currentVisibleRows by rememberUpdatedState(visibleRows)
    val dragState = rememberDraggableState { delta ->
        val travel = (trackPx - thumbPx).coerceAtLeast(1f)
        dragFraction = (dragFraction + delta / travel).coerceIn(0f, 1f)
        val lastRow = (currentRows.count - currentVisibleRows).coerceAtLeast(0)
        grid.requestScrollToItem(currentRows.firstIndexIn((lastRow * dragFraction).roundToInt()))
    }

    LaunchedEffect(grid.isScrollInProgress, dragging, worthShowing) {
        when {
            !worthShowing -> shown = false
            grid.isScrollInProgress || dragging -> shown = true
            else -> {
                delay(HIDE_DELAY_MS)
                shown = false
            }
        }
    }

    LaunchedEffect(section) {
        if (dragging) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .fillMaxHeight()
            .onSizeChanged { trackPx = it.height },
    ) {
        AnimatedVisibility(visible = shown, enter = fadeIn(), exit = fadeOut()) {
            val fraction = if (dragging) dragFraction else progress
            Row(
                modifier = Modifier.offset { IntOffset(0, ((trackPx - thumbPx) * fraction).roundToInt()) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val current = section
                if (dragging && current != null) {
                    Text(
                        sectionLabel(current),
                        style = GalleryTheme.type.label,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .background(colors.surface, RoundedCornerShape(BUBBLE_RADIUS))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(width = THUMB_WIDTH, height = THUMB_HEIGHT)
                        .background(if (dragging) colors.accent else colors.surface, CircleShape)
                        .semantics { contentDescription = label }
                        .draggable(
                            state = dragState,
                            orientation = Orientation.Vertical,
                            startDragImmediately = true,
                            onDragStarted = {
                                dragFraction = progress
                                dragging = true
                            },
                            onDragStopped = { dragging = false },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        GalleryIcons.FastScroll,
                        contentDescription = null,
                        tint = if (dragging) colors.onAccent else colors.text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private val THUMB_WIDTH = 34.dp
private val THUMB_HEIGHT = 48.dp
private val BUBBLE_RADIUS = 18.dp
private const val MIN_PAGES = 3
private const val HIDE_DELAY_MS = 1500L
