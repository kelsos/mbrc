package com.kelsos.mbrc.feature.misc.output

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kelsos.mbrc.core.common.utilities.AppError
import com.kelsos.mbrc.core.common.utilities.Outcome
import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.kelsos.mbrc.core.networking.NoDefaultConnectionException
import com.kelsos.mbrc.core.networking.api.OutputApi
import com.kelsos.mbrc.core.networking.dto.OutputResponse
import java.net.SocketException
import java.net.SocketTimeoutException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okio.IOException
import timber.log.Timber

class OutputSelectionViewModel(
  private val outputApi: OutputApi,
  private val dispatchers: AppCoroutineDispatchers
) : ViewModel() {
  private val result = MutableStateFlow<Outcome<OutputResponse>?>(null)
  val state = result.asStateFlow()

  private fun mapError(throwable: Throwable?): Outcome.Failure =
    when (throwable?.cause ?: throwable) {
      is NoDefaultConnectionException -> Outcome.Failure(AppError.NotConnected)
      is SocketException -> Outcome.Failure(AppError.ConnectionRefused)
      is SocketTimeoutException -> Outcome.Failure(AppError.NetworkTimeout)
      else -> Outcome.Failure(AppError.Unknown(throwable))
    }

  fun reload() {
    result.value = null
    request { outputApi.getOutputs() }
  }

  fun setOutput(output: String) {
    request { outputApi.setOutput(output) }
  }

  private fun request(load: suspend () -> OutputResponse) {
    viewModelScope.launch(dispatchers.network) {
      result.value = try {
        Outcome.Success(load())
      } catch (e: IOException) {
        Timber.e(e)
        mapError(e)
      }
    }
  }
}
