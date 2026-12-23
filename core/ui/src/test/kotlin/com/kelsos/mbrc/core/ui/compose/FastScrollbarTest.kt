package com.kelsos.mbrc.core.ui.compose

import android.content.Context
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.kelsos.mbrc.core.ui.R
import java.util.concurrent.atomic.AtomicBoolean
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

  private val failNextJump = AtomicBoolean()
  private var rowClicks = 0
  private var longPresses = 0

  @Test
  fun `refreshable lists without a known total do not offer fast scrolling`() {
    composeRule.setContent {
      SwipeRefreshScreen(
        items = jumpableRows(LARGE_LIBRARY),
        listId = "playlist",
        isRefreshing = false,
        onRefresh = {},
        modifier = Modifier.testTag(LIST)
      ) { RowText(it) }
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("row 0").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).assertDoesNotExist()
  }

  @Test
  fun `only the last two pixels at either edge snap to the endpoint`() {
    val travel = 1024f
    for (distance in listOf(1f, 2f, 3f)) {
      val progress = distance / travel
      val expected = if (distance <= 2f) 0f else progress
      assertWithMessage("start at $distance").that(snapToEdge(progress, travel)).isEqualTo(expected)
      assertWithMessage("end at $distance").that(snapToEdge(1f - progress, travel))
        .isEqualTo(1f - expected)
    }
    assertWithMessage("no travel").that(snapToEdge(0.5f, 0f)).isEqualTo(0f)
  }

  @Test
  fun `the section bubble follows the thumb and disappears on release`() {
    composeRule.setContent {
      SwipeRefreshScreen(
        items = jumpableRows(LARGE_LIBRARY),
        listId = "sections",
        fastScrollEnabled = true,
        isRefreshing = false,
        onRefresh = {},
        modifier = Modifier.testTag(LIST),
        sectionLabel = { if (it < LARGE_LIBRARY / 2) "A" else "Z" }
      ) { RowText(it) }
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("row 0").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    val thumb = composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG)
    thumb.performTouchInput {
      down(center)
      moveBy(Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
    }
    composeRule.onNodeWithText("Z").assertExists()
    thumb.performTouchInput { up() }
    composeRule.onNodeWithText("Z").assertDoesNotExist()
  }

  @Test
  fun `dragging the full track including movement before touch slop reaches the last row`() {
    showList(LARGE_LIBRARY)
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    val thumb = composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG)
    val height = composeRule.onNodeWithTag(LIST).fetchSemanticsNode().boundsInRoot.height
    val travel = height - thumb.fetchSemanticsNode().boundsInRoot.height
    val initialMovement = 6f
    thumb.performTouchInput {
      down(center)
      moveBy(Offset(0f, initialMovement))
    }
    repeat(DRAG_STEPS) {
      thumb.performTouchInput { moveBy(Offset(0f, (travel - initialMovement) / DRAG_STEPS)) }
      composeRule.waitForIdle()
    }
    awaitLoadsSettled()
    assertWithMessage("intermediate loads").that(loads.filter { it >= PAST_THE_SWIPE }).isEmpty()
    thumb.performTouchInput { up() }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("row ${LARGE_LIBRARY - 1}").fetchSemanticsNodes().isNotEmpty()
    }
    awaitLoadsSettled()
    assertWithMessage("only the final destination loads")
      .that(loads.filter { it >= PAST_THE_SWIPE })
      .hasSize(1)
  }

  @Test
  fun `releasing beyond either endpoint tolerates a small movement back toward the list`() {
    showList(LARGE_LIBRARY)
    val thumb = composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG)
    val height = composeRule.onNodeWithTag(LIST).fetchSemanticsNode().boundsInRoot.height

    fun dragPastEdge(distance: Float, expectedRow: Int) {
      thumb.performTouchInput {
        down(center)
        moveBy(Offset(0f, distance))
        moveBy(Offset(0f, -distance * 0.01f))
        up()
      }
      composeRule.waitUntil(timeoutMillis = 5_000) {
        composeRule.onAllNodesWithText("row $expectedRow").fetchSemanticsNodes().isNotEmpty()
      }
      awaitLoadsSettled()
    }

    dragPastEdge(height, LARGE_LIBRARY - 1)
    dragPastEdge(-height, 0)
  }

  @Test
  fun `reversing a distant preview restores loaded rows without jumping`() {
    showList(LARGE_LIBRARY)
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    val thumb = composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG)
    thumb.performTouchInput {
      down(center)
      moveBy(Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
    }
    composeRule.waitForIdle()
    thumb.performTouchInput {
      moveBy(Offset(0f, -DRAG_STEP_PX * DRAG_STEPS))
      up()
    }
    awaitLoadsSettled()
    composeRule.onNodeWithText("row 0").assertExists()
    assertWithMessage("preview loads").that(loads.filter { it >= PAST_THE_SWIPE }).isEmpty()
  }

  @Test
  fun `tapping through the thumb activates the underlying row`() {
    showList(LARGE_LIBRARY)
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).performTouchInput { click() }
    composeRule.runOnIdle { assertWithMessage("row clicks").that(rowClicks).isEqualTo(1) }
  }

  @Test
  fun `holding the visible thumb before dragging does not long press the row`() {
    showList(LARGE_LIBRARY)
    val thumb = composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG)
    thumb.performTouchInput { down(Offset(right - 1f, center.y)) }
    composeRule.mainClock.advanceTimeBy(1_000)
    thumb.performTouchInput {
      moveBy(Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
      up()
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("row ${LARGE_LIBRARY - 1}").fetchSemanticsNodes().isNotEmpty()
    }
    assertWithMessage("row long presses").that(longPresses).isEqualTo(0)
    assertWithMessage("row clicks").that(rowClicks).isEqualTo(0)
  }

  @Test
  fun `the last row stays visible when loaded rows grow taller than their placeholders`() {
    composeRule.setContent {
      PagingListScreen(
        items = jumpableRows(LARGE_LIBRARY),
        listId = LIST,
        key = { it },
        placeholder = { ListRowPlaceholder() }
      ) { Text("row $it", Modifier.height(96.dp)) }
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("row 0").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).performTouchInput {
      down(center)
      moveBy(Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
      up()
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("row ${LARGE_LIBRARY - 1}").fetchSemanticsNodes().isNotEmpty()
    }
  }

  @Test
  fun `a failed jump can be retried from the unloaded rows`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val retry = context.getString(R.string.action_retry)
    showList(LARGE_LIBRARY)
    failNextJump.set(true)
    composeRule.onNodeWithTag(LIST).performTouchInput { swipeUp() }
    composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG).performTouchInput {
      down(center)
      moveBy(Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
      up()
    }
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText(retry).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onAllNodesWithText(retry).onFirst().performClick()
    composeRule.waitUntil(timeoutMillis = 10_000) {
      composeRule.onAllNodesWithText("row ${LARGE_LIBRARY - 1}").fetchSemanticsNodes().isNotEmpty()
    }
  }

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
      moveBy(Offset(0f, DRAG_STEP_PX / 2))
      updatePointerTo(0, center + Offset(0f, DRAG_STEP_PX * DRAG_STEPS))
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
  fun `long lists show the thumb immediately and hide cached rows during drag`() {
    showList(totalRows = LARGE_LIBRARY)
    composeRule.mainClock.advanceTimeBy(3_000)
    val thumb = composeRule.onNodeWithTag(FAST_SCROLLBAR_THUMB_TAG)
    thumb.assertExists()
    val firstRow = composeRule.onNodeWithText("row 0")
    val originalId = firstRow.fetchSemanticsNode().id
    thumb.performTouchInput {
      down(center)
      moveBy(Offset(0f, -DRAG_STEP_PX))
    }
    composeRule.onAllNodesWithText("preview").onFirst().assertExists()
    assertWithMessage("retained during drag").that(firstRow.fetchSemanticsNode().id)
      .isEqualTo(originalId)
    thumb.performTouchInput { up() }
    composeRule.onNodeWithText("preview").assertDoesNotExist()
    assertWithMessage("retained after release").that(firstRow.fetchSemanticsNode().id)
      .isEqualTo(originalId)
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

    assertWithMessage("drag must not click a row").that(rowClicks).isEqualTo(0)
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
        placeholder = { Text("preview", Modifier.height(ROW_HEIGHT)) },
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
    ) { OffsetSource(totalRows, loads, loadsInFlight, failNextJump) }.flow
  }.collectAsLazyPagingItems()

  @Composable
  private fun RowText(index: Int) {
    Text(
      text = "row $index",
      modifier = Modifier.fillMaxWidth().height(ROW_HEIGHT).combinedClickable(
        onClick = { rowClicks++ },
        onLongClick = { longPresses++ }
      )
    )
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
    private val inFlight: AtomicInteger,
    private val failNextJump: AtomicBoolean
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
      if (params is LoadParams.Refresh && start > 0 && failNextJump.getAndSet(false)) {
        return LoadResult.Error(IllegalStateException("jump"))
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
