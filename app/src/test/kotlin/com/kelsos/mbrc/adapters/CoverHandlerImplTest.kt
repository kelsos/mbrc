package com.kelsos.mbrc.adapters

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.core.common.state.AppState
import com.kelsos.mbrc.core.common.state.BasicTrackInfo
import com.kelsos.mbrc.core.common.test.testDispatcher
import com.kelsos.mbrc.core.common.test.testDispatchers
import com.kelsos.mbrc.core.networking.api.PlaybackApi
import com.kelsos.mbrc.core.networking.protocol.payloads.CoverPayload
import io.mockk.coEvery
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverHandlerImplTest {
  private val playbackApi: PlaybackApi = mockk()
  private lateinit var app: Application

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
    app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private val state = AppState()

  private fun handler() = CoverHandlerImpl(app, state, playbackApi, testDispatchers)

  private fun encodedCover(
    width: Int = 2,
    height: Int = 2,
    format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG
  ): String {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val stream = ByteArrayOutputStream()
    bitmap.compress(format, 100, stream)
    return Base64.encodeToString(stream.toByteArray(), Base64.DEFAULT)
  }

  private fun storedCovers(): List<File> =
    File(app.filesDir, CoverHandlerImpl.COVER_DIR).listFiles().orEmpty().toList()

  @Test
  fun `a cover is stored and its uri returned`() = runTest(testDispatcher) {
    val encoded = encodedCover()
    coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, encoded)

    val uri = handler().fetchAndStoreCover()

    assertThat(uri).startsWith("file://")
    assertThat(storedCovers()).hasSize(1)
    val file = storedCovers().single()
    assertThat(uri).isEqualTo(Uri.fromFile(file).toString())
    assertThat(file.readBytes()).isEqualTo(Base64.decode(encoded, Base64.DEFAULT))
  }

  @Test
  fun `the stored cover is named after its content so the same cover is reused`() =
    runTest(testDispatcher) {
      val cover = encodedCover()
      coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, cover)
      val handler = handler()

      val first = handler.fetchAndStoreCover()
      val second = handler.fetchAndStoreCover()

      assertThat(second).isEqualTo(first)
      assertThat(storedCovers()).hasSize(1)
    }

  @Test
  fun `a payload carrying no cover yields no uri`() = runTest(testDispatcher) {
    coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, null)

    val uri = handler().fetchAndStoreCover()

    assertThat(uri).isEmpty()
    assertThat(storedCovers()).isEmpty()
  }

  @Test
  fun `a failing request yields no uri instead of throwing`() = runTest(testDispatcher) {
    coEvery { playbackApi.getCover() } throws IOException("socket closed")

    val uri = handler().fetchAndStoreCover()

    assertThat(uri).isEmpty()
  }

  @Test
  fun `clearing covers leaves the cover directory empty`() = runTest(testDispatcher) {
    val handler = handler()
    val coverDir = File(app.filesDir, CoverHandlerImpl.COVER_DIR).apply { mkdirs() }
    File(coverDir, "stale-1").writeText("stale")
    File(coverDir, "stale-2").writeText("stale")

    handler.clearCovers()

    assertThat(coverDir.listFiles().orEmpty()).isEmpty()
  }

  @Test
  fun `invalid image bytes do not produce a cover URI`() = runTest(testDispatcher) {
    val invalid = Base64.encodeToString("invalid".toByteArray(), Base64.DEFAULT)
    coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, invalid)

    assertThat(handler().fetchAndStoreCover()).isEmpty()
    assertThat(storedCovers()).isEmpty()
  }

  @Test
  fun `only the current and previous covers remain after repeated changes`() =
    runTest(testDispatcher) {
      val handler = handler()
      val uris = listOf(2, 3, 2, 4).map { size ->
        coEvery { playbackApi.getCover() } returns
          CoverPayload(CoverPayload.SUCCESS, encodedCover(size, size))
        handler.fetchAndStoreCover()
      }

      assertThat(storedCovers().map { Uri.fromFile(it).toString() })
        .containsExactlyElementsIn(uris.takeLast(2))
      assertThat(app.filesDir.listFiles().orEmpty().filter { it.isFile }).isEmpty()
    }

  @Test
  fun `restored PNG survives the first replacement`() = runTest(testDispatcher) {
    val png = encodedCover(format = Bitmap.CompressFormat.PNG)
    coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, png)
    val uri = handler().fetchAndStoreCover()
    assertThat(uri).endsWith(".png")
    assertThat(storedCovers().single().readBytes()).isEqualTo(Base64.decode(png, Base64.DEFAULT))
    state.updatePlayingTrack(BasicTrackInfo(coverUrl = uri))

    coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, encodedCover())
    val replacement = handler().fetchAndStoreCover()
    assertThat(storedCovers().map { Uri.fromFile(it).toString() }).containsExactly(uri, replacement)
  }

  @Test
  fun `legacy cleanup preserves unrelated files and delays removing restored artwork`() =
    runTest(testDispatcher) {
      val old = File(app.filesDir, "a".repeat(32) + ".jpg").apply { createNewFile() }
      val restored = File(app.filesDir, "b".repeat(32) + ".jpg").apply { createNewFile() }
      val other = File(app.filesDir, "photo.jpg").apply { createNewFile() }
      val directory = File(app.filesDir, "c".repeat(32) + ".jpg").apply { mkdir() }
      state.updatePlayingTrack(BasicTrackInfo(coverUrl = Uri.fromFile(restored).toString()))
      val handler = handler()
      coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, encodedCover())
      handler.fetchAndStoreCover()
      assertThat(old.exists()).isFalse()
      assertThat(restored.exists()).isTrue()

      coEvery { playbackApi.getCover() } returns CoverPayload(CoverPayload.SUCCESS, encodedCover(3))
      handler.fetchAndStoreCover()
      assertThat(restored.exists()).isFalse()
      assertThat(other.exists()).isTrue()
      assertThat(directory.isDirectory).isTrue()
    }
}
