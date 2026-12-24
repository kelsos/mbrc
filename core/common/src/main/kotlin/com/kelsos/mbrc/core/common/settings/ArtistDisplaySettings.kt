package com.kelsos.mbrc.core.common.settings

import kotlinx.coroutines.flow.Flow

interface ArtistDisplaySettings {
  val showAlbumArtistFlow: Flow<Boolean>
}
