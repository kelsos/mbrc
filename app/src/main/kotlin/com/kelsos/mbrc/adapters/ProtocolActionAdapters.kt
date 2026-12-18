package com.kelsos.mbrc.adapters

import android.app.Application
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import com.kelsos.mbrc.core.common.state.AppStateFlow
import com.kelsos.mbrc.core.common.state.AppStatePublisher
import com.kelsos.mbrc.core.common.state.PlayerStatusModel
import com.kelsos.mbrc.core.common.state.PlayingPosition
import com.kelsos.mbrc.core.common.state.TrackDetails
import com.kelsos.mbrc.core.common.state.TrackInfo
import com.kelsos.mbrc.core.common.state.TrackRating
import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.kelsos.mbrc.core.networking.api.PlaybackApi
import com.kelsos.mbrc.core.networking.protocol.SelfMutationTracker
import com.kelsos.mbrc.core.networking.protocol.actions.CoverHandler
import com.kelsos.mbrc.core.networking.protocol.actions.NowPlayingHandler
import com.kelsos.mbrc.core.networking.protocol.actions.PlayerStateHandler
import com.kelsos.mbrc.core.networking.protocol.actions.PluginVersionHandler
import com.kelsos.mbrc.core.networking.protocol.actions.TrackChangeNotifier
import com.kelsos.mbrc.core.platform.state.toPlayingTrack
import com.kelsos.mbrc.feature.playback.nowplaying.NowPlayingRepository
import com.kelsos.mbrc.feature.settings.domain.PluginUpdateCheckUseCase
import com.kelsos.mbrc.state.PlayingTrackCache
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString
import timber.log.Timber

/**
 * Adapts [AppStatePublisher] to [PlayerStateHandler] interface.
 */
class PlayerStateHandlerImpl(private val appState: AppStatePublisher) : PlayerStateHandler {
  override val playerStatus: Flow<PlayerStatusModel> = appState.playerStatus
  override val playingTrack: Flow<TrackInfo> = appState.playingTrack
  override val playingTrackRating: Flow<TrackRating> = appState.playingTrackRating
  override val playingTrackDetails: Flow<TrackDetails> = appState.playingTrackDetails

  override fun updatePlayerStatus(status: PlayerStatusModel) {
    appState.updatePlayerStatus(status)
  }

  override fun updatePlayingTrack(track: TrackInfo) {
    appState.updatePlayingTrack(track.toPlayingTrack())
  }

  override fun updateTrackRating(rating: TrackRating) {
    appState.updateTrackRating(rating)
  }

  override fun updateTrackDetails(details: TrackDetails) {
    appState.updateTrackDetails(details)
  }

  override fun updateLyrics(lyrics: List<String>) {
    appState.updateLyrics(lyrics)
  }

  override fun updatePlayingPosition(position: PlayingPosition) {
    appState.updatePlayingPosition(position)
  }
}

/**
 * Adapts [PlayingTrackCache] to [TrackChangeNotifier] interface.
 */
class TrackChangeNotifierImpl(
  private val cache: PlayingTrackCache,
  private val playbackApi: PlaybackApi,
  private val appState: AppStatePublisher,
  private val dispatchers: AppCoroutineDispatchers
) : TrackChangeNotifier {
  override suspend fun persistTrackInfo(track: TrackInfo) {
    cache.persistInfo(track.toPlayingTrack())
  }

  override suspend fun requestTrackDetails() {
    withContext(dispatchers.network) {
      runCatching {
        val details = playbackApi.getTrackDetails()
        appState.updateTrackDetails(details.toTrackDetails())
      }.onFailure { e ->
        Timber.v(e, "Failed to fetch track details")
      }
    }
  }
}

/**
 * Adapts [NowPlayingRepository] to [NowPlayingHandler] interface.
 */
class NowPlayingHandlerImpl(
  private val repository: NowPlayingRepository,
  private val selfMutationTracker: SelfMutationTracker
) : NowPlayingHandler {
  override suspend fun removeTrack(position: Int) {
    repository.remove(position)
  }

  override suspend fun refreshFromRemote() {
    if (selfMutationTracker.wasRecentlyMarked()) {
      Timber.v("skipping refresh — recent self-initiated mutation")
      return
    }
    runCatching {
      repository.getRemote()
    }.onFailure { e ->
      Timber.v(e, "Failed to refresh now playing list from remote")
    }
  }
}

/**
 * Adapts [PluginUpdateCheckUseCase] to [PluginVersionHandler] interface.
 */
class PluginVersionHandlerImpl(private val pluginUpdateCheck: PluginUpdateCheckUseCase) :
  PluginVersionHandler {
  override suspend fun onVersionReceived(version: String) {
    pluginUpdateCheck.checkIfUpdateNeeded(version)
  }
}

/**
 * Implementation of [CoverHandler] that fetches and stores cover art.
 */
class CoverHandlerImpl(
  app: Application,
  private val appState: AppStateFlow,
  private val playbackApi: PlaybackApi,
  private val dispatchers: AppCoroutineDispatchers
) : CoverHandler {
  private val filesDir = app.filesDir
  private val coverDir = File(filesDir, COVER_DIR)
  private var legacyCleanupPending = true
  private var lastCover: File? = null

  override suspend fun fetchAndStoreCover(): String = withContext(dispatchers.network) {
    runCatching {
      val cover = checkNotNull(playbackApi.getCover().cover) { "Cover payload had no cover data" }
      storeCover(Base64.decode(cover, Base64.DEFAULT)).toUri().toString()
    }.getOrElse { error ->
      if (error is CancellationException) throw error
      Timber.v(error, "Failed to store cover")
      pruneCovers()
      ""
    }
  }

  override suspend fun clearCovers() {
    withContext(dispatchers.io) { pruneCovers() }
  }

  @Synchronized
  private fun storeCover(bytes: ByteArray): File {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid cover image" }

    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(bounds.outMimeType) ?: "img"
    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).toByteString().hex()
    val cover = File(coverDir, "$hash.$extension")
    if (!cover.exists()) {
      check(coverDir.isDirectory || coverDir.mkdirs()) { "Cannot create cover directory" }
      val temp = File.createTempFile("cover", ".tmp", coverDir)
      try {
        temp.writeBytes(bytes)
        check(temp.renameTo(cover)) { "Cannot save cover" }
      } finally {
        if (temp.exists() && !temp.delete()) Timber.w("Cannot delete temporary cover")
      }
    }
    pruneCovers(cover)
    return cover
  }

  @Synchronized
  private fun pruneCovers(current: File? = null) {
    if (current != null && current == lastCover) return
    // The previous artwork can still be in use during the player's crossfade.
    val previous = lastCover?.toUri()?.toString() ?: appState.playingTrack.value.coverUrl
    if (legacyCleanupPending) pruneLegacyCovers(if (current == null) "" else previous)
    lastCover = current
    coverDir.listFiles()?.forEach { file ->
      if (file == current) return@forEach
      if (current != null && file.toUri().toString() == previous) return@forEach
      if (!file.delete()) Timber.w("Cannot remove cover %s", file.name)
    }
  }

  private fun pruneLegacyCovers(previous: String) {
    val files = filesDir.listFiles() ?: return
    legacyCleanupPending = false
    for (file in files) {
      if (!LEGACY_COVER.matches(file.name) || !file.isFile) continue
      if (file.toUri().toString() == previous || !file.delete()) legacyCleanupPending = true
    }
  }

  companion object {
    private val LEGACY_COVER = Regex("[0-9a-f]{32}\\.jpg")
    const val COVER_DIR = "cover"
  }
}
