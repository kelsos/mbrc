package com.kelsos.mbrc.core.ui.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThinSliderTest {
  @get:Rule
  val compose = createComposeRule()

  @Test
  fun `playback updates move the slider without sending a seek`() {
    var position by mutableFloatStateOf(0f)
    val seeks = mutableListOf<Float>()
    var finished = 0
    compose.setContent {
      ThinSlider(
        value = position,
        onValueChange = {
          seeks.add(it)
          position = it
        },
        onValueChangeFinished = { finished++ }
      )
    }

    sliderAt(0f).assertExists()
    compose.runOnIdle { position = 0.5f }
    sliderAt(0.5f).performSemanticsAction(SemanticsActions.SetProgress) {
      assertThat(it(1f)).isTrue()
    }
    sliderAt(1f).assertExists()
    compose.runOnIdle {
      assertThat(seeks).containsExactly(1f)
      assertThat(finished).isEqualTo(1)
    }
  }

  private fun sliderAt(value: Float) =
    compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(value, 0f..1f)))
}
