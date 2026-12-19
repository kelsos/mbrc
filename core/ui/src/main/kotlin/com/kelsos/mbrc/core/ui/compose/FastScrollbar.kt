package com.kelsos.mbrc.core.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/** Test tag on the draggable thumb of a [FastScrollbar]. */
const val FAST_SCROLLBAR_THUMB_TAG = "fast_scrollbar_thumb"

/**
 * Whether the user is dragging a [FastScrollbar] thumb.
 *
 * Paged rows read this to pick `LazyPagingItems.peek` over `get` for the length of a drag: `get`
 * hints Paging to load around the row, so every row the drag sweeps past would query the database.
 * `peek` reads what is already loaded and leaves the rest as placeholders until the thumb is
 * released, when the rows on screen switch back to `get` and Paging loads once where they landed.
 */
@Stable
class FastScrollbarState {
  var isDragging: Boolean by mutableStateOf(false)
    internal set
}

@Composable
fun rememberFastScrollbarState(): FastScrollbarState = remember { FastScrollbarState() }

/**
 * A draggable thumb along the end edge of a [LazyListState] list, for [itemCount] rows.
 *
 * Shown only on lists longer than [MIN_SCREENS_FOR_THUMB] screens, and only while the list moves
 * plus [HIDE_DELAY_MS] after.
 */
@Composable
fun FastScrollbar(
  listState: LazyListState,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier
) {
  val target = remember(listState) { ListScrollTarget(listState) }
  FastScrollbar(target, itemCount, state, modifier)
}

/**
 * A draggable thumb along the end edge of a [LazyGridState] grid, for [itemCount] cells. The thumb
 * maps to grid rows, so a drag lands on the first cell of a row.
 */
@Composable
fun FastScrollbar(
  gridState: LazyGridState,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier
) {
  val target = remember(gridState) { GridScrollTarget(gridState) }
  FastScrollbar(target, itemCount, state, modifier)
}

/**
 * The thumb itself, over any [ScrollTarget].
 *
 * Only the thumb takes touches, never the strip it travels along, so taps on a row's trailing
 * overflow button reach the row. The thumb also opts out of the system back gesture, which would
 * otherwise claim a drag that starts at the screen's end edge.
 *
 * While dragging, the thumb follows the finger rather than the list, and the list is moved to the
 * matching row at most once per frame and only when that row changes. The row under the thumb
 * when it is grabbed is not scrolled to, so touching the thumb never snaps a half-scrolled row
 * flush. A drag that ends any way at
 * all, including the thumb leaving composition mid-gesture, clears [FastScrollbarState.isDragging]:
 * left set, the rows would never load again. Scroll position is read during layout only, so a
 * scrolling list does not recompose the thumb every frame.
 */
@Composable
private fun FastScrollbar(
  target: ScrollTarget,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier
) {
  val currentItemCount by rememberUpdatedState(itemCount)
  var dragProgress by remember { mutableFloatStateOf(0f) }
  var grabbedRow by remember { mutableStateOf<Int?>(null) }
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

  LaunchedEffect(target, state) {
    snapshotFlow {
      if (state.isDragging) target.rowAt(dragProgress, currentItemCount) else null
    }
      .distinctUntilChanged()
      .collect { row ->
        if (row != null && row != grabbedRow) {
          grabbedRow = null
          target.scrollToRow(row)
        }
      }
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxHeight()
      .width(THUMB_TOUCH_WIDTH)
  ) {
    val density = LocalDensity.current
    val travelPx by rememberUpdatedState(
      with(density) { (maxHeight - THUMB_HEIGHT).toPx() }.coerceAtLeast(0f)
    )
    val thumbWidth by animateDpAsState(
      targetValue = if (state.isDragging) THUMB_WIDTH_DRAGGING else THUMB_WIDTH,
      label = "fastScrollThumbWidth"
    )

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
            try {
              detectVerticalDragGestures(
                onDragStart = {
                  dragProgress = target.progress(currentItemCount)
                  grabbedRow = target.rowAt(dragProgress, currentItemCount)
                  state.isDragging = true
                },
                onDragEnd = { state.isDragging = false },
                onDragCancel = { state.isDragging = false },
                onVerticalDrag = { change, dragAmount ->
                  change.consume()
                  if (travelPx > 0f) {
                    dragProgress = (dragProgress + dragAmount / travelPx).coerceIn(0f, 1f)
                  }
                }
              )
            } finally {
              state.isDragging = false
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

/**
 * What a [FastScrollbar] needs from a lazy layout, in rows: a list row is one item, a grid row is
 * one line of cells.
 */
private interface ScrollTarget {
  val isScrollInProgress: Boolean

  fun totalRows(itemCount: Int): Int

  fun visibleRows(itemCount: Int): Int

  /** The first visible row plus how far it has scrolled out of view, as a fraction of its size. */
  fun firstVisibleRow(): Float

  suspend fun scrollToRow(row: Int)

  /** Where the list sits between its first and last scroll positions, from 0 to 1. */
  fun progress(itemCount: Int): Float {
    val scrollableRows = totalRows(itemCount) - visibleRows(itemCount)
    return if (scrollableRows <= 0) 0f else (firstVisibleRow() / scrollableRows).coerceIn(0f, 1f)
  }

  /** The first row to show for a thumb at [progress], the inverse of [progress]. */
  fun rowAt(progress: Float, itemCount: Int): Int {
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

  override suspend fun scrollToRow(row: Int) = state.scrollToItem(row)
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

  override suspend fun scrollToRow(row: Int) = state.scrollToItem(row * columns)
}

/** Screens of rows a list must hold before it gets a thumb; shorter lists scroll fine by hand. */
private const val MIN_SCREENS_FOR_THUMB = 3

private const val HIDE_DELAY_MS = 1_500L

private val THUMB_HEIGHT = 48.dp
private val THUMB_TOUCH_WIDTH = 48.dp
private val THUMB_WIDTH = 4.dp
private val THUMB_WIDTH_DRAGGING = 8.dp
