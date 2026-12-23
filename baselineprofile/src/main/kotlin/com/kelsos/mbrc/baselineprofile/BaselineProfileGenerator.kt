package com.kelsos.mbrc.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Requires a populated test library with enough tracks to show the scrollbar. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

  @get:Rule
  val rule = BaselineProfileRule()

  @Test
  fun generateStartupProfile() {
    rule.collect(packageName = PACKAGE_NAME, includeInStartupProfile = true) {
      pressHome()
      startActivityAndWait()
    }
  }

  @Test
  fun generateBaselineProfile() {
    rule.collect(packageName = PACKAGE_NAME, includeInStartupProfile = false) {
      pressHome()
      grantLocalNetworkAccess()

      // Startup lands on the player, so every list below has to be navigated to.
      startActivityAndWait()
      dismissWhatsNew()
      device.waitForIdle()

      // Refreshed on the first iteration only. Once the sync paths are recorded the later
      // iterations gain nothing from repeating them, and against a real library each sync costs
      // minutes.
      val refreshing = iteration == 0

      openDestination(QUEUE)
      waitForContent()
      if (refreshing) {
        pullToRefresh()
      }
      scrollCurrentList()

      openDestination(LIBRARY)
      waitForContent()
      if (refreshing) {
        pullToRefresh()
      }
      LIBRARY_TABS.forEach { tab ->
        openTab(tab)
        scrollCurrentList()
      }

      jumpToOppositeEnd(thumbBounds())

      openDestination(NOW_PLAYING)
      device.waitForIdle()
    }
  }
}
