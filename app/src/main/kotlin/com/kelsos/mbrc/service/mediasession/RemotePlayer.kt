package com.kelsos.mbrc.service.mediasession

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures.immediateVoidFuture
import com.google.common.util.concurrent.ListenableFuture
import com.kelsos.mbrc.R
import com.kelsos.mbrc.core.common.state.AppStateFlow
import com.kelsos.mbrc.core.common.state.PlayerState
import com.kelsos.mbrc.core.common.state.PlayingPosition
import com.kelsos.mbrc.core.common.state.ShuffleMode
import com.kelsos.mbrc.core.common.state.orEmpty
import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.kelsos.mbrc.core.networking.protocol.actions.UserAction
import com.kelsos.mbrc.core.networking.protocol.base.Protocol
import com.kelsos.mbrc.core.networking.protocol.usecases.UserActionUseCase
import com.kelsos.mbrc.core.networking.protocol.usecases.VolumeModifyUseCase
import com.kelsos.mbrc.core.networking.protocol.usecases.next
import com.kelsos.mbrc.core.networking.protocol.usecases.pause
import com.kelsos.mbrc.core.networking.protocol.usecases.performUserAction
import com.kelsos.mbrc.core.networking.protocol.usecases.play
import com.kelsos.mbrc.core.networking.protocol.usecases.previous
import com.kelsos.mbrc.core.platform.media.toMediaItem
import com.kelsos.mbrc.core.platform.state.toPlayingTrack
import kotlin.math.abs
import kotlin.time.DurationUnit
import kotlin.time.toDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

@OptIn(UnstableApi::class)
class RemotePlayer(
  context: Context,
  private val userActionUseCase: UserActionUseCase,
  private val volumeModifyUseCase: VolumeModifyUseCase,
  private val appState: AppStateFlow,
  private val dispatchers: AppCoroutineDispatchers,
  private val scope: CoroutineScope
) : SimpleBasePlayer(context.mainLooper) {
  private val playlistTitle = context.getString(R.string.nav_now_playing)

  private val seekRequests = latestWins<Long>()

  private fun <T> latestWins() =
    MutableSharedFlow<T>(extraBufferCapacity = REQUEST_BUFFER, onBufferOverflow = DROP_OLDEST)

  private fun <T> MutableSharedFlow<T>.throttled() =
    merge(sample(THROTTLE_MS), debounce(THROTTLE_MS)).distinctUntilChanged()

  /** The position [getState] last handed to Media3, which the session now extrapolates from. */
  private var reportedPosition: PlayingPosition? = null

  init {
    appState.playerStatus.invalidateStateOnEach(scope)
    appState.playingTrack.invalidateStateOnEach(scope)
    appState.playingPosition.onEach { position ->
      withContext(dispatchers.main) {
        val reported = reportedPosition
        val playing = appState.playerStatus.value.state == PlayerState.Playing
        if (reported == null || position.departsFrom(reported, contentPosition, playing)) {
          invalidateState()
        }
      }
    }.launchIn(scope)

    scope.launch(dispatchers.network) {
      seekRequests.throttled().collect {
        userActionUseCase.performUserAction(Protocol.NowPlayingPosition, it)
      }
    }
  }

  private fun <T> StateFlow<T>.invalidateStateOnEach(scope: CoroutineScope) = onEach {
    withContext(dispatchers.main) { invalidateState() }
  }.launchIn(scope)

  /**
   * Runs a command off the main thread and answers Media3 immediately.
   *
   * Media3 dispatches these handlers on the application main looper, and every command ends in a
   * suspending write to the outgoing message queue. That queue parks the caller whenever nothing is
   * draining it, which is exactly the case while the connection is down or reconnecting, so waiting
   * for the command inline blocks the main thread until the system raises an ANR. Nothing here has
   * a result the caller needs, so the returned future completes right away and the command travels
   * on its own.
   */
  private fun dispatch(block: suspend () -> Unit): ListenableFuture<*> {
    scope.launch(dispatchers.network) { block() }
    return immediateVoidFuture()
  }

  private fun getPlaybackState(state: PlayerState): Int = when (state) {
    PlayerState.Playing -> STATE_READY
    PlayerState.Paused -> STATE_READY
    PlayerState.Undefined -> STATE_ENDED
    else -> STATE_IDLE
  }

  // Media3 calls this on the main thread and often, so it reads the state flows directly rather
  // than collecting them. Every value is already in memory; none of this touches the network.
  override fun getState(): State {
    val statusModel = appState.playerStatus.value
    val position = appState.playingPosition.value.orEmpty()
    reportedPosition = position
    val playingTrack = appState.playingTrack.value.orEmpty().toPlayingTrack()
    val isStream = position.isStream

    val commandsBuilder = Player.Commands
      .Builder()
      .add(COMMAND_PLAY_PAUSE)
      .add(COMMAND_STOP)
      .add(COMMAND_PREPARE)
      .add(COMMAND_SET_MEDIA_ITEM)
      .add(COMMAND_GET_CURRENT_MEDIA_ITEM)
      .add(COMMAND_RELEASE)
      .add(COMMAND_SET_SHUFFLE_MODE)
      .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
      .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
      .add(COMMAND_SEEK_TO_NEXT)
      .add(COMMAND_SEEK_TO_PREVIOUS)
      .add(COMMAND_GET_CURRENT_MEDIA_ITEM)
      .add(COMMAND_GET_METADATA)
      .add(COMMAND_GET_TIMELINE)
      .add(COMMAND_GET_DEVICE_VOLUME)
      .add(COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)
      .add(COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)

    // Only add seek commands for non-stream content
    if (!isStream) {
      commandsBuilder
        .add(COMMAND_SEEK_BACK)
        .add(COMMAND_SEEK_FORWARD)
        .add(COMMAND_SEEK_TO_DEFAULT_POSITION)
        .add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
    }

    val commands = commandsBuilder.build()

    val item = playingTrack.toMediaItem()
    val durationMs = if (isStream) {
      position.current.coerceAtLeast(MIN_STREAM_DURATION_MS)
    } else {
      position.total
    }
    val durationUs = durationMs.toDuration(DurationUnit.MILLISECONDS).inWholeMicroseconds
    val mediaItem = MediaItemData
      .Builder(0)
      .setMediaItem(item)
      .setMediaMetadata(item.mediaMetadata)
      .setIsSeekable(!isStream)
      .setDurationUs(durationUs)
      .build()

    val previous = MediaItemData.Builder("previous-track").build()
    val next = MediaItemData.Builder("next-track").build()

    val playlist = listOf(previous, mediaItem, next)

    return State
      .Builder()
      .setAvailableCommands(commands)
      .setAudioAttributes(AudioAttributes.DEFAULT)
      .setPlaybackState(getPlaybackState(statusModel.state))
      .setShuffleModeEnabled(statusModel.shuffle === ShuffleMode.Shuffle)
      .setPlayWhenReady(
        statusModel.state == PlayerState.Playing,
        PLAY_WHEN_READY_CHANGE_REASON_REMOTE
      )
      .setPlaylist(playlist)
      .setPlaylistMetadata(
        MediaMetadata
          .Builder()
          .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
          .setTitle(playlistTitle)
          .build()
      ).setCurrentMediaItemIndex(1)
      .setContentPositionMs(position.current)
      .setIsDeviceMuted(statusModel.mute)
      .setDeviceVolume(statusModel.volume)
      .setDeviceInfo(
        DeviceInfo
          .Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
          .setMinVolume(MIN_VOLUME)
          .setMaxVolume(MAX_VOLUME)
          .build()
      ).build()
  }

  override fun getPlaceholderMediaItemData(mediaItem: MediaItem): MediaItemData {
    val metadata =
      MediaMetadata
        .Builder()
        .setDisplayTitle("2")
        .setSubtitle("2")
        .setDescription("2")
        .build()
    return MediaItemData
      .Builder(0)
      .setMediaItem(mediaItem)
      .setMediaMetadata(metadata)
      .build()
  }

  override fun handlePrepare(): ListenableFuture<*> = immediateVoidFuture()

  override fun handleRelease(): ListenableFuture<*> = immediateVoidFuture()

  @SuppressLint("SwitchIntDef")
  override fun handleSeek(
    mediaItemIndex: Int,
    positionMs: Long,
    seekCommand: Int
  ): ListenableFuture<*> {
    Timber.d("received seek command: $seekCommand item: $mediaItemIndex at $positionMs")
    return dispatch {
      when (seekCommand) {
        COMMAND_SEEK_TO_PREVIOUS,
        COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
        -> userActionUseCase.previous()

        COMMAND_SEEK_TO_NEXT,
        COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
        -> userActionUseCase.next()

        // Only a real seek carries a position. Skipping asks for the next track's default
        // position, which is MusicBee's to decide: forcing zero here would send a second command
        // for every skip and overwrite a resume position the player was holding.
        else -> {
          val to =
            when (positionMs) {
              C.TIME_UNSET -> 0L
              else -> positionMs
            }

          seekRequests.tryEmit(to)
        }
      }
    }
  }

  override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
    Timber.d("received play when ready: $playWhenReady")
    return dispatch {
      if (playWhenReady) {
        userActionUseCase.play()
      } else {
        userActionUseCase.pause()
      }
    }
  }

  override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
    Timber.d("received shuffle mode enabled: $shuffleModeEnabled")
    return dispatch {
      val mode =
        if (shuffleModeEnabled) {
          ShuffleMode.OFF
        } else {
          ShuffleMode.SHUFFLE
        }
      userActionUseCase.perform(UserAction(Protocol.PlayerShuffle, mode))
    }
  }

  override fun handleStop(): ListenableFuture<*> = dispatch {
    userActionUseCase.perform(UserAction(Protocol.PlayerStop, true))
  }

  override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
    Timber.d("received device volume: $deviceVolume")
    volumeModifyUseCase.setVolume(deviceVolume)
    return immediateVoidFuture()
  }

  override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
    Timber.d("received increase device volume")
    volumeModifyUseCase.tryIncrease()
    return immediateVoidFuture()
  }

  override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
    Timber.d("received decrease device volume")
    volumeModifyUseCase.tryDecrease()
    return immediateVoidFuture()
  }

  override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> {
    Timber.d("received device muted: $muted")
    volumeModifyUseCase.setMute(muted)
    return immediateVoidFuture()
  }

  override fun handleSetMediaItems(
    mediaItems: List<MediaItem>,
    startIndex: Int,
    startPositionMs: Long
  ): ListenableFuture<*> {
    Timber.d("received media items: $mediaItems")
    return immediateVoidFuture()
  }

  companion object {
    private const val MIN_VOLUME = 0
    private const val MAX_VOLUME = 100

    /**
     * How far the app's position may wander from the session's own extrapolation before the
     * session is corrected. The app advances its position on a one-second ticker, which lags real
     * time by a few milliseconds a step; a seek or a correction from the plugin moves it by more.
     */
    internal const val POSITION_DRIFT_TOLERANCE_MS = 2_000L

    /**
     * A stream reports no duration, so the session is given one no longer than the position and
     * the progress bar shows full. The session is no longer refreshed every second (#385), so the
     * duration stays at whatever the position was at the last refresh; the floor keeps a stream
     * that was refreshed at position zero from reporting a zero duration, which hides the bar.
     */
    private const val MIN_STREAM_DURATION_MS = 1L

    /**
     * True when this position is news to the session rather than the ticker catching up with what
     * it already extrapolates: a new duration, a seek, or a correction from the plugin.
     *
     * Media3 does not stop its extrapolation at the end of a track while the ticker does, so the
     * comparison caps it at the duration. Otherwise every tick after the end would count as drift
     * until the next track arrives.
     *
     * [SimpleBasePlayer] extrapolates a ready, playing position on its own, and so does the system
     * from the session's playback state. Invalidating on every ticker step re-posted the session
     * and the notification once a second for nothing (#385).
     */
    internal fun PlayingPosition.departsFrom(
      reported: PlayingPosition,
      extrapolatedMs: Long,
      playing: Boolean
    ): Boolean {
      if (total != reported.total) return true
      val expectedMs = if (isStream) extrapolatedMs else extrapolatedMs.coerceAtMost(total)
      val drift = abs(current - expectedMs)
      return if (playing) drift > POSITION_DRIFT_TOLERANCE_MS else drift > 0
    }

    // 20 updates a second: fast enough that a drag still looks live, slow enough that a gesture
    // costs a handful of messages instead of a couple of hundred.
    private const val THROTTLE_MS = 50L
    private const val REQUEST_BUFFER = 8
  }
}
