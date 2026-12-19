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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

const val FAST_SCROLLBAR_THUMB_TAG = "fast_scrollbar_thumb"

/** While dragging, paged items must use peek to avoid loading intermediate pages. */
@Stable
class FastScrollbarState {
  var isDragging: Boolean by mutableStateOf(false)
    internal set
}

@Composable
fun rememberFastScrollbarState(): FastScrollbarState = remember { FastScrollbarState() }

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

@Composable
private fun FastScrollbar(
  target: ScrollTarget,
  itemCount: Int,
  state: FastScrollbarState,
  modifier: Modifier = Modifier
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
            var requestedRow: Int? = null
            try {
              detectVerticalDragGestures(
                onDragStart = {
                  dragProgress = target.progress(currentItemCount)
                  requestedRow = target.rowAt(dragProgress, currentItemCount)
                  state.isDragging = true
                },
                onDragEnd = { state.isDragging = false },
                onDragCancel = { state.isDragging = false },
                onVerticalDrag = { change, dragAmount ->
                  change.consume()
                  if (travelPx > 0f) {
                    dragProgress = (dragProgress + dragAmount / travelPx).coerceIn(0f, 1f)
                    val row = target.rowAt(dragProgress, currentItemCount)
                    if (row != requestedRow) {
                      requestedRow = row
                      target.requestRow(row)
                    }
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

private interface ScrollTarget {
  val isScrollInProgress: Boolean

  fun totalRows(itemCount: Int): Int

  fun visibleRows(itemCount: Int): Int

  fun firstVisibleRow(): Float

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

  override fun requestRow(row: Int) = state.requestScrollToItem(row * columns)
}

private const val MIN_SCREENS_FOR_THUMB = 3

private const val HIDE_DELAY_MS = 1_500L

private val THUMB_HEIGHT = 48.dp
private val THUMB_TOUCH_WIDTH = 48.dp
private val THUMB_WIDTH = 4.dp
private val THUMB_WIDTH_DRAGGING = 8.dp
