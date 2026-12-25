package com.kelsos.mbrc.core.common.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GenreTapActionTest {
  @Test
  fun `every action is read back from its stored value`() {
    for (action in GenreTapAction.entries) {
      assertThat(GenreTapAction.fromString(action.value)).isEqualTo(action)
    }
  }

  @Test
  fun `an unknown stored value opens the artists`() {
    for (value in listOf("", "ARTISTS", "playlists")) {
      assertThat(GenreTapAction.fromString(value)).isEqualTo(GenreTapAction.ARTISTS)
    }
  }
}
