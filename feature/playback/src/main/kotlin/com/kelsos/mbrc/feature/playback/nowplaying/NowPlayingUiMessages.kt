package com.kelsos.mbrc.feature.playback.nowplaying

import com.kelsos.mbrc.core.common.mvvm.UiMessageBase

sealed interface NowPlayingUiMessages : UiMessageBase {
  class RefreshFailed(val throwable: Throwable) : NowPlayingUiMessages

  data object RefreshSucceeded : NowPlayingUiMessages

  /** A newer refresh took over before this one finished; dismiss the indicator without a result. */
  data object RefreshSuperseded : NowPlayingUiMessages

  data object NetworkUnavailable : NowPlayingUiMessages

  data object PlayFailed : NowPlayingUiMessages

  data object RemoveFailed : NowPlayingUiMessages

  data object MoveFailed : NowPlayingUiMessages

  data class SearchSuccess(val trackTitle: String) : NowPlayingUiMessages

  data object SearchNotFound : NowPlayingUiMessages
}
