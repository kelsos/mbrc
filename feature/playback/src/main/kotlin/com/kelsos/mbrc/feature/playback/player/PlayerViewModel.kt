package com.kelsos.mbrc.feature.playback.player

import androidx.lifecycle.viewModelScope
import com.kelsos.mbrc.core.common.mvvm.BaseViewModel
import com.kelsos.mbrc.core.common.settings.ChangeLogChecker
import com.kelsos.mbrc.core.common.state.AppStateFlow
import com.kelsos.mbrc.core.common.state.BasicTrackInfo
import com.kelsos.mbrc.core.common.state.PlayingPosition
import com.kelsos.mbrc.core.common.state.TrackDetails
import com.kelsos.mbrc.core.common.state.TrackInfo
import com.kelsos.mbrc.core.common.state.TrackRating
import com.kelsos.mbrc.core.common.state.displayArtistFlow
import com.kelsos.mbrc.core.networking.protocol.base.Protocol
import com.kelsos.mbrc.core.networking.protocol.usecases.UserActionUseCase
import com.kelsos.mbrc.core.networking.protocol.usecases.VolumeModifyUseCase
import com.kelsos.mbrc.core.networking.protocol.usecases.performUserAction
import com.kelsos.mbrc.feature.settings.domain.SettingsManager
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class PlayerViewModel(
  changeLogChecker: ChangeLogChecker,
  appState: AppStateFlow,
  private val userActionUseCase: UserActionUseCase,
  volume: VolumeModifyUseCase,
  settingsManager: SettingsManager
) : BaseViewModel<PlayerUiMessage>() {
  private val progressRelay: MutableSharedFlow<Int> = MutableSharedFlow()

  // Separate flows for granular recomposition
  val playingTrack: StateFlow<TrackInfo> = appState.playingTrack
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BasicTrackInfo())

  val playingPosition: StateFlow<PlayingPosition> = appState.playingPosition
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayingPosition())

  val trackRating: StateFlow<TrackRating> = appState.playingTrackRating
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TrackRating())

  val volumeState: StateFlow<VolumeState> = appState.playerStatus
    .map { VolumeState(volume = it.volume, mute = it.mute) }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VolumeState())

  val playbackState: StateFlow<PlaybackState> = appState.playerStatus
    .map { PlaybackState(playerState = it.state, shuffle = it.shuffle, repeat = it.repeat) }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaybackState())

  val isScrobbling: StateFlow<Boolean> = appState.playerStatus
    .map { it.scrobbling }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val trackDetails: StateFlow<TrackDetails> = appState.playingTrackDetails
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TrackDetails.EMPTY)

  val displayArtist: StateFlow<String> =
    appState.displayArtistFlow(settingsManager.showAlbumArtistFlow)
      .stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        appState.playingTrack.value.artist
      )

  val showRatingOnPlayer: StateFlow<Boolean> = settingsManager.showRatingOnPlayerFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val actions: IPlayerActions = PlayerActions(
    userActionUseCase = userActionUseCase,
    scope = viewModelScope,
    progressRelay = progressRelay,
    volume = volume
  )

  init {
    viewModelScope.launch {
      progressRelay.sample(ACTION_DEBOUNCE_MS).collect { position ->
        userActionUseCase.performUserAction(Protocol.NowPlayingPosition, position)
      }
    }

    viewModelScope.launch {
      if (changeLogChecker.checkShouldShowChangeLog()) {
        emit(PlayerUiMessage.ShowChangelog)
      }
    }
  }

  companion object {
    private const val ACTION_DEBOUNCE_MS = 800L
  }
}
