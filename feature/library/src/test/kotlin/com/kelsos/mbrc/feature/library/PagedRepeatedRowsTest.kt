package com.kelsos.mbrc.feature.library

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.testing.asPagingSourceFactory
import androidx.paging.testing.asSnapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertWithMessage
import com.kelsos.mbrc.core.data.LIBRARY_WINDOW_SIZE
import com.kelsos.mbrc.core.data.PAGED_INITIAL_LOAD_SIZE
import com.kelsos.mbrc.core.data.PagedLoading
import com.kelsos.mbrc.core.data.paged
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PagedRepeatedRowsTest {
  @Test
  fun `the window drops a page only once the row limit is exceeded`() = runTest {
    for (count in LIBRARY_WINDOW_SIZE - 1..LIBRARY_WINDOW_SIZE + 1) {
      val source = (0 until count).toList().asPagingSourceFactory()
      val pages = paged({ source() }, key = { it }, loading = PagedLoading.JUMPABLE) { it }
      val rows = pages.asSnapshot { appendScrollWhile { true } }
      assertWithMessage("retained rows for $count").that(rows.size).isAtMost(LIBRARY_WINDOW_SIZE)
      assertWithMessage("last row for $count").that(rows.last()).isEqualTo(count - 1)
      if (count <= LIBRARY_WINDOW_SIZE) {
        assertWithMessage("no eviction for $count").that(rows.size).isEqualTo(count)
      }
    }
  }

  @Test
  fun `a row repeated across pages is dropped with placeholders off`() = runTest {
    assertRepeatDropped(PagedLoading.LOADED_ONLY)
  }

  @Test
  fun `a row repeated across pages is dropped with placeholders on`() = runTest {
    assertRepeatDropped(PagedLoading.PLACEHOLDERS)
  }

  @Test
  fun `a row repeated across pages is dropped in a jumpable list`() = runTest {
    assertRepeatDropped(PagedLoading.JUMPABLE)
  }

  @Test
  fun `scrolling beyond the window evicts old pages and restores them on return`() = runTest {
    val source = (0 until LIBRARY_WINDOW_SIZE * 3).toList().asPagingSourceFactory()
    val pages = paged({ source() }, key = { it }, loading = PagedLoading.JUMPABLE) { it }
    val end = pages.asSnapshot { appendScrollWhile { true } }
    assertWithMessage("retained rows").that(end.size).isAtMost(LIBRARY_WINDOW_SIZE)
    assertWithMessage("last row").that(end.last()).isEqualTo(LIBRARY_WINDOW_SIZE * 3 - 1)

    val start = pages.asSnapshot {
      appendScrollWhile { true }
      prependScrollWhile { true }
    }
    assertWithMessage("reloaded rows").that(start).containsExactlyElementsIn(0 until start.size)
      .inOrder()
    assertWithMessage("first page restored").that(start.size).isAtLeast(PAGED_INITIAL_LOAD_SIZE)
  }

  private suspend fun assertRepeatDropped(loading: PagedLoading) {
    val rows = paged(
      pagingSourceFactory = { ShiftedSecondPageSource() },
      key = { it },
      loading = loading
    ) { it }.asSnapshot { scrollTo(index = SCROLL_INTO_SECOND_PAGE) }

    assertWithMessage("each row once, in order, across the shifted page boundary")
      .that(rows)
      .containsExactlyElementsIn(0L until LAST_ROW_EXCLUSIVE)
      .inOrder()
  }

  /** Serves a second page starting one row early, as a read at a shifted offset would. */
  private class ShiftedSecondPageSource : PagingSource<Int, Long>() {
    override val jumpingSupported: Boolean = true

    override fun getRefreshKey(state: PagingState<Int, Long>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Long> = when (params) {
      is LoadParams.Append -> page(
        from = FIRST_PAGE_SIZE - 1L,
        until = LAST_ROW_EXCLUSIVE,
        nextKey = null
      )

      else -> page(from = 0, until = FIRST_PAGE_SIZE.toLong(), nextKey = FIRST_PAGE_SIZE)
    }

    private fun page(from: Long, until: Long, nextKey: Int?) = LoadResult.Page(
      data = (from until until).toList(),
      prevKey = null,
      nextKey = nextKey,
      itemsBefore = from.toInt(),
      itemsAfter = (LAST_ROW_EXCLUSIVE - until).toInt()
    )
  }

  private companion object {
    const val FIRST_PAGE_SIZE = PAGED_INITIAL_LOAD_SIZE
    const val SCROLL_INTO_SECOND_PAGE = FIRST_PAGE_SIZE + 20
    const val LAST_ROW_EXCLUSIVE = FIRST_PAGE_SIZE + 50L
  }
}
