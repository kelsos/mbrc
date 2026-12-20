package com.kelsos.mbrc.core.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.filter
import androidx.paging.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Rows in the first page of every [paged] list; later pages hold half as many. */
const val PAGED_INITIAL_LOAD_SIZE = 100

private const val PAGE_SIZE = PAGED_INITIAL_LOAD_SIZE / 2
const val PAGED_JUMP_THRESHOLD = PAGE_SIZE * 3
const val LIBRARY_WINDOW_SIZE = PAGE_SIZE * 8

enum class PagedLoading {
  LOADED_ONLY,
  PLACEHOLDERS,
  JUMPABLE
}

/** [key] must match the stable identity used by the lazy layout. */
fun <T : Any, I : Any> paged(
  pagingSourceFactory: () -> PagingSource<Int, T>,
  key: (T) -> Any,
  loading: PagedLoading = PagedLoading.LOADED_ONLY,
  transform: (value: T) -> I
): Flow<PagingData<I>> {
  val config =
    PagingConfig(
      enablePlaceholders = loading != PagedLoading.LOADED_ONLY,
      pageSize = PAGE_SIZE,
      maxSize = when (loading) {
        PagedLoading.JUMPABLE -> LIBRARY_WINDOW_SIZE
        else -> PagingConfig.MAX_SIZE_UNBOUNDED
      },
      prefetchDistance = PAGED_INITIAL_LOAD_SIZE / 4,
      initialLoadSize = PAGED_INITIAL_LOAD_SIZE,
      jumpThreshold = when (loading) {
        PagedLoading.JUMPABLE -> PAGED_JUMP_THRESHOLD
        else -> PagingSource.LoadResult.Page.COUNT_UNDEFINED
      }
    )
  if (loading == PagedLoading.JUMPABLE) {
    return Pager(config) {
      LibraryPagingSource(pagingSourceFactory(), key)
    }.flow.map { it.map(transform) }
  }
  return Pager(
    config,
    pagingSourceFactory = pagingSourceFactory
  ).flow.map { data ->
    val seen = HashSet<Any>()
    data.filter { seen.add(key(it)) }.map(transform)
  }
}
