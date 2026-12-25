package com.kelsos.mbrc.feature.library.genres

import com.kelsos.mbrc.core.common.mvvm.UiMessageBase
import com.kelsos.mbrc.core.data.library.genre.Genre

sealed interface GenreUiMessage : UiMessageBase {
  data class OpenArtists(val genre: Genre) : GenreUiMessage

  data class OpenAlbums(val genre: Genre) : GenreUiMessage

  data class OpenTracks(val genre: Genre) : GenreUiMessage
}
