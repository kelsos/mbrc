package com.kelsos.mbrc.service.mediasession

import android.app.Application
import android.app.NotificationManager
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.kelsos.mbrc.core.common.state.AppState
import com.kelsos.mbrc.core.common.state.BasicTrackInfo
import com.kelsos.mbrc.core.common.state.PlayerState
import com.kelsos.mbrc.core.common.state.PlayingPosition
import com.kelsos.mbrc.core.common.test.testDispatchers
import com.kelsos.mbrc.core.networking.protocol.usecases.UserActionUseCase
import com.kelsos.mbrc.core.networking.protocol.usecases.VolumeModifyUseCase
import com.kelsos.mbrc.core.platform.mediasession.NotificationData
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Track updates are posted from [MediaSessionManager.scope], which runs on a real background
 * dispatcher, so those assertions wait on [built] rather than on a test scheduler. State and
 * connection updates post on the calling thread and can be asserted straight away. The
 * session manager itself keeps the standard test dispatchers: its collectors must stay parked, or
 * they would touch Media3 off the main thread.
 *
 * No `coroutineTestTimeout()` rule here: it would move the test off the SDK main thread, and Media3
 * rejects session creation from anywhere else.
 */
@RunWith(AndroidJUnit4::class)
class AppNotificationManagerImplTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val notificationManager = mockk<NotificationManager>(relaxed = true)
  private val notificationBuilder = mockk<NotificationBuilder>()
  private val built = LinkedBlockingQueue<NotificationData>()
  private val placeholders = LinkedBlockingQueue<Unit>()

  private lateinit var sessionManager: MediaSessionManager
  private lateinit var manager: AppNotificationManagerImpl

  @Before
  fun setUp() {
    every { notificationBuilder.createBuilder(any(), any()) } answers {
      built.put(firstArg())
      NotificationCompat.Builder(context, AppNotificationManager.CHANNEL_ID)
    }
    every { notificationBuilder.createPlaceholderBuilder() } answers {
      placeholders.put(Unit)
      NotificationCompat.Builder(context, AppNotificationManager.CHANNEL_ID)
    }

    sessionManager = MediaSessionManager(
      context = context,
      userActionUseCase = mockk<UserActionUseCase>(relaxed = true),
      volumeModifyUseCase = mockk<VolumeModifyUseCase>(relaxed = true),
      appState = AppState(),
      dispatchers = testDispatchers
    )
    manager = AppNotificationManagerImpl(
      context = context,
      notificationManager = notificationManager,
      notificationBuilder = notificationBuilder,
      mediaSessionManager = sessionManager
    )
  }

  @After
  fun tearDown() {
    sessionManager.destroy()
  }

  @Test
  fun `the session channel exists once the manager is constructed`() {
    val channel = NotificationManagerCompat
      .from(context)
      .getNotificationChannel(AppNotificationManager.CHANNEL_ID)

    assertThat(channel).isNotNull()
  }

  @Test
  fun `initialize starts the media session`() {
    manager.initialize()

    assertThat(sessionManager.mediaSession).isNotNull()
  }

  @Test
  fun `destroy tears the media session down`() {
    manager.initialize()

    manager.destroy()

    assertThat(sessionManager.mediaSession).isNull()
  }

  @Test
  fun `cancel removes the media notification by default`() {
    manager.cancel()

    verify { notificationManager.cancel(AppNotificationManager.MEDIA_SESSION_NOTIFICATION_ID) }
  }

  @Test
  fun `cancel removes the requested notification`() {
    manager.cancel(42)

    verify { notificationManager.cancel(42) }
  }

  @Test
  fun `connecting posts a notification`() {
    manager.initialize()

    manager.connectionStateChanged(connected = true)

    assertThat(built).hasSize(1)
    verify { notificationManager.notify(MEDIA_NOTIFICATION_ID, any()) }
  }

  @Test
  fun `connecting without a session posts nothing`() {
    manager.connectionStateChanged(connected = true)

    assertWithMessage("there is no session to attach the notification to")
      .that(built)
      .isEmpty()
    verify(exactly = 0) { notificationManager.notify(any(), any()) }
  }

  @Test
  fun `disconnecting replaces the notification with a placeholder`() {
    manager.initialize()

    manager.connectionStateChanged(connected = false)

    assertThat(placeholders).hasSize(1)
    verify { notificationManager.notify(MEDIA_NOTIFICATION_ID, any()) }
  }

  @Test
  fun `disconnecting drops the track that was showing`() {
    manager.initialize()
    manager.updatePlayingTrack(track(title = "Tarkus"))
    awaitBuilt()

    manager.connectionStateChanged(connected = false)
    manager.connectionStateChanged(connected = true)

    assertWithMessage("stale track data survived the disconnect")
      .that(awaitBuilt().track.title)
      .isEmpty()
  }

  @Test
  fun `a playing track is carried into the notification`() {
    manager.initialize()

    manager.updatePlayingTrack(track(title = "Tarkus", artist = "Emerson, Lake & Palmer"))

    val data = awaitBuilt()
    assertThat(data.track.title).isEqualTo("Tarkus")
    assertThat(data.track.artist).isEqualTo("Emerson, Lake & Palmer")
  }

  @Test
  fun `a track without a cover url is posted without a bitmap`() {
    manager.initialize()

    manager.updatePlayingTrack(track(title = "Tarkus"))

    assertThat(awaitBuilt().cover).isNull()
  }

  private fun coverFile(width: Int, height: Int): File {
    val file = File.createTempFile("art", ".png", context.cacheDir)
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return file
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `large artwork is sampled before being posted to the notification`() {
    manager.initialize()
    val cover = coverFile(1024, 2048)
    manager.updatePlayingTrack(track(title = "Tarkus", coverUrl = cover.toUri().toString()))

    val data = awaitBuilt()
    val bitmap = checkNotNull(data.cover)
    assertThat(bitmap.width).isEqualTo(256)
    assertThat(bitmap.height).isEqualTo(512)
    assertThat(data.track.title).isEqualTo("Tarkus")
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `notification artwork is sampled only above the size limit`() {
    for (width in listOf(511, 512, 513)) {
      val cover = checkNotNull(decodeNotificationCover(coverFile(width, 10).path))
      if (width <= 512) {
        assertThat(cover.width).isEqualTo(width)
      } else {
        assertThat(cover.width).isAtMost(512)
      }
    }
    assertThat(decodeNotificationCover(File(context.cacheDir, "missing").path)).isNull()
  }

  @Test
  fun `the player state is carried into the notification`() {
    manager.initialize()

    manager.updateState(PlayerState.Playing, PlayingPosition(current = 1_000, total = 200_000))

    val data = awaitBuilt()
    assertThat(data.playerState).isEqualTo(PlayerState.Playing)
    assertThat(data.isStream).isFalse()
  }

  @Test
  fun `a stream is marked as one in the notification`() {
    manager.initialize()

    manager.updateState(PlayerState.Playing, PlayingPosition(current = 65_000, total = -1))

    assertThat(awaitBuilt().isStream).isTrue()
  }

  @Test
  fun `a state update that changes nothing is not posted again`() {
    manager.initialize()
    manager.updateState(PlayerState.Playing, PlayingPosition(current = 1_000, total = 200_000))

    manager.updateState(PlayerState.Playing, PlayingPosition(current = 2_000, total = 200_000))

    assertWithMessage("the position is not on the notification, so a tick must not re-post it")
      .that(built)
      .hasSize(1)
    verify(exactly = 1) { notificationManager.notify(MEDIA_NOTIFICATION_ID, any()) }
  }

  @Test
  fun `state updates are posted in the order they were made`() {
    manager.initialize()

    manager.updateState(PlayerState.Playing, PlayingPosition())
    manager.updateState(PlayerState.Paused, PlayingPosition())

    assertWithMessage("a pause overtaken by the play before it would leave the wrong button up")
      .that(built.map { it.playerState })
      .containsExactly(PlayerState.Playing, PlayerState.Paused)
      .inOrder()
  }

  @Test
  fun `a reconnect posts the notification even when its content is unchanged`() {
    manager.initialize()
    manager.connectionStateChanged(connected = true)
    awaitBuilt()

    manager.connectionStateChanged(connected = false)
    manager.updateState(PlayerState.Stopped, PlayingPosition())

    assertWithMessage("the placeholder replaced it, so the same content must go up again")
      .that(awaitBuilt().playerState)
      .isEqualTo(PlayerState.Stopped)
  }

  @Test
  fun `a state update keeps the track that was already showing`() {
    manager.initialize()
    manager.updatePlayingTrack(track(title = "Tarkus"))
    awaitBuilt()

    manager.updateState(PlayerState.Paused, PlayingPosition())

    assertThat(awaitBuilt().track.title).isEqualTo("Tarkus")
  }

  @Test
  fun `the placeholder notification is built on demand`() {
    manager.createPlaceholder()

    assertThat(placeholders).hasSize(1)
    verify(exactly = 0) { notificationManager.notify(any(), any()) }
  }

  private fun awaitBuilt(): NotificationData =
    requireNotNull(built.poll(AWAIT_SECONDS, TimeUnit.SECONDS)) { "no notification was built" }

  private fun track(title: String, artist: String = "", coverUrl: String = "") =
    BasicTrackInfo(artist = artist, title = title, coverUrl = coverUrl)

  private companion object {
    const val AWAIT_SECONDS = 5L
    const val MEDIA_NOTIFICATION_ID = AppNotificationManager.MEDIA_SESSION_NOTIFICATION_ID
  }
}
