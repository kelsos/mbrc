package com.kelsos.mbrc.core.networking.protocol

import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.core.common.settings.VolumeSettings
import com.kelsos.mbrc.core.common.settings.VolumeStep
import com.kelsos.mbrc.core.common.state.AppStateFlow
import com.kelsos.mbrc.core.common.state.PlayerStatusModel
import com.kelsos.mbrc.core.common.test.coroutineTestTimeout
import com.kelsos.mbrc.core.common.test.testDispatcher
import com.kelsos.mbrc.core.common.test.testDispatchers
import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.kelsos.mbrc.core.networking.client.MessageQueue
import com.kelsos.mbrc.core.networking.client.SocketMessage
import com.kelsos.mbrc.core.networking.protocol.base.Protocol
import com.kelsos.mbrc.core.networking.protocol.usecases.VolumeModifyUseCaseImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

class VolumeModifyUseCaseImplTest {
  @get:Rule
  val timeout: Timeout = coroutineTestTimeout()

  private lateinit var appStateFlow: AppStateFlow
  private lateinit var messageQueue: MessageQueue
  private lateinit var volumeModifyUseCase: VolumeModifyUseCaseImpl

  private val steps = MutableStateFlow(VolumeStep.Default)
  private val settings = object : VolumeSettings {
    override val volumeStepFlow = steps
  }
  private val playerStatusFlow = MutableStateFlow(PlayerStatusModel())

  @Before
  fun setUp() {
    appStateFlow = mockk()
    messageQueue = mockk(relaxed = true)
    every { appStateFlow.playerStatus } returns playerStatusFlow
    volumeModifyUseCase = VolumeModifyUseCaseImpl(
      appStateFlow,
      messageQueue,
      settings,
      testDispatchers
    )
  }

  @Test
  fun `buttons apply exact steps without snapping`() = runTest(testDispatcher) {
    val sent = mutableListOf<SocketMessage>()
    coEvery { messageQueue.queue(capture(sent)) } returns Unit
    for (step in VolumeStep.entries) {
      steps.value = step
      for (current in 0..100) {
        playerStatusFlow.value = PlayerStatusModel(volume = current)
        VolumeModifyUseCaseImpl(appStateFlow, messageQueue, settings, testDispatchers).tryIncrease()
        VolumeModifyUseCaseImpl(appStateFlow, messageQueue, settings, testDispatchers).tryDecrease()
        runCurrent()
        assertThat(sent.map { it.data }).containsExactly(
          minOf(100, current + step.points),
          maxOf(0, current - step.points)
        ).inOrder()
        assertThat(sent.map { it.context }.distinct()).containsExactly(Protocol.PLAYER_VOLUME)
        sent.clear()
      }
    }
  }

  @Test
  fun `button changes use the latest desktop volume and setting`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 35)
    volumeModifyUseCase.tryIncrease()
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 47)
    steps.value = VolumeStep.One
    volumeModifyUseCase.tryDecrease()
    runCurrent()

    val sent = mutableListOf<SocketMessage>()
    coVerify(exactly = 2) { messageQueue.queue(capture(sent)) }
    assertThat(sent.map { it.data }).containsExactly(40, 46).inOrder()
  }

  @Test
  fun `rapid presses accumulate through delayed desktop replies`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 40)
    volumeModifyUseCase.tryIncrease()
    volumeModifyUseCase.tryIncrease()
    volumeModifyUseCase.tryDecrease()
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 50)
    volumeModifyUseCase.tryIncrease()
    runCurrent()
    assertSent(45, 50, 45, 50)
  }

  @Test
  fun `unconfirmed adjustments expire after one second`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 40)
    volumeModifyUseCase.tryIncrease()
    advanceTimeBy(999)
    volumeModifyUseCase.tryIncrease()
    advanceTimeBy(1000)
    runCurrent()
    volumeModifyUseCase.tryIncrease()
    advanceTimeBy(1001)
    volumeModifyUseCase.tryIncrease()
    runCurrent()
    assertSent(45, 50, 45, 45)
  }

  @Test
  fun `slider keeps the latest absolute target and allows repeats`() = runTest(testDispatcher) {
    volumeModifyUseCase.setVolume(43)
    volumeModifyUseCase.setVolume(37)
    advanceTimeBy(49)
    coVerify(exactly = 0) { messageQueue.queue(any()) }
    advanceTimeBy(1)
    runCurrent()
    assertSent(37)
    playerStatusFlow.value = PlayerStatusModel(volume = 60)
    volumeModifyUseCase.setVolume(37)
    advanceTimeBy(51)
    assertSent(37, 37)
  }

  @Test
  fun `buttons and reduction consume pending slider targets`() = runTest(testDispatcher) {
    volumeModifyUseCase.setVolume(37)
    volumeModifyUseCase.tryIncrease()
    runCurrent()
    volumeModifyUseCase.setVolume(50)
    runCurrent()
    volumeModifyUseCase.reduceVolume()
    advanceUntilIdle()
    assertSent(42, 10)
  }

  @Test
  fun `mute supersedes a drag and protects against volume down before acknowledgement`() =
    runTest(testDispatcher) {
      playerStatusFlow.value = PlayerStatusModel(volume = 90)
      volumeModifyUseCase.setVolume(85)
      volumeModifyUseCase.setMute()
      volumeModifyUseCase.tryDecrease()
      advanceUntilIdle()
      val sent = slot<SocketMessage>()
      coVerify(exactly = 1) { messageQueue.queue(capture(sent)) }
      assertThat(sent.captured.context).isEqualTo(Protocol.PlayerMute.context)
      assertThat(sent.captured.data).isEqualTo(Protocol.TOGGLE)
    }

  @Test
  fun `muted down stays silent and up starts from zero`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 90, mute = true)
    steps.value = VolumeStep.Two
    volumeModifyUseCase.tryDecrease()
    volumeModifyUseCase.tryIncrease()
    advanceUntilIdle()
    assertSent(2)
  }

  @Test
  fun `a desktop mute during a drag cancels the unsent target`() = runTest(testDispatcher) {
    volumeModifyUseCase.setVolume(85)
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 90, mute = true)
    advanceUntilIdle()
    coVerify(exactly = 0) { messageQueue.queue(any()) }
  }

  @Test
  fun `absolute requests clamp to the plugin range`() = runTest(testDispatcher) {
    for (target in listOf(-1, 0, 1, 99, 100, 101)) {
      volumeModifyUseCase.setVolume(target)
      advanceTimeBy(51)
    }
    assertSent(0, 0, 1, 99, 100, 100)
  }

  @Test
  fun `first reply to a repeated target preserves later commands`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 40)
    volumeModifyUseCase.tryIncrease()
    volumeModifyUseCase.tryIncrease()
    volumeModifyUseCase.tryDecrease()
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 45)
    volumeModifyUseCase.tryDecrease()
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 50)
    volumeModifyUseCase.tryIncrease()
    runCurrent()
    assertSent(45, 50, 45, 40, 45)
  }

  @Test
  fun `expired history uses the reported volume`() = runTest(testDispatcher) {
    steps.value = VolumeStep.One
    for (count in 63..65) {
      val control = VolumeModifyUseCaseImpl(appStateFlow, messageQueue, settings, testDispatchers)
      playerStatusFlow.value = PlayerStatusModel(volume = 0)
      repeat(count) { control.tryIncrease() }
      runCurrent()
      playerStatusFlow.value = PlayerStatusModel(volume = 1)
      control.tryIncrease()
      runCurrent()
      val sent = mutableListOf<SocketMessage>()
      coVerify { messageQueue.queue(capture(sent)) }
      assertThat(sent.last().data).isEqualTo(if (count > 64) 2 else count + 1)
    }
  }

  @Test
  fun `muted presses accumulate from zero`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 90, mute = true)
    volumeModifyUseCase.tryIncrease()
    volumeModifyUseCase.tryIncrease()
    advanceUntilIdle()
    assertSent(5, 10)
  }

  @Test
  fun `desktop mute cancels slider and down`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 90)
    volumeModifyUseCase.setVolume(85)
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 90, mute = true)
    volumeModifyUseCase.tryDecrease()
    advanceUntilIdle()
    coVerify(exactly = 0) { messageQueue.queue(any()) }
  }

  @Test
  fun `desktop mute invalidates unconfirmed targets`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 20)
    volumeModifyUseCase.setVolume(85)
    advanceTimeBy(60)
    playerStatusFlow.value = PlayerStatusModel(volume = 20, mute = true)
    volumeModifyUseCase.tryDecrease()
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 20, mute = false)
    volumeModifyUseCase.tryIncrease()
    advanceUntilIdle()
    assertSent(85, 25)
  }

  @Test
  fun `a desktop mute cycle between commands clears stale volume`() = runTest(testDispatcher) {
    playerStatusFlow.value = PlayerStatusModel(volume = 20)
    volumeModifyUseCase.setVolume(85)
    advanceTimeBy(60)
    playerStatusFlow.value = PlayerStatusModel(volume = 20, mute = true)
    runCurrent()
    playerStatusFlow.value = PlayerStatusModel(volume = 20)
    volumeModifyUseCase.tryIncrease()
    advanceUntilIdle()
    assertSent(85, 25)
  }

  private fun assertSent(vararg volumes: Int) {
    val sent = mutableListOf<SocketMessage>()
    coVerify(exactly = volumes.size) { messageQueue.queue(capture(sent)) }
    assertThat(sent.map { it.data }).containsExactlyElementsIn(volumes.toList()).inOrder()
    assertThat(sent.map { it.context }.distinct()).containsExactly(Protocol.PLAYER_VOLUME)
  }

  // ==================== reduceVolume() tests ====================

  @Test
  fun `reduceVolume should reduce to 20 percent`() = runTest {
    // Given
    playerStatusFlow.value = PlayerStatusModel(volume = 100, mute = false)

    // When
    volumeModifyUseCase.reduceVolume()

    // Then
    val slot = slot<SocketMessage>()
    coVerify { messageQueue.queue(capture(slot)) }
    assertThat(slot.captured.data).isEqualTo(20)
  }

  @Test
  fun `reduceVolume should reduce 50 to 10`() = runTest {
    // Given
    playerStatusFlow.value = PlayerStatusModel(volume = 50, mute = false)

    // When
    volumeModifyUseCase.reduceVolume()

    // Then
    val slot = slot<SocketMessage>()
    coVerify { messageQueue.queue(capture(slot)) }
    assertThat(slot.captured.data).isEqualTo(10)
  }

  @Test
  fun `reduceVolume should not send message when muted`() = runTest {
    // Given
    playerStatusFlow.value = PlayerStatusModel(volume = 50, mute = true)

    // When
    volumeModifyUseCase.reduceVolume()

    // Then
    coVerify(exactly = 0) { messageQueue.queue(any()) }
  }

  @Test
  fun `reduceVolume should not send message when volume is zero`() = runTest {
    // Given
    playerStatusFlow.value = PlayerStatusModel(volume = 0, mute = false)

    // When
    volumeModifyUseCase.reduceVolume()

    // Then
    coVerify(exactly = 0) { messageQueue.queue(any()) }
  }

  // ==================== fire-and-forget tests ====================

  @Test
  fun `tryIncrease should queue the same volume increase does`() = runTest(testDispatcher) {
    // Given
    playerStatusFlow.value = PlayerStatusModel(volume = 20)

    // When
    volumeModifyUseCase.tryIncrease()
    advanceUntilIdle()

    // Then
    val slot = slot<SocketMessage>()
    coVerify { messageQueue.queue(capture(slot)) }
    assertThat(slot.captured.data).isEqualTo(25)
  }

  @Test
  fun `tryDecrease should queue the same volume decrease does`() = runTest(testDispatcher) {
    // Given
    playerStatusFlow.value = PlayerStatusModel(volume = 20)

    // When
    volumeModifyUseCase.tryDecrease()
    advanceUntilIdle()

    // Then
    val slot = slot<SocketMessage>()
    coVerify { messageQueue.queue(capture(slot)) }
    assertThat(slot.captured.data).isEqualTo(15)
  }

  @Test
  fun `tryIncrease should return while the queue is still parked`() = runTest {
    // The queue suspends until something drains it, which is the state the app is in whenever the
    // connection is down. A caller on the main thread must not wait for that. Running the work on
    // an unconfined dispatcher means it starts inline and reaches the suspension point before
    // tryIncrease returns, so if it were awaiting the send this test would never finish.
    val dispatchers = object : AppCoroutineDispatchers {
      override val main: CoroutineDispatcher = UnconfinedTestDispatcher()
      override val default: CoroutineDispatcher get() = io
      override val io: CoroutineDispatcher = UnconfinedTestDispatcher()
      override val database: CoroutineDispatcher = UnconfinedTestDispatcher()
      override val network: CoroutineDispatcher = UnconfinedTestDispatcher()
    }
    val neverDrained = mockk<MessageQueue>()
    coEvery { neverDrained.queue(any()) } coAnswers { awaitCancellation() }
    playerStatusFlow.value = PlayerStatusModel(volume = 20)
    val useCase = VolumeModifyUseCaseImpl(appStateFlow, neverDrained, settings, dispatchers)

    // When
    useCase.tryIncrease()

    // Then reaching this line at all is the assertion: the send is in flight, not awaited.
    coVerify { neverDrained.queue(any()) }
  }
}
