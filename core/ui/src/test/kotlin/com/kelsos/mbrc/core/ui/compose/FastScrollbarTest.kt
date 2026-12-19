package com.kelsos.mbrc.core.ui.compose

import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FastScrollbarTest {
  @get:Rule
  val composeRule = createComposeRule()

  private val loads = mutableListOf<Int>()
  private val loadsInFlight = AtomicInteger()

  @Test
  fun `releasing immediately after a grid drag reaches the final cell`() {
    composeRule.setContent {
      PagingGridScreen(
        items = jumpableRows(LARGE_LIBRARY),
        listId = "grid",
        modifier = Modifier.testTag(LIST),
        key = { it },
        placeholder = { RowText(-1) }
      ) { RowText(it) }
    }
    composeRule.waitUntil(timeoutMillis = 10_000) {
      composeRule.onAllNodesWithText("row 0").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).performTouchInput {
      down(center)
      moveBy(Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
      up()
    }
    composeRule.waitUntil(timeoutMillis = 10_000) {
      composeRule.onAllNodesWithText("row ${LARGE_LIBRARY - 1}").fetchSemanticsNodes().isNotEmpty()
    }
  }

  @Test
  fun `a list shorter than three screens never shows the thumb`() {
    showList(totalRows = 20)

    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }

    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).assertDoesNotExist()
  }

  @Test
  fun `scrolling a long list shows the thumb`() {
    showList(totalRows = LARGE_LIBRARY)

    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }

    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).assertExists()
  }

  @Test
  fun `dragging the thumb loads nothing on the way, then lands at the end in one jump`() {
    showList(totalRows = LARGE_LIBRARY)
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }

    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).performTouchInput {
      down(center)
      repeat(DRAG_STEPS) { moveBy(Offset(0f, DRAG_STEP_PX)) }
    }
    awaitLoadsSettled()

    assertWithMessage("page loads past the top of the list while the thumb is held at the end")
      .that(loads.filter { it >= PAST_THE_SWIPE })
      .isEmpty()

    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).performTouchInput { up() }
    composeRule.waitUntil(timeoutMillis = 10_000) {
      composeRule.onAllNodesWithText("row ${LARGE_LIBRARY - 1}").fetchSemanticsNodes().isNotEmpty()
    }
    awaitLoadsSettled()

    val farLoads = loads.filter { it >= PAST_THE_SWIPE }
    assertWithMessage("page loads past the top of the list after releasing the thumb")
      .that(farLoads)
      .hasSize(1)
    assertWithMessage("offset of the one load after release")
      .that(farLoads.single())
      .isAtLeast(LARGE_LIBRARY - JUMP_THRESHOLD)
  }

  /**
   * Waits until every load Paging has asked for has returned. The fake queries finish off the main
   * thread, and a returning page can start the next load, so this idles until both sides are quiet.
   */
  private fun awaitLoadsSettled() {
    do {
      composeRule.waitForIdle()
      composeRule.waitUntil(timeoutMillis = 10_000) { loadsInFlight.get() == 0 }
      composeRule.waitForIdle()
    } while (loadsInFlight.get() > 0)
  }

  private fun showList(totalRows: Int) {
    composeRule.setContent {
      PagingListScreen(
        items = jumpableRows(totalRows),
        listId = "test",
        modifier = Modifier.testTag(LIST),
        key = { it }
      ) { RowText(it) }
    }
    composeRule.waitUntil(timeoutMillis = 10_000) {
      composeRule.onAllNodesWithText("row 0").fetchSemanticsNodes().isNotEmpty()
    }
  }

  @Composable
  private fun jumpableRows(totalRows: Int): LazyPagingItems<Int> = remember {
    Pager(
      PagingConfig(
        pageSize = PAGE_SIZE,
        initialLoadSize = PAGE_SIZE * 2,
        prefetchDistance = PAGE_SIZE / 2,
        enablePlaceholders = true,
        jumpThreshold = JUMP_THRESHOLD
      )
    ) { OffsetSource(totalRows, loads, loadsInFlight) }.flow
  }.collectAsLazyPagingItems()

  @Composable
  private fun RowText(index: Int) {
    Text(text = "row $index", modifier = Modifier.height(ROW_HEIGHT))
  }

  /**
   * Pages rows `0 until totalRows` by offset, the way Room's `LimitOffsetPagingSource` does, and
   * records the offset of every load in [loads], counting the ones still running in [inFlight].
   *
   * Each load waits [QUERY_MS] on another thread, as a Room query does. A load that returns without
   * leaving the main thread starves Paging's jump refresh, which then only lands after dozens of
   * appends, a walk that never happens against a real database.
   */
  private class OffsetSource(
    private val totalRows: Int,
    private val loads: MutableList<Int>,
    private val inFlight: AtomicInteger
  ) : PagingSource<Int, Int>() {
    override val jumpingSupported: Boolean = true

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Int> {
      val key = params.key ?: 0
      val start = when (params) {
        is LoadParams.Prepend -> (key - params.loadSize).coerceAtLeast(0)
        else -> key.coerceIn(0, totalRows)
      }
      val end = when (params) {
        is LoadParams.Prepend -> key
        else -> (start + params.loadSize).coerceAtMost(totalRows)
      }
      loads += start
      inFlight.incrementAndGet()
      try {
        withContext(Dispatchers.IO) { Thread.sleep(QUERY_MS) }
      } finally {
        inFlight.decrementAndGet()
      }
      return LoadResult.Page(
        data = (start until end).toList(),
        prevKey = start.takeIf { it > 0 },
        nextKey = end.takeIf { it < totalRows },
        itemsBefore = start,
        itemsAfter = totalRows - end
      )
    }

    override fun getRefreshKey(state: PagingState<Int, Int>): Int? = state.anchorPosition?.let {
      (it - state.config.initialLoadSize / 2).coerceAtLeast(0)
    }
  }

  private companion object {
    const val LIST = "list"
    const val QUERY_MS = 10L

    /** Rows past anything a single swipe from the top can load, prefetch included. */
    const val PAST_THE_SWIPE = 1_000
    const val PAGE_SIZE = 50
    const val JUMP_THRESHOLD = PAGE_SIZE * 3
    const val LARGE_LIBRARY = 15_000
    const val DRAG_STEPS = 20
    const val DRAG_STEP_PX = 500f
    val ROW_HEIGHT = 48.dp
  }
}
