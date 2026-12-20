package com.kelsos.mbrc.core.data

import androidx.paging.PagingSource
import androidx.paging.PagingState

/** A write can shift Room offsets before invalidation arrives. Never expose a duplicate UI key. */
internal class LibraryPagingSource<T : Any>(
  private val source: PagingSource<Int, T>,
  private val key: (T) -> Any
) : PagingSource<Int, T>() {
  private val offsetsByKey = HashMap<Any, Int>()

  init {
    registerInvalidatedCallback(source::invalidate)
    source.registerInvalidatedCallback(::invalidate)
  }

  override val jumpingSupported: Boolean get() = source.jumpingSupported

  override fun getRefreshKey(state: PagingState<Int, T>): Int? = source.getRefreshKey(state)

  override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
    val page = source.load(params)
    if (page !is LoadResult.Page) return page
    val start = when (params) {
      is LoadParams.Append -> params.key
      is LoadParams.Prepend -> (params.key - page.data.size).coerceAtLeast(0)
      is LoadParams.Refresh -> page.itemsBefore.coerceAtLeast(0)
    }
    return distinctPage(start, page)
  }

  @Synchronized
  private fun distinctPage(start: Int, page: LoadResult.Page<Int, T>): LoadResult.Page<Int, T> {
    val end = start + page.data.size
    // Reloaded offsets belong to dropped pages. Keep only keys close enough to overlap this load.
    offsetsByKey.values.removeAll {
      it in start until end || it < start - LIBRARY_WINDOW_SIZE || it >= end + LIBRARY_WINDOW_SIZE
    }
    val rows = page.data.filterIndexed { index, item ->
      offsetsByKey.putIfAbsent(key(item), start + index) == null
    }
    if (rows.size == page.data.size) return page
    return LoadResult.Page(rows, page.prevKey, page.nextKey, page.itemsBefore, page.itemsAfter)
  }
}
