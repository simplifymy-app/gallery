package app.simplifymy.gallery.feature.folders

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import app.simplifymy.gallery.core.model.Folder

@Stable
class FolderArrangement(private val grid: LazyGridState) {
    var folders by mutableStateOf<List<Folder>?>(null)
        private set
    var dragged by mutableStateOf<Long?>(null)
        private set
    private var grab by mutableStateOf(Offset.Zero)
    private var pointer by mutableStateOf(Offset.Zero)

    val active: Boolean get() = folders != null

    fun open(shown: List<Folder>) {
        folders = shown.filterNot(Folder::isRecent)
    }

    fun close() {
        folders = null
        dragged = null
    }

    fun pick(position: Offset): Boolean {
        val item = itemAt(position) ?: return false
        dragged = item.key as? Long ?: return false
        grab = position - bounds(item).topLeft
        pointer = position
        return true
    }

    fun drag(position: Offset) {
        pointer = position
        follow()
    }

    fun drop(): List<Folder>? {
        if (dragged == null) return null
        dragged = null
        return folders
    }

    fun translation(bucketId: Long): Offset {
        if (bucketId != dragged) return Offset.Zero
        val item = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == bucketId } ?: return Offset.Zero
        return pointer - grab - bounds(item).topLeft
    }

    fun edgeSpeed(): Float {
        val height = grid.layoutInfo.viewportSize.height.toFloat()
        val edge = height * EDGE_FRACTION
        return when {
            edge <= 0f -> 0f
            pointer.y < edge -> -MAX_SCROLL_PER_FRAME * (edge - pointer.y) / edge
            pointer.y > height - edge -> MAX_SCROLL_PER_FRAME * (pointer.y - height + edge) / edge
            else -> 0f
        }
    }

    fun follow() {
        val list = folders ?: return
        val id = dragged ?: return
        val target = itemAt(pointer)?.key as? Long ?: return
        if (target == id) return
        val from = list.indexOfFirst { it.bucketId == id }
        val to = list.indexOfFirst { it.bucketId == target }
        if (from < 0 || to < 0 || list[from].isPinned != list[to].isPinned) return
        val first = grid.firstVisibleItemIndex
        if (from == first || to == first) grid.requestScrollToItem(first, grid.firstVisibleItemScrollOffset)
        folders = list.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun itemAt(position: Offset): LazyGridItemInfo? =
        grid.layoutInfo.visibleItemsInfo.firstOrNull { bounds(it).contains(position) }

    private fun bounds(item: LazyGridItemInfo): Rect = Rect(
        Offset(item.offset.x.toFloat(), (item.offset.y + grid.layoutInfo.beforeContentPadding).toFloat()),
        Size(item.size.width.toFloat(), item.size.height.toFloat()),
    )
}

private const val EDGE_FRACTION = 0.12f
private const val MAX_SCROLL_PER_FRAME = 28f

@Composable
fun rememberFolderArrangement(grid: LazyGridState): FolderArrangement {
    val arrangement = remember(grid) { FolderArrangement(grid) }
    LaunchedEffect(arrangement.dragged) {
        if (arrangement.dragged == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val speed = arrangement.edgeSpeed()
            if (speed != 0f) {
                grid.scrollBy(speed)
                arrangement.follow()
            }
        }
    }
    return arrangement
}

@Composable
fun Modifier.arrangeable(arrangement: FolderArrangement, onDrop: (List<Folder>) -> Unit): Modifier {
    if (!arrangement.active) return this
    val haptics = LocalHapticFeedback.current
    val currentDrop by rememberUpdatedState(onDrop)
    return pointerInput(arrangement) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if (!arrangement.pick(held.position)) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            held.consume()
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == held.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    arrangement.drag(change.position)
                }
            } finally {
                arrangement.drop()?.let(currentDrop)
            }
        }
    }
}
