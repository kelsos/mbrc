package com.kelsos.mbrc

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImageLoaderTest {
  @Test
  fun `image cache releases its budget while hidden and restores it on return`() = runTest {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val loader = createImageLoader(app)
    try {
      val request = ImageRequest.Builder(app)
        .data(Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888))
        .memoryCacheKey("cover")
        .size(32)
        .build()
      assertThat(loader.execute(request)).isInstanceOf(SuccessResult::class.java)
      val cache = checkNotNull(loader.memoryCache)
      assertThat(cache.size).isGreaterThan(0L)
      val foregroundSize = cache.maxSize
      assertThat(foregroundSize).isGreaterThan(0L)

      app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
      assertThat(cache.maxSize).isEqualTo(0L)
      assertThat(cache.size).isEqualTo(0L)

      Robolectric.buildActivity(Activity::class.java).use { activity ->
        activity.create().start()
        assertThat(cache.maxSize).isEqualTo(foregroundSize)
      }
    } finally {
      loader.shutdown()
    }
  }
}
