package com.kelsos.mbrc.feature.library.genres

import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import com.kelsos.mbrc.core.common.settings.GenreTapAction
import com.kelsos.mbrc.core.common.settings.LibrarySettings
import com.kelsos.mbrc.core.common.state.ConnectionStateFlow
import com.kelsos.mbrc.core.data.library.genre.Genre
import com.kelsos.mbrc.core.queue.Queue
import com.kelsos.mbrc.feature.library.BaseLibraryViewModel
import com.kelsos.mbrc.feature.library.queue.QueueHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

abstract class BaseGenreViewModel(
  private val queueHandler: QueueHandler,
  private val librarySettings: LibrarySettings,
  connectionStateFlow: ConnectionStateFlow
) : BaseLibraryViewModel<GenreUiMessage>(connectionStateFlow) {
  abstract val genres: Flow<PagingData<Genre>>

  fun queue(queue: Queue, genre: Genre) {
    if (queue == Queue.Default) {
      open(genre)
      return
    }

    launchQueue { queueHandler.queueGenre(queue, genre.genre) }
  }

  private fun open(genre: Genre) {
    viewModelScope.launch {
      emit(
        when (librarySettings.genreTapActionFlow.first()) {
          GenreTapAction.ARTISTS -> GenreUiMessage.OpenArtists(genre)
          GenreTapAction.ALBUMS -> GenreUiMessage.OpenAlbums(genre)
          GenreTapAction.TRACKS -> GenreUiMessage.OpenTracks(genre)
        }
      )
    }
  }

  fun goToAlbums(genre: Genre) {
    launchDefault(GenreUiMessage.OpenAlbums(genre))
  }
}
