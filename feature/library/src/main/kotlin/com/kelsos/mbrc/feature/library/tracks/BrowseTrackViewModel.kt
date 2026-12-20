package com.kelsos.mbrc.feature.library.tracks

import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.kelsos.mbrc.core.common.settings.LibrarySettings
import com.kelsos.mbrc.core.common.settings.TrackSortPreference
import com.kelsos.mbrc.core.common.state.ConnectionStateFlow
import com.kelsos.mbrc.core.data.library.track.TrackRepository
import com.kelsos.mbrc.feature.library.LibrarySearchModel
import com.kelsos.mbrc.feature.library.queue.QueueHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseTrackViewModel(
  repository: TrackRepository,
  queueHandler: QueueHandler,
  searchModel: LibrarySearchModel,
  private val librarySettings: LibrarySettings,
  connectionStateFlow: ConnectionStateFlow
) : BaseTrackViewModel(queueHandler, librarySettings, connectionStateFlow) {

  val sortPreference: Flow<TrackSortPreference> = librarySettings.trackSortPreferenceFlow

  private val browseQuery =
    combine(searchModel.term, sortPreference) { term, sort ->
      Triple(term, sort.field, sort.order)
    }

  val sections = browseQuery.flatMapLatest { (term, field, order) ->
    if (term.isEmpty()) repository.sections(field, order) else flowOf(null)
  }

  override val tracks =
    browseQuery.flatMapLatest { (term, field, order) ->
      if (term.isEmpty()) {
        repository.getAll(field, order)
      } else {
        repository.search(term, field, order)
      }
    }.cachedIn(viewModelScope)

  val showSync = searchModel.term.map { it.isEmpty() }

  fun updateSortPreference(preference: TrackSortPreference) {
    viewModelScope.launch {
      librarySettings.setTrackSortPreference(preference)
    }
  }
}
