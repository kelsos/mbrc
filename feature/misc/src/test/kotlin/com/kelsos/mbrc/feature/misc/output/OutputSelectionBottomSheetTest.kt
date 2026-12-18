package com.kelsos.mbrc.feature.misc.output

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.kelsos.mbrc.core.common.test.testDispatcher
import com.kelsos.mbrc.core.common.test.testDispatchers
import com.kelsos.mbrc.core.networking.api.OutputApi
import com.kelsos.mbrc.core.networking.dto.OutputResponse
import com.kelsos.mbrc.feature.misc.R
import com.kelsos.mbrc.feature.misc.output.compose.OutputSelectionBottomSheet
import io.mockk.coEvery
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OutputSelectionBottomSheetTest {
  @get:Rule
  val compose = createComposeRule()

  @Test
  fun `empty message appears only after the request completes`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val message = context.getString(R.string.output_selection__no_devices)
    val api = mockk<OutputApi>()
    coEvery { api.getOutputs() } returns OutputResponse()
    val viewModel = OutputSelectionViewModel(api, testDispatchers)

    compose.setContent { OutputSelectionBottomSheet(onDismiss = {}, viewModel = viewModel) }

    compose.onNodeWithText(message).assertDoesNotExist()
    testDispatcher.scheduler.runCurrent()
    compose.onNodeWithText(message).assertExists()
  }
}
