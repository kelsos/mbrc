package com.kelsos.mbrc.feature.library.artists

import com.kelsos.mbrc.core.common.mvvm.UiMessageBase
import com.kelsos.mbrc.core.data.library.artist.Artist

sealed interface ArtistUiMessage : UiMessageBase {
  data class OpenArtistAlbums(val artist: Artist) : ArtistUiMessage
}
