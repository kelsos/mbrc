package com.kelsos.mbrc.core.ui.compose

import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.kelsos.mbrc.core.ui.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PagedScreensTest {
  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val loadFailed = context.getString(R.string.paging_load_failed)
  private val retry = context.getString(R.string.action_retry)

  @Test
  fun `a failed first load on a list shows an error whose retry loads the rows`() {
    composeRule.setContent {
      PagingListScreen(items = pagedRows(failingPage = 0), listId = "test") { RowText(it) }
    }

    composeRule.onNodeWithText(loadFailed).assertExists()
    composeRule.onNodeWithText(retry).performClick()

    composeRule.onNodeWithText("row 0").assertExists()
    composeRule.onNodeWithText(loadFailed).assertDoesNotExist()
  }

  @Test
  fun `a failed first load under pull to refresh shows an error whose retry loads the rows`() {
    composeRule.setContent {
      SwipeRefreshScreen(
        items = pagedRows(failingPage = 0),
        listId = "test",
        isRefreshing = false,
        onRefresh = {}
      ) { RowText(it) }
    }

    composeRule.onNodeWithText(loadFailed).assertExists()
    composeRule.onNodeWithText(retry).performClick()

    composeRule.onNodeWithText("row 0").assertExists()
  }

  @Test
  fun `a failed next page on a list shows a retry footer that loads the page`() {
    composeRule.setContent {
      PagingListScreen(
        items = pagedRows(failingPage = 1),
        listId = "test"
      ) { RowText(it) }
    }

    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(retry))
    composeRule.onNodeWithText(retry).performClick()

    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("row $PAGE_SIZE"))
  }

  @Test
  fun `a failed next page on a grid shows a retry footer that loads the page`() {
    composeRule.setContent {
      PagingGridScreen(
        items = pagedRows(failingPage = 1),
        listId = "test"
      ) { RowText(it) }
    }

    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(retry))
    composeRule.onNodeWithText(retry).performClick()

    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("row $PAGE_SIZE"))
  }

  @Test
  fun `a failed page in a list with placeholders shows a retry where its rows belong`() {
    composeRule.setContent {
      PagingListScreen(
        items = pagedRows(failingPage = 1, placeholders = true),
        listId = "test"
      ) { RowText(it) }
    }

    composeRule.onNode(hasScrollToNodeAction()).performScrollToIndex(PAGE_SIZE + 1)
    composeRule.onAllNodesWithText(retry).onFirst().performClick()

    composeRule.onNodeWithText("row ${PAGE_SIZE + 1}").assertExists()
  }

  @Test
  fun `an unloaded slot retries a failed track page below a header without a footer`() {
    composeRule.setContent {
      val tracks = pagedRows(failingPage = 1, placeholders = true)
      LazyColumn {
        item { Text("Album") }
        items(tracks.itemCount) { index ->
          tracks[index]?.let { RowText(it) } ?: UnloadedSlot(tracks) {
            ListRowPlaceholder(showSubtitle = true, showCover = false)
          }
        }
      }
    }

    composeRule.onNode(hasScrollToNodeAction()).performScrollToIndex(PAGE_SIZE + 1)
    composeRule.onAllNodesWithText(retry).onFirst().performClick()
    composeRule.onNodeWithText("row $PAGE_SIZE").assertExists()
  }

  @Composable
  private fun pagedRows(failingPage: Int, placeholders: Boolean = false): LazyPagingItems<Int> =
    remember {
      Pager(
        PagingConfig(
          pageSize = PAGE_SIZE,
          initialLoadSize = PAGE_SIZE,
          prefetchDistance = 1,
          enablePlaceholders = placeholders
        )
      ) { FailsOnceSource(failingPage) }.flow
    }.collectAsLazyPagingItems()

  @Composable
  private fun RowText(index: Int) {
    Text(text = "row $index", modifier = Modifier.height(48.dp))
  }

  /** Serves [LAST_PAGE] + 1 pages of [PAGE_SIZE] rows, failing [failingPage] the first time it loads. */
  private class FailsOnceSource(private val failingPage: Int) : PagingSource<Int, Int>() {
    private var failed = false

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Int> {
      val page = params.key ?: 0
      if (page == failingPage && !failed) {
        failed = true
        return LoadResult.Error(IllegalStateException("page $page"))
      }
      val start = page * PAGE_SIZE
      val end = start + PAGE_SIZE
      return LoadResult.Page(
        data = (start until end).toList(),
        prevKey = null,
        nextKey = if (page < LAST_PAGE) page + 1 else null,
        itemsBefore = start,
        itemsAfter = (LAST_PAGE + 1) * PAGE_SIZE - end
      )
    }

    override fun getRefreshKey(state: PagingState<Int, Int>): Int? = null
  }

  private companion object {
    const val PAGE_SIZE = 20
    const val LAST_PAGE = 2
  }
}
