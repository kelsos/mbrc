package com.kelsos.mbrc.feature.library.compose.tabs

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrackArtworkTest {
  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `artwork resumes after jumps but never disappears for overlapping pages`() {
    var loaded by mutableStateOf(IntRange.EMPTY)
    val states = mutableListOf<Boolean>()
    composeRule.setContent {
      val ready by rememberTrackArtworkReady(loaded)
      val visible = ready
      SideEffect { states.add(visible) }
    }

    fun moveTo(range: IntRange): List<Boolean> {
      composeRule.runOnIdle {
        states.clear()
        loaded = range
      }
      composeRule.waitForIdle()
      return states.distinct()
    }

    assertThat(moveTo(0..99)).containsExactly(true)
    assertThat(moveTo(99..198)).containsExactly(true)
    assertThat(moveTo(199..298)).containsExactly(false, true).inOrder()
    assertThat(moveTo(0..99)).containsExactly(false, true).inOrder()
    assertThat(moveTo(50..149)).containsExactly(true)
  }

  @Test
  fun `a second jump during deferral restores artwork readiness for the final page`() {
    var loaded by mutableStateOf(0..99)
    val states = mutableListOf<Pair<IntRange, Boolean>>()
    composeRule.setContent {
      val page = loaded
      val ready = rememberTrackArtworkReady(page).value
      SideEffect {
        states.add(page to ready)
        if (page == 500..599 && !ready) loaded = 900..999
      }
    }

    composeRule.runOnIdle { loaded = 500..599 }
    composeRule.waitForIdle()

    assertThat(states.distinct()).containsExactly(
      0..99 to true,
      500..599 to false,
      900..999 to false,
      900..999 to true
    ).inOrder()
  }
}
