package com.kelsos.mbrc.core.common.state

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The artist to show for [track]: the album artist when [showAlbumArtist] is set and [details]
 * has one, the track artist otherwise.
 */
fun displayArtist(track: TrackInfo, details: TrackDetails, showAlbumArtist: Boolean): String =
  if (showAlbumArtist) details.albumArtist.ifBlank { track.artist } else track.artist

fun AppStateFlow.displayArtistFlow(showAlbumArtist: Flow<Boolean>): Flow<String> =
  combine(playingTrack, playingTrackDetails, showAlbumArtist, ::displayArtist)
    .distinctUntilChanged()
