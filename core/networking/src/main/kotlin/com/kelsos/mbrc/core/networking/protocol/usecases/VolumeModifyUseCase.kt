package com.kelsos.mbrc.core.networking.protocol.usecases

import com.kelsos.mbrc.core.common.settings.VolumeSettings
import com.kelsos.mbrc.core.common.state.AppStateFlow
import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.kelsos.mbrc.core.networking.client.MessageQueue
import com.kelsos.mbrc.core.networking.client.SocketMessage
import com.kelsos.mbrc.core.networking.protocol.base.Protocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

interface VolumeModifyUseCase {
  suspend fun reduceVolume()

  fun tryIncrease()

  fun tryDecrease()

  fun setVolume(volume: Int)

  /** A null value toggles mute on the desktop. */
  fun setMute(muted: Boolean? = null)
}

class VolumeModifyUseCaseImpl(
  private val appState: AppStateFlow,
  private val queue: MessageQueue,
  private val settings: VolumeSettings,
  dispatchers: AppCoroutineDispatchers
) : VolumeModifyUseCase {
  private val scope = CoroutineScope(SupervisorJob() + dispatchers.network)
  private val lock = Mutex()
  private var sliderTarget: Int? = null
  private var sliderJob: Job? = null
  private var mutedAtInput = false
  private val pending = ArrayDeque<Int>()
  private var lastReported = 0
  private var expiry: Job? = null
  private var awaitingMute = false
  private var wasMuted = false
  private var unmuteTarget = MIN_VOLUME

  // Enter the FIFO mutex in input order, before switching dispatchers.
  private fun submit(action: suspend () -> Unit) {
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
      lock.withLock {
        yield()
        action()
      }
    }
  }

  override fun tryIncrease() {
    submit { adjust(1) }
  }

  override fun tryDecrease() {
    submit { adjust(-1) }
  }

  override fun setVolume(volume: Int) {
    submit {
      sliderTarget = volume.coerceIn(MIN_VOLUME, MAX_VOLUME)
      mutedAtInput = reportedStatus().mute
      if (sliderJob == null) {
        sliderJob = scope.launch {
          delay(SLIDER_INTERVAL_MS)
          lock.withLock {
            sliderJob = null
            val target = takeSliderTarget()
            if (target != null) send(target)
          }
        }
      }
    }
  }

  private fun takeSliderTarget(): Int? {
    val target = sliderTarget
    sliderTarget = null
    return target.takeIf { mutedAtInput || !reportedStatus().mute }
  }

  override fun setMute(muted: Boolean?) {
    submit {
      sliderTarget = null
      pending.clear()
      unmuteTarget = MIN_VOLUME
      awaitingMute = muted ?: !reportedStatus().mute
      queue.queue(SocketMessage.create(Protocol.PlayerMute, muted ?: Protocol.TOGGLE))
      scheduleExpiry()
    }
  }

  private fun reportedStatus() = appState.playerStatus.value.also { status ->
    if (status.mute != wasMuted) {
      wasMuted = status.mute
      if (status.mute) pending.clear()
      unmuteTarget = MIN_VOLUME
      awaitingMute = false
    }
  }

  private suspend fun adjust(direction: Int) {
    val step = settings.volumeStepFlow.first().points
    val status = reportedStatus()
    val slider = takeSliderTarget()
    val current = if (status.mute || awaitingMute) {
      if (direction < 0) return
      unmuteTarget
    } else {
      slider ?: currentVolume(status.volume)
    }
    val target = (current + direction * step).coerceIn(MIN_VOLUME, MAX_VOLUME)
    send(target)
    if (status.mute) unmuteTarget = target
  }

  override suspend fun reduceVolume() {
    lock.withLock {
      val status = reportedStatus()
      val slider = takeSliderTarget()
      if (status.mute || awaitingMute) return
      val volume = slider ?: currentVolume(status.volume)
      if (volume > 0 || slider != null) send((volume * VOLUME_PERCENTAGE).toInt())
    }
  }

  // A reply may acknowledge an earlier press while newer targets are still in flight.
  private fun currentVolume(reported: Int): Int {
    if (lastReported != reported) {
      lastReported = reported
      val index = pending.indexOf(reported)
      if (index < 0) pending.clear() else repeat(index + 1) { pending.removeFirst() }
    }
    return pending.lastOrNull() ?: reported
  }

  private suspend fun send(volume: Int) {
    currentVolume(appState.playerStatus.value.volume)
    queue.queue(SocketMessage.create(Protocol.PlayerVolume, volume))
    awaitingMute = false
    if (pending.lastOrNull() != volume) {
      if (pending.size == MAX_PENDING_REPLIES) pending.removeFirst()
      pending.addLast(volume)
    }
    scheduleExpiry()
  }

  private fun scheduleExpiry() {
    expiry?.cancel()
    expiry = scope.launch {
      withTimeoutOrNull(REPLY_TIMEOUT_MS) {
        appState.playerStatus.collect {
          lock.withLock { reportedStatus() }
        }
      }
      lock.withLock {
        pending.clear()
        unmuteTarget = MIN_VOLUME
        awaitingMute = false
      }
    }
  }

  private companion object {
    const val MIN_VOLUME = 0
    const val MAX_VOLUME = 100
    const val VOLUME_PERCENTAGE = 0.2
    const val SLIDER_INTERVAL_MS = 50L
    const val MAX_PENDING_REPLIES = 64
    const val REPLY_TIMEOUT_MS = 1_000L
  }
}
