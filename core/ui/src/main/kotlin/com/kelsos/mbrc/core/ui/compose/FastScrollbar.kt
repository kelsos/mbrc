package com.kelsos.mbrc.core.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

const val FAST_SCROLLBAR_THUMB_TAG = "fast_scrollbar_thumb"

/** While dragging, paged items must use peek to avoid loading intermediate pages. */
@Stable
class FastScrollbarState(private val items: LazyPagingItems<*>) {
  var isDragging: Boolean by mutableStateOf(false)
    internal set

  internal var previewOnly by mutableStateOf(false)

  internal fun hasLoadedRows(start: Int, endExclusive: Int): Boolean {
    val snapshot = items.itemSnapshotList
    val first = snapshot.placeholdersBefore
    return endExclusive > first && start < first + snapshot.items.size
  }
}

@Composable
fun rememberFastScrollbarState(items: LazyPagingItems<*>): FastScrollbarState =
  remember(items) { FastScrollbarState(items) }

@Composable
fun FastScrollbar(
  listState: LazyListState,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier,
  sectionLabel: ((Int) -> String?)? = null
) {
  val target = remember(listState) { ListScrollTarget(listState) }
  FastScrollbar(target, itemCount, state, modifier, sectionLabel)
}

@Composable
fun FastScrollbar(
  gridState: LazyGridState,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier,
  sectionLabel: ((Int) -> String?)? = null
) {
  val target = remember(gridState) { GridScrollTarget(gridState) }
  FastScrollbar(target, itemCount, state, modifier, sectionLabel)
}

@Composable
private fun FastScrollbar(
  target: ScrollTarget,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier,
  sectionLabel: ((Int) -> String?)? = null
) {
  val currentItemCount by rememberUpdatedState(itemCount)
  var dragProgress by remember { mutableFloatStateOf(0f) }
  var visible by remember { mutableStateOf(false) }
  val isLong by remember(target) {
    derivedStateOf {
      val visibleRows = target.visibleRows(currentItemCount)
      visibleRows > 0 && target.totalRows(currentItemCount) > visibleRows * MIN_SCREENS_FOR_THUMB
    }
  }
  val active = target.isScrollInProgress || state.isDragging

  LaunchedEffect(active, isLong) {
    if (active && isLong) {
      visible = true
    } else {
      delay(HIDE_DELAY_MS)
      visible = false
    }
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxHeight()
      .width(THUMB_TOUCH_WIDTH)
      .then(ShareRowTouches)
  ) {
    val density = LocalDensity.current
    val travelPx by rememberUpdatedState(
      with(density) { (maxHeight - THUMB_HEIGHT).toPx() }.coerceAtLeast(0f)
    )
    val thumbWidth by animateDpAsState(
      targetValue = if (state.isDragging) THUMB_WIDTH_DRAGGING else THUMB_WIDTH,
      label = "fastScrollThumbWidth"
    )

    if (state.isDragging && sectionLabel != null) {
      SectionBubble(target, itemCount, sectionLabel, travelPx) { dragProgress }
    }

    AnimatedVisibility(
      visible = visible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.offset {
        val progress = if (state.isDragging) dragProgress else target.progress(currentItemCount)
        IntOffset(0, (progress * travelPx).roundToInt())
      }
    ) {
      Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier
          .size(width = THUMB_TOUCH_WIDTH, height = THUMB_HEIGHT)
          .testTag(FAST_SCROLLBAR_THUMB_TAG)
          .systemGestureExclusion()
          .pointerInput(target, state) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
              val start = awaitThumbDrag(down) ?: return@awaitEachGesture
              dragProgress = target.progress(currentItemCount)
              var requestedRow = target.rowAt(dragProgress, currentItemCount)
              state.isDragging = true
              try {
                dragThumb(down, start) { movement, released ->
                  if (travelPx <= 0f) return@dragThumb
                  dragProgress = (dragProgress + movement / travelPx).coerceIn(0f, 1f)
                  val progress = snapToEdge(dragProgress, travelPx)
                  val row = target.rowAt(progress, currentItemCount)
                  state.previewOnly = target.previewOnly(state, row, currentItemCount, released)
                  if (!state.previewOnly && row != requestedRow) {
                    requestedRow = row
                    target.requestRow(row)
                  }
                }
              } finally {
                state.previewOnly = false
                state.isDragging = false
              }
            }
          }
      ) {
        Box(
          modifier = Modifier
            .size(width = thumbWidth, height = THUMB_HEIGHT)
            .background(
              color = MaterialTheme.colorScheme.primary,
              shape = RoundedCornerShape(THUMB_WIDTH_DRAGGING)
            )
        )
      }
    }
  }
}

@Composable
private fun SectionBubble(
  target: ScrollTarget,
  itemCount: Int,
  sectionLabel: (Int) -> String?,
  travelPx: Float,
  progress: () -> Float
) {
  if (itemCount > 0) {
    val currentLabel by remember(target, itemCount, sectionLabel, travelPx, progress) {
      derivedStateOf {
        val row = target.rowAt(snapToEdge(progress(), travelPx), itemCount)
        sectionLabel(target.firstItemInRow(row).coerceIn(0, itemCount - 1))
      }
    }
    currentLabel?.let { label ->
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .offset {
            IntOffset(-BUBBLE_OFFSET.roundToPx(), (progress() * travelPx).roundToInt())
          }
          .size(THUMB_HEIGHT)
          .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(THUMB_HEIGHT))
      ) {
        Text(
          text = label,
          color = MaterialTheme.colorScheme.onPrimary,
          style = MaterialTheme.typography.titleLarge
        )
      }
    }
  }
}

private suspend fun AwaitPointerEventScope.dragThumb(
  down: PointerInputChange,
  start: PointerInputChange,
  onMove: (Float, Boolean) -> Unit
) {
  start.consume()
  onMove(start.position.y - down.position.y, false)
  while (true) {
    val change = nextThumbEvent(down) ?: return
    change.consume()
    // Both positions must be relative to the same frame of the moving thumb.
    onMove(change.position.y - change.previousPosition.y, !change.pressed)
    if (!change.pressed) return
  }
}

private suspend fun AwaitPointerEventScope.awaitThumbDrag(
  down: PointerInputChange
): PointerInputChange? {
  val slop = viewConfiguration.touchSlop
  var change = nextThumbEvent(down) ?: return null
  while (change.pressed && (change.position - down.position).getDistance() <= slop) {
    change = nextThumbEvent(down) ?: return null
  }
  val delta = change.position - down.position
  return change.takeIf { it.pressed && abs(delta.y) > abs(delta.x) }
}

private suspend fun AwaitPointerEventScope.nextThumbEvent(
  down: PointerInputChange
): PointerInputChange? = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
  ?.takeIf { it.id == down.id && !it.isConsumed }

// The thumb consumes vertical drags only. Let the row behind it receive taps.
private data object ShareRowTouches : ModifierNodeElement<SharedTouchNode>() {
  override fun create() = SharedTouchNode()

  override fun update(node: SharedTouchNode) = Unit

  override fun InspectorInfo.inspectableProperties() {
    name = "shareRowTouches"
  }
}

private class SharedTouchNode :
  Modifier.Node(),
  PointerInputModifierNode {
  override fun sharePointerInputWithSiblings() = true

  override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) =
    Unit

  override fun onCancelPointerInput() = Unit
}

// A single pixel can span several tracks in a large library.
internal fun snapToEdge(progress: Float, travelPx: Float): Float = when {
  travelPx <= 0f -> 0f
  progress * travelPx <= EDGE_TOLERANCE_PX -> 0f
  (1f - progress) * travelPx <= EDGE_TOLERANCE_PX -> 1f
  else -> progress
}

// Keep the list at loaded rows during a distant preview so release cannot load a stale anchor.
private fun ScrollTarget.previewOnly(
  state: FastScrollbarState,
  row: Int,
  count: Int,
  released: Boolean
): Boolean {
  if (released) return false
  val rows = visibleRows(count)
  val start = row.coerceAtMost((totalRows(count) - rows).coerceAtLeast(0))
  return !state.hasLoadedRows(firstItemInRow(start), firstItemInRow(start + rows))
}

private interface ScrollTarget {
  val isScrollInProgress: Boolean

  fun totalRows(itemCount: Int): Int

  fun visibleRows(itemCount: Int): Int

  fun firstVisibleRow(): Float

  fun firstItemInRow(row: Int): Int = row

  fun requestRow(row: Int)

  fun progress(itemCount: Int): Float {
    val scrollableRows = totalRows(itemCount) - visibleRows(itemCount)
    return if (scrollableRows <= 0) 0f else (firstVisibleRow() / scrollableRows).coerceIn(0f, 1f)
  }

  fun rowAt(progress: Float, itemCount: Int): Int {
    // A partially visible final row still counts as visible. Let layout clamp the end position.
    if (progress >= 1f) return (totalRows(itemCount) - 1).coerceAtLeast(0)
    val scrollableRows = (totalRows(itemCount) - visibleRows(itemCount)).coerceAtLeast(0)
    return (progress * scrollableRows).roundToInt()
  }
}

private class ListScrollTarget(private val state: LazyListState) : ScrollTarget {
  override val isScrollInProgress: Boolean get() = state.isScrollInProgress

  override fun totalRows(itemCount: Int): Int = itemCount

  override fun visibleRows(itemCount: Int): Int = state.layoutInfo.visibleItemsInfo.size

  override fun firstVisibleRow(): Float {
    val first = state.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
    val scrolledOut = if (first.size > 0) -first.offset.toFloat() / first.size else 0f
    return first.index + scrolledOut.coerceIn(0f, 1f)
  }

  override fun requestRow(row: Int) = state.requestScrollToItem(row)
}

private class GridScrollTarget(private val state: LazyGridState) : ScrollTarget {
  override val isScrollInProgress: Boolean get() = state.isScrollInProgress

  private val columns: Int get() = state.layoutInfo.maxSpan.coerceAtLeast(1)

  override fun totalRows(itemCount: Int): Int = (itemCount + columns - 1) / columns

  override fun visibleRows(itemCount: Int): Int {
    val visible = state.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return 0
    return visible.last().row - visible.first().row + 1
  }

  override fun firstVisibleRow(): Float {
    val first = state.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
    val height = first.size.height
    val scrolledOut = if (height > 0) -first.offset.y.toFloat() / height else 0f
    return first.row + scrolledOut.coerceIn(0f, 1f)
  }

  override fun firstItemInRow(row: Int): Int = row * columns

  override fun requestRow(row: Int) = state.requestScrollToItem(firstItemInRow(row))
}

private const val EDGE_TOLERANCE_PX = 2f
private const val MIN_SCREENS_FOR_THUMB = 3

private const val HIDE_DELAY_MS = 1_500L

private val THUMB_HEIGHT = 48.dp
private val THUMB_TOUCH_WIDTH = 48.dp
private val THUMB_WIDTH = 4.dp
private val THUMB_WIDTH_DRAGGING = 8.dp
private val BUBBLE_OFFSET = THUMB_WIDTH_DRAGGING + 24.dp
