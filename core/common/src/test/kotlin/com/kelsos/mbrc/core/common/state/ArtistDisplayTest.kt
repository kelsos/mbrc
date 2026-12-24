package com.kelsos.mbrc.core.common.state

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtistDisplayTest {
  private val track = BasicTrackInfo(artist = "Track Artist")
  private val tagged = TrackDetails(albumArtist = "Album Artist")

  @Test
  fun `the track artist is shown while the setting is off`() {
    assertThat(displayArtist(track, tagged, showAlbumArtist = false)).isEqualTo("Track Artist")
  }

  @Test
  fun `the album artist is shown while the setting is on`() {
    assertThat(displayArtist(track, tagged, showAlbumArtist = true)).isEqualTo("Album Artist")
  }

  @Test
  fun `a missing or blank album artist falls back to the track artist`() {
    listOf("", "  ").forEach { albumArtist ->
      val details = TrackDetails(albumArtist = albumArtist)

      assertThat(displayArtist(track, details, showAlbumArtist = true)).isEqualTo("Track Artist")
    }
  }

  @Test
  fun `the result is empty when neither artist is known`() {
    assertThat(displayArtist(BasicTrackInfo(), TrackDetails.EMPTY, showAlbumArtist = true))
      .isEmpty()
  }
}
