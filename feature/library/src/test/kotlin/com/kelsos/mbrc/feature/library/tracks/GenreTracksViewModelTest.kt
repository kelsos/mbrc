package com.kelsos.mbrc.feature.library.tracks

import androidx.paging.PagingData
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.core.common.settings.LibrarySettings
import com.kelsos.mbrc.core.common.settings.SortOrder
import com.kelsos.mbrc.core.common.settings.TrackSortField
import com.kelsos.mbrc.core.common.settings.TrackSortPreference
import com.kelsos.mbrc.core.common.state.ConnectionStateFlow
import com.kelsos.mbrc.core.common.test.testDispatcher
import com.kelsos.mbrc.core.common.test.testDispatcherModule
import com.kelsos.mbrc.core.data.library.track.TrackRepository
import com.kelsos.mbrc.feature.library.queue.QueueHandler
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import org.koin.test.KoinTest
import org.koin.test.inject
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
class GenreTracksViewModelTest : KoinTest {
  private val sort =
    MutableStateFlow(TrackSortPreference(TrackSortField.TITLE, SortOrder.ASC))

  private val testModule =
    module {
      single<TrackRepository> { mockk(relaxed = true) }
      single<QueueHandler> { mockk(relaxed = true) }
      single<ConnectionStateFlow> { mockk(relaxed = true) }
      single<LibrarySettings> { mockk(relaxed = true) }
      singleOf(::GenreTracksViewModel)
    }

  private val viewModel: GenreTracksViewModel by inject()
  private val repository: TrackRepository by inject()
  private val librarySettings: LibrarySettings by inject()

  @Before
  fun setUp() {
    startKoin {
      modules(listOf(testModule, testDispatcherModule))
    }

    every { repository.getGenreTracks(any(), any(), any()) } returns flowOf(PagingData.empty())
    every { librarySettings.trackSortPreferenceFlow } returns sort
  }

  @After
  fun tearDown() {
    stopKoin()
  }

  @Test
  fun `the genre's tracks load with the stored sort and reload when it changes`() =
    runTest(testDispatcher) {
      val collecting = launch { viewModel.tracks.collect {} }
      settle()
      verify(exactly = 0) { repository.getGenreTracks(any(), any(), any()) }

      viewModel.load("Rock")
      settle()
      verify(exactly = 1) { repository.getGenreTracks("Rock", TrackSortField.TITLE, SortOrder.ASC) }

      sort.value = TrackSortPreference(TrackSortField.ALBUM, SortOrder.DESC)
      settle()
      verify(exactly = 1) {
        repository.getGenreTracks("Rock", TrackSortField.ALBUM, SortOrder.DESC)
      }
      collecting.cancel()
    }

  @Test
  fun `changing the sort stores it as the track sort`() = runTest(testDispatcher) {
    val preference = TrackSortPreference(TrackSortField.ARTIST, SortOrder.DESC)

    viewModel.updateSortPreference(preference)
    settle()

    coVerify(exactly = 1) { librarySettings.setTrackSortPreference(preference) }
  }

  private fun settle() {
    testDispatcher.scheduler.advanceUntilIdle()
    ShadowLooper.idleMainLooper()
    testDispatcher.scheduler.advanceUntilIdle()
  }
}
