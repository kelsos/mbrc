package com.kelsos.mbrc.feature.widgets.glance

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.core.platform.state.PlayingTrack
import com.kelsos.mbrc.feature.widgets.WidgetUpdaterImpl
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetCoverTest {
  @Test
  fun `damaged cover clears previous artwork and the same URL can be retried`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val updater = WidgetUpdaterImpl(context)
    val first = File(context.cacheDir, "first.png")
    first.outputStream().use {
      Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    fun cachedCover() = WidgetGlanceStateDefinition
      .preferencesToWidgetState(context, emptyPreferences()).coverBitmap

    updater.updatePlayingTrack(PlayingTrack(coverUrl = Uri.fromFile(first).toString()))
    assertThat(cachedCover()).isNotNull()

    val damaged = File(context.cacheDir, "second.png")
    val png = first.readBytes()
    damaged.writeText("invalid PNG")
    val track = PlayingTrack(coverUrl = Uri.fromFile(damaged).toString())
    updater.updatePlayingTrack(track)
    assertThat(cachedCover()).isNull()

    damaged.writeBytes(png)
    updater.updatePlayingTrack(track)
    assertThat(cachedCover()).isNotNull()
  }
}
