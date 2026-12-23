package com.kelsos.mbrc.baselineprofile

import android.graphics.Rect
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Requires an English app with a populated Tracks cache and a visible fast scrollbar. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class LibraryFastScrollBenchmark {
  @get:Rule
  val rule = MacrobenchmarkRule()

  @Test
  fun jumpBetweenTrackEndpoints() {
    lateinit var thumb: Rect
    var opened = false
    rule.measureRepeated(
      packageName = PACKAGE_NAME,
      metrics = listOf(FrameTimingMetric()),
      compilationMode = CompilationMode.Partial(),
      iterations = ITERATIONS,
      setupBlock = {
        if (!opened) {
          startActivityAndWait()
          dismissWhatsNew()
          openDestination(LIBRARY)
          openTab(TRACKS)
          opened = true
        }
        thumb = thumbBounds()
      }
    ) {
      jumpToOppositeEnd(thumb)
    }
  }

  private companion object {
    const val ITERATIONS = 10
  }
}
