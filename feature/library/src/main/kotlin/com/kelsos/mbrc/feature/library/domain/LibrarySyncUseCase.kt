package com.kelsos.mbrc.feature.library.domain

import com.kelsos.mbrc.core.common.settings.LibrarySettings
import com.kelsos.mbrc.core.common.utilities.AppError
import com.kelsos.mbrc.core.common.utilities.Outcome
import com.kelsos.mbrc.core.data.library.album.AlbumRepository
import com.kelsos.mbrc.core.data.library.artist.ArtistRepository
import com.kelsos.mbrc.core.data.library.genre.GenreRepository
import com.kelsos.mbrc.core.data.library.track.TrackRepository
import com.kelsos.mbrc.core.data.playlist.PlaylistRepository
import com.kelsos.mbrc.feature.library.data.CoverCache
import com.kelsos.mbrc.feature.library.data.LibraryStats
import com.kelsos.mbrc.feature.library.ui.LibraryMediaType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException
import timber.log.Timber

typealias SyncProgress = suspend (category: LibraryMediaType, current: Int, total: Int) -> Unit
typealias SyncOutcome = Outcome<LibraryStats>

/**
 * The class is responsible for the library metadata and playlist data sync.
 */
interface LibrarySyncUseCase {
  /**
   * Starts the sync process for the library and playlist metadata. The sync can be
   * either manual or automatic. The automatic sync happens only when the library is empty
   * or the last sync did not finish.
   *
   * A sync already under way is waited for, because the worker that replaces a running sync can
   * start while the cancelled one is still blocked on its socket.
   *
   * @param auto Marks the sync process as automatic (initiated by conditions) or
   * manual (initiated by the user)
   */
  suspend fun sync(auto: Boolean = false, progress: SyncProgress? = null): SyncOutcome

  /**
   * Provides access to the interactor's current status.
   *
   * @return Should return true if the interactor is active and running, or false if not
   */
  fun isRunning(): Boolean

  suspend fun syncStats(): LibraryStats
}

class LibrarySyncUseCaseImpl(
  private val genreRepository: GenreRepository,
  private val artistRepository: ArtistRepository,
  private val albumRepository: AlbumRepository,
  private val trackRepository: TrackRepository,
  private val playlistRepository: PlaylistRepository,
  private val coverCache: CoverCache,
  private val librarySettings: LibrarySettings
) : LibrarySyncUseCase {
  private val syncMutex = Mutex()

  override suspend fun sync(auto: Boolean, progress: SyncProgress?): SyncOutcome =
    syncMutex.withLock {
      if (checkIfShouldSync(auto)) {
        syncAll(progress)
      } else {
        Outcome.Failure(AppError.NoOp)
      }
    }

  private suspend fun syncAll(progress: SyncProgress?): SyncOutcome {
    Timber.v("Starting library metadata sync")
    return try {
      librarySettings.setLibrarySyncPending(true)
      syncMetadata(progress)
      librarySettings.setLibrarySyncPending(false)
      coverCache.cache { current, total ->
        progress?.invoke(LibraryMediaType.Covers, current, total)
      }
      Timber.v("Library refresh was complete")
      Outcome.Success(syncStats())
    } catch (e: IOException) {
      Timber.e(e, "Refresh couldn't complete")
      Outcome.Failure(AppError.Message(e.message ?: "Unknown error"))
    }
  }

  private suspend fun syncMetadata(progress: SyncProgress?) {
    genreRepository.getRemote { current, total ->
      progress?.invoke(LibraryMediaType.Genres, current, total)
    }
    artistRepository.getRemote { current, total ->
      progress?.invoke(LibraryMediaType.Artists, current, total)
    }
    albumRepository.getRemote { current, total ->
      progress?.invoke(LibraryMediaType.Albums, current, total)
    }
    trackRepository.getRemote { current, total ->
      progress?.invoke(LibraryMediaType.Tracks, current, total)
    }
    playlistRepository.getRemote { current, total ->
      progress?.invoke(LibraryMediaType.Playlists, current, total)
    }
  }

  override suspend fun syncStats(): LibraryStats = LibraryStats(
    genres = genreRepository.count(),
    artists = artistRepository.count(),
    albums = albumRepository.count(),
    tracks = trackRepository.count(),
    playlists = playlistRepository.count(),
    covers = albumRepository.coverCount()
  )

  private suspend fun checkIfShouldSync(auto: Boolean): Boolean =
    !auto || librarySettings.librarySyncPendingFlow.first() || isEmpty()

  private suspend fun isEmpty(): Boolean = genreRepository.count() == 0L &&
    artistRepository.count() == 0L &&
    albumRepository.count() == 0L &&
    trackRepository.count() == 0L

  override fun isRunning(): Boolean = syncMutex.isLocked
}
