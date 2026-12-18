package com.kelsos.mbrc.ui

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.WindowManager.LayoutParams
import androidx.core.content.res.use
import androidx.core.splashscreen.R as SplashR
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class SystemBarThemeTest {
  private val app = ApplicationProvider.getApplicationContext<Context>()
  private val context = ContextThemeWrapper(app, R.style.Theme_App)

  @Test
  @Config(sdk = [24, 25, 26])
  fun `navigation buttons have a scrim until dark icons are supported`() {
    context.obtainStyledAttributes(intArrayOf(android.R.attr.navigationBarColor)).use {
      val color = it.getColor(0, Color.WHITE)
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        assertThat(color).isEqualTo(Color.parseColor("#80000000"))
      } else {
        assertThat(color).isEqualTo(Color.TRANSPARENT)
      }
    }
  }

  @Test
  @Config(sdk = [28, 29, 30, 37])
  fun `cutout mode follows platform support`() {
    context.obtainStyledAttributes(intArrayOf(android.R.attr.windowLayoutInDisplayCutoutMode)).use {
      val expected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      } else {
        LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      }
      assertThat(it.getInt(0, -1)).isEqualTo(expected)
    }
  }

  @Test
  @Config(sdk = [31])
  fun `splash screen switches to the edge to edge app theme`() {
    val starting = ContextThemeWrapper(app, R.style.Theme_App_Starting)
    starting.obtainStyledAttributes(intArrayOf(SplashR.attr.postSplashScreenTheme)).use {
      assertThat(it.getResourceId(0, 0)).isEqualTo(R.style.Theme_App)
    }
  }

  @Test
  @Config(qualifiers = "night")
  fun `night theme keeps transparent bars and button navigation contrast`() = checkBars()

  @Test
  @Config(qualifiers = "notnight")
  fun `day theme keeps transparent bars and button navigation contrast`() = checkBars()

  private fun checkBars() {
    val attrs = intArrayOf(
      android.R.attr.statusBarColor,
      android.R.attr.navigationBarColor,
      android.R.attr.enforceStatusBarContrast,
      android.R.attr.enforceNavigationBarContrast
    )
    context.obtainStyledAttributes(attrs).use {
      assertThat(it.getColor(0, Color.WHITE)).isEqualTo(Color.TRANSPARENT)
      assertThat(it.getColor(1, Color.WHITE)).isEqualTo(Color.TRANSPARENT)
      assertThat(it.getBoolean(2, true)).isFalse()
      assertThat(it.getBoolean(3, false)).isTrue()
    }
  }
}
