package com.kelsos.mbrc.feature.library.artists

import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.kelsos.mbrc.core.common.settings.ArtistSortPreference
import com.kelsos.mbrc.core.common.settings.LibrarySettings
import com.kelsos.mbrc.core.common.settings.SortOrder
import com.kelsos.mbrc.core.common.state.ConnectionStateFlow
import com.kelsos.mbrc.core.data.library.artist.Artist
import com.kelsos.mbrc.core.data.library.artist.ArtistRepository
import com.kelsos.mbrc.feature.library.LibrarySearchModel
import com.kelsos.mbrc.feature.library.queue.QueueHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private data class ArtistSearchParams(
  val keyword: String,
  val albumArtists: Boolean,
  val sortOrder: SortOrder
)

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseArtistViewModel(
  repository: ArtistRepository,
  searchModel: LibrarySearchModel,
  private val librarySettings: LibrarySettings,
  queueHandler: QueueHandler,
  connectionStateFlow: ConnectionStateFlow
) : BaseArtistViewModel(queueHandler, connectionStateFlow) {
  val shouldDisplayOnlyArtists = librarySettings.shouldDisplayOnlyArtists
  val sortPreference: Flow<ArtistSortPreference> = librarySettings.artistSortPreferenceFlow

  private val browseQuery =
    combine(
      searchModel.term,
      shouldDisplayOnlyArtists,
      sortPreference
    ) { keyword, albumArtists, sort ->
      ArtistSearchParams(keyword, albumArtists, sort.order)
    }

  val sections = browseQuery.flatMapLatest { (keyword, albumArtists, sortOrder) ->
    if (keyword.isEmpty()) repository.sections(albumArtists, sortOrder) else flowOf(null)
  }

  override val artists: Flow<PagingData<Artist>> =
    browseQuery.flatMapLatest { (keyword, albumArtists, sortOrder) ->
      if (keyword.isEmpty()) {
        if (albumArtists) {
          repository.getAlbumArtistsOnly(sortOrder)
        } else {
          repository.getAll(sortOrder)
        }
      } else {
        repository.search(keyword, sortOrder)
      }
    }.cachedIn(viewModelScope)

  val showSync = searchModel.term.map { it.isEmpty() }

  fun updateSortPreference(preference: ArtistSortPreference) {
    viewModelScope.launch {
      librarySettings.setArtistSortPreference(preference)
    }
  }
}
