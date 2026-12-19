package com.kelsos.mbrc.feature.library.data

import android.app.Application
import com.kelsos.mbrc.core.common.data.Progress
import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.kelsos.mbrc.core.data.library.album.AlbumCover
import com.kelsos.mbrc.core.data.library.album.AlbumRepository
import com.kelsos.mbrc.core.networking.ApiStatus
import com.kelsos.mbrc.core.networking.api.LibraryApi
import com.kelsos.mbrc.core.networking.dto.AlbumCoverDto
import com.kelsos.mbrc.core.networking.dto.CoverDto
import java.io.File
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.decodeBase64
import okio.buffer
import okio.sink
import timber.log.Timber

class CoverCache(
  private val albumRepository: AlbumRepository,
  private val libraryApi: LibraryApi,
  private val dispatchers: AppCoroutineDispatchers,
  app: Application
) {
  private val cache = File(app.cacheDir, "covers")

  init {
    if (!cache.exists()) {
      val isSuccess = cache.mkdir()
      Timber.v("Cover cache directory ${cache.absolutePath} created: $isSuccess")
    }
  }

  suspend fun cache(progress: Progress? = null) {
    val covers = getCachedCovers()
    fetchCovers(covers, progress)
  }

  private suspend fun getCachedCovers(): List<AlbumCover> = withContext(dispatchers.database) {
    val covers = albumRepository.getCovers()
    val albumCovers = mutableListOf<AlbumCover>()
    withContext(dispatchers.io) {
      val files = cache.listFiles().orEmpty().mapTo(HashSet()) { it.nameWithoutExtension }

      for (cover in covers) {
        if (cover.hash.isNullOrEmpty() || cover.key() in files) {
          albumCovers.add(cover)
        } else {
          albumCovers.add(cover.copy(hash = null))
        }
      }
    }
    albumCovers
  }

  private suspend fun fetchCovers(covers: List<AlbumCover>, progress: Progress?) {
    withContext(dispatchers.network) {
      val updated = mutableListOf<AlbumCover>()
      val coverDtos = covers.map { it.toDto() }
      libraryApi
        .getCovers(coverDtos, progress)
        .onCompletion {
          finalizeUpdate(updated)
        }.collect { (payload, response) ->
          processApiCoverResponse(response, payload.toAlbumCover(), updated)
        }
    }
  }

  private fun processApiCoverResponse(
    response: CoverDto,
    payload: AlbumCover,
    updated: MutableList<AlbumCover>
  ) {
    val status = response.status
    if (status == ApiStatus.NOT_MODIFIED) {
      Timber.v("cover for $payload did not change")
      return
    }

    val cover = response.cover
    val hash = response.hash

    if (status == ApiStatus.SUCCESS && !cover.isNullOrEmpty() && !hash.isNullOrEmpty()) {
      val result = cacheAlbumCover(payload, cover, updated, hash)

      if (result.isFailure) {
        Timber.e(result.exceptionOrNull(), "Could not save cover for $payload")
      }
    }
  }

  private suspend fun finalizeUpdate(updated: List<AlbumCover>) {
    Timber.v("Updated covers for ${updated.size} albums")
    withContext(dispatchers.database) {
      albumRepository.updateCovers(updated)
    }
    val storedCovers = albumRepository.getCovers().mapTo(HashSet()) { it.key() }
    val coverFiles = cache.listFiles()
    if (coverFiles != null) {
      val notInDb = coverFiles.filter { it.nameWithoutExtension !in storedCovers }
      Timber.v("deleting ${notInDb.size} covers no longer in db")
      for (file in notInDb) {
        runCatching { file.delete() }
      }
    }
  }

  private fun cacheAlbumCover(
    payload: AlbumCover,
    cover: String,
    updated: MutableList<AlbumCover>,
    hash: String
  ): Result<Boolean> = runCatching {
    val file = File(cache, payload.key())
    val decodeBase64 = cover.decodeBase64()
    if (decodeBase64 != null) {
      Timber.v("saving cover for $payload -> ${file.path}")
      file.sink().buffer().use { sink -> sink.write(decodeBase64) }
    }
    updated.add(payload.copy(hash = hash))
  }

  private fun AlbumCover.toDto(): AlbumCoverDto = AlbumCoverDto(artist, album, hash)

  private fun AlbumCoverDto.toAlbumCover(): AlbumCover = AlbumCover(artist, album, hash)
}
