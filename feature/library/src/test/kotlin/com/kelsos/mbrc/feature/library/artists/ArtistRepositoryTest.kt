@file:OptIn(ExperimentalCoroutinesApi::class)

package com.kelsos.mbrc.feature.library.artists

import androidx.paging.testing.asSnapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.core.common.data.Progress
import com.kelsos.mbrc.core.common.settings.SortOrder
import com.kelsos.mbrc.core.common.test.testDispatcher
import com.kelsos.mbrc.core.common.test.testDispatcherModule
import com.kelsos.mbrc.core.data.Database
import com.kelsos.mbrc.core.data.library.artist.ArtistDao
import com.kelsos.mbrc.core.data.library.artist.ArtistEntity
import com.kelsos.mbrc.core.data.library.artist.ArtistRepository
import com.kelsos.mbrc.core.data.library.genre.GenreEntity
import com.kelsos.mbrc.core.data.library.track.TrackEntity
import com.kelsos.mbrc.core.data.test.TrackGenerator
import com.kelsos.mbrc.core.data.test.testDatabaseModule
import com.kelsos.mbrc.core.networking.api.LibraryApi
import com.kelsos.mbrc.core.networking.dto.ArtistDto
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import org.koin.test.KoinTest
import org.koin.test.inject

@RunWith(AndroidJUnit4::class)
class ArtistRepositoryTest : KoinTest {
  private val testModule =
    module {
      single<LibraryApi> { mockk() }
      singleOf(::ArtistRepositoryImpl) {
        bind<ArtistRepository>()
      }
    }

  private val database: Database by inject()
  private val dao: ArtistDao by inject()
  private val libraryApi: LibraryApi by inject()

  private val repository: ArtistRepository by inject()

  @Before
  fun setUp() {
    startKoin { modules(listOf(testModule, testDatabaseModule, testDispatcherModule)) }
  }

  @After
  fun tearDown() {
    database.close()
    stopKoin()
  }

  @Test
  fun countShouldReturnCorrectCount() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "Artist 1", dateAdded = 1000L),
          ArtistEntity(artist = "Artist 2", dateAdded = 1000L),
          ArtistEntity(artist = "Artist 3", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val count = repository.count()

      assertThat(count).isEqualTo(3)
    }
  }

  @Test
  fun countShouldReturnZeroWhenEmpty() {
    runTest(testDispatcher) {
      val count = repository.count()

      assertThat(count).isEqualTo(0)
    }
  }

  @Test
  fun getArtistByGenreShouldReturnArtistsForGenre() {
    runTest(testDispatcher) {
      // Given: Artists and tracks with different genres
      val rockGenre = GenreEntity(genre = "Rock", dateAdded = 1000L)
      val popGenre = GenreEntity(genre = "Pop", dateAdded = 1000L)
      database.genreDao().insertAll(listOf(rockGenre, popGenre))

      // Get the inserted genre IDs
      val rockGenreId =
        database
          .genreDao()
          .genres()
          .first { it.genre == "Rock" }
          .id
      val popGenreId =
        database
          .genreDao()
          .genres()
          .first { it.genre == "Pop" }
          .id

      val artists =
        listOf(
          ArtistEntity(artist = "Rock Artist 1", dateAdded = 1000L),
          ArtistEntity(artist = "Rock Artist 2", dateAdded = 1000L),
          ArtistEntity(artist = "Pop Artist", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val tracks =
        listOf(
          TrackEntity(
            artist = "Rock Artist 1",
            title = "Rock Track 1",
            album = "Rock Album 1",
            albumArtist = "Rock Artist 1",
            genre = "Rock",
            src = "rock1.mp3",
            trackno = 1,
            disc = 1,
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Rock Artist 2",
            title = "Rock Track 2",
            album = "Rock Album 2",
            albumArtist = "Rock Artist 2",
            genre = "Rock",
            src = "rock2.mp3",
            trackno = 1,
            disc = 1,
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Pop Artist",
            title = "Pop Track",
            album = "Pop Album",
            albumArtist = "Pop Artist",
            genre = "Pop",
            src = "pop1.mp3",
            trackno = 1,
            disc = 1,
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )
      database.trackDao().insertAll(tracks)

      // When: Get artists by rock genre
      val rockArtists = repository.getArtistByGenre(rockGenreId, SortOrder.ASC).asSnapshot()

      // Then: Should only include rock artists
      val artistNames = rockArtists.map { it.artist }
      assertThat(artistNames).containsExactly("Rock Artist 1", "Rock Artist 2")

      // When: Get artists by pop genre
      val popArtists = repository.getArtistByGenre(popGenreId, SortOrder.ASC).asSnapshot()

      // Then: Should only include pop artists
      val popArtistNames = popArtists.map { it.artist }
      assertThat(popArtistNames).containsExactly("Pop Artist")
    }
  }

  @Test
  fun getArtistByGenreWithSortOrderDescShouldReturnArtistsSortedDescending() {
    runTest(testDispatcher) {
      val rockGenre = GenreEntity(genre = "Rock", dateAdded = 1000L)
      database.genreDao().insertAll(listOf(rockGenre))

      val rockGenreId =
        database
          .genreDao()
          .genres()
          .first { it.genre == "Rock" }
          .id

      val artists =
        listOf(
          ArtistEntity(artist = "Alpha Artist", dateAdded = 1000L),
          ArtistEntity(artist = "Zebra Artist", dateAdded = 1000L),
          ArtistEntity(artist = "Middle Artist", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val tracks =
        listOf(
          TrackEntity(
            artist = "Alpha Artist",
            title = "Track 1",
            album = "Album 1",
            albumArtist = "Alpha Artist",
            genre = "Rock",
            src = "alpha.mp3",
            trackno = 1,
            disc = 1,
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Zebra Artist",
            title = "Track 2",
            album = "Album 2",
            albumArtist = "Zebra Artist",
            genre = "Rock",
            src = "zebra.mp3",
            trackno = 1,
            disc = 1,
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Middle Artist",
            title = "Track 3",
            album = "Album 3",
            albumArtist = "Middle Artist",
            genre = "Rock",
            src = "middle.mp3",
            trackno = 1,
            disc = 1,
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )
      database.trackDao().insertAll(tracks)

      val result = repository.getArtistByGenre(rockGenreId, SortOrder.DESC).asSnapshot()

      assertThat(result.map { it.artist })
        .containsExactly("Zebra Artist", "Middle Artist", "Alpha Artist")
        .inOrder()
    }
  }

  @Test
  fun searchShouldReturnMatchingArtists() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "The Beach Boys", dateAdded = 1000L),
          ArtistEntity(artist = "Queen", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val result = repository.search("The").asSnapshot()

      assertThat(result.map { it.artist }).containsExactly("The Beach Boys", "The Beatles")
    }
  }

  @Test
  fun searchShouldReturnEmptyWhenNoMatches() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Queen", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val result = repository.search("Metallica").asSnapshot()

      assertThat(result).isEmpty()
    }
  }

  @Test
  fun getByIdShouldReturnArtistWhenExists() {
    runTest(testDispatcher) {
      val artist = ArtistEntity(artist = "The Beatles", dateAdded = 1000L)
      dao.insertAll(listOf(artist))
      val insertedArtist = dao.all().first()

      val result = repository.getById(insertedArtist.id)

      assertThat(result).isNotNull()
      assertThat(result!!.artist).isEqualTo("The Beatles")
      assertThat(result.id).isEqualTo(insertedArtist.id)
    }
  }

  @Test
  fun getByIdShouldReturnNullWhenNotExists() {
    runTest(testDispatcher) {
      val result = repository.getById(999L)

      assertThat(result).isNull()
    }
  }

  @Test
  fun getRemoteShouldFetchAndStoreNewArtists() {
    runTest(testDispatcher) {
      val remoteArtists =
        listOf(
          ArtistDto(artist = "Remote Artist 1"),
          ArtistDto(artist = "Remote Artist 2")
        )
      every { libraryApi.getArtists(any()) } returns flowOf(remoteArtists)

      repository.getRemote(null)

      val storedArtists = dao.all()
      assertThat(
        storedArtists.map {
          it.artist
        }
      ).containsExactly("Remote Artist 1", "Remote Artist 2")
    }
  }

  @Test
  fun getRemoteShouldUpdateExistingArtists() {
    runTest(testDispatcher) {
      val existingArtist = ArtistEntity(artist = "Existing Artist", dateAdded = 500L)
      dao.insertAll(listOf(existingArtist))

      val remoteArtists = listOf(ArtistDto(artist = "Existing Artist"))
      every { libraryApi.getArtists(any()) } returns flowOf(remoteArtists)

      repository.getRemote(null)

      val updatedArtists = dao.all()
      assertThat(updatedArtists).hasSize(1)
      assertThat(updatedArtists.first().artist).isEqualTo("Existing Artist")
      assertThat(updatedArtists.first().dateAdded).isGreaterThan(500L)
    }
  }

  @Test
  fun getRemoteShouldRemovePreviousEntries() {
    runTest(testDispatcher) {
      val oldArtist = ArtistEntity(artist = "Old Artist", dateAdded = 500L)
      dao.insertAll(listOf(oldArtist))

      val remoteArtists = listOf(ArtistDto(artist = "New Artist"))
      every { libraryApi.getArtists(any()) } returns flowOf(remoteArtists)

      repository.getRemote(null)

      val storedArtists = dao.all()
      assertThat(storedArtists).hasSize(1)
      assertThat(storedArtists.first().artist).isEqualTo("New Artist")
    }
  }

  @Test
  fun getRemoteShouldHandleProgressCallback() {
    runTest(testDispatcher) {
      val progress: Progress = mockk(relaxed = true)
      val remoteArtists = listOf(ArtistDto(artist = "Artist"))
      every { libraryApi.getArtists(progress) } returns flowOf(remoteArtists)

      repository.getRemote(progress)

      @Suppress("IgnoredReturnValue")
      verify { libraryApi.getArtists(progress) }
    }
  }

  @Test
  fun getAlbumArtistsOnlyShouldIncludeCompilationAlbumArtists() {
    runTest {
      // Given: Compilation album with different track artists and album artist
      val albumArtist = "Various Artists"
      val tracks =
        listOf(
          TrackEntity(
            artist = "Artist 1",
            title = "Track 1",
            album = "Compilation Album",
            albumArtist = albumArtist,
            src = "track1.mp3",
            trackno = 1,
            disc = 1,
            genre = "Various",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Artist 2",
            title = "Track 2",
            album = "Compilation Album",
            albumArtist = albumArtist,
            src = "track2.mp3",
            trackno = 2,
            disc = 1,
            genre = "Various",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )

      val artists =
        listOf(
          ArtistEntity(artist = "Artist 1", dateAdded = 1000L),
          ArtistEntity(artist = "Artist 2", dateAdded = 1000L),
          ArtistEntity(artist = albumArtist, dateAdded = 1000L)
        )

      // Insert test data
      database.trackDao().insertAll(tracks)
      dao.insertAll(artists)

      // When: Get album artists only
      val albumArtists = repository.getAlbumArtistsOnly(SortOrder.ASC).asSnapshot()

      // Then: Should include the compilation album artist
      val artistNames = albumArtists.map { it.artist }
      assertThat(artistNames).containsExactly(albumArtist)
    }
  }

  @Test
  fun getAlbumArtistsOnlyShouldExcludeTrackOnlyArtists() {
    runTest {
      // Given: Regular album where track artist matches album artist,
      // and another track where artist doesn't match album artist
      val regularAlbumArtist = "Regular Artist"
      val tracks =
        listOf(
          TrackEntity(
            artist = regularAlbumArtist,
            title = "Track 1",
            album = "Regular Album",
            albumArtist = regularAlbumArtist,
            src = "track1.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Different Artist", // This artist should not appear in album artists
            title = "Track 2",
            album = "Different Album",
            albumArtist = "Different Album Artist",
            src = "track2.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )

      val artists =
        listOf(
          ArtistEntity(artist = regularAlbumArtist, dateAdded = 1000L),
          ArtistEntity(artist = "Different Artist", dateAdded = 1000L),
          ArtistEntity(artist = "Different Album Artist", dateAdded = 1000L)
        )

      // Insert test data
      database.trackDao().insertAll(tracks)
      dao.insertAll(artists)

      // When: Get album artists only
      val albumArtists = repository.getAlbumArtistsOnly(SortOrder.ASC).asSnapshot()

      // Then: Should only include artists who are album artists
      val artistNames = albumArtists.map { it.artist }
      assertThat(artistNames).containsExactly(regularAlbumArtist, "Different Album Artist")
    }
  }

  @Test
  fun getAllArtistsShouldSortIgnoringThePrefix() {
    runTest {
      // Given: Artists with and without "the" prefix
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Adele", dateAdded = 1000L),
          ArtistEntity(artist = "The Rolling Stones", dateAdded = 1000L),
          ArtistEntity(artist = "Bob Dylan", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )

      // Insert test data
      dao.insertAll(artists)

      // When: Get all artists
      val allArtists = repository.getAll().asSnapshot()

      // Then: Should be sorted ignoring "the" prefix
      // Expected order: Adele, The Beatles, Bob Dylan, The Rolling Stones, The Who
      val artistNames = allArtists.map { it.artist }
      assertThat(artistNames)
        .containsExactly(
          "Adele",
          "The Beatles",
          "Bob Dylan",
          "The Rolling Stones",
          "The Who"
        ).inOrder()
    }
  }

  @Test
  fun getAlbumArtistsOnlyShouldSortIgnoringThePrefix() {
    runTest {
      // Given: Album artists with "the" prefix
      val tracks =
        listOf(
          TrackEntity(
            artist = "John Lennon",
            title = "Track 1",
            album = "Album 1",
            albumArtist = "The Beatles",
            src = "track1.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Bob Dylan",
            title = "Track 2",
            album = "Album 2",
            albumArtist = "Bob Dylan",
            src = "track2.mp3",
            trackno = 1,
            disc = 1,
            genre = "Folk",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Roger Daltrey",
            title = "Track 3",
            album = "Album 3",
            albumArtist = "The Who",
            src = "track3.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )

      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Bob Dylan", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )

      // Insert test data
      database.trackDao().insertAll(tracks)
      dao.insertAll(artists)

      // When: Get album artists only
      val albumArtists = repository.getAlbumArtistsOnly(SortOrder.ASC).asSnapshot()

      // Then: Should be sorted ignoring "the" prefix
      // Expected order: The Beatles, Bob Dylan, The Who
      val artistNames = albumArtists.map { it.artist }
      assertThat(artistNames)
        .containsExactly(
          "The Beatles",
          "Bob Dylan",
          "The Who"
        ).inOrder()
    }
  }

  @Test
  fun getAllWithSortOrderAscShouldReturnArtistsSortedAscending() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Adele", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val result = repository.getAll(SortOrder.ASC).asSnapshot()

      // Should be sorted ascending ignoring "the" prefix
      assertThat(result.map { it.artist })
        .containsExactly("Adele", "The Beatles", "The Who")
        .inOrder()
    }
  }

  @Test
  fun getAllWithSortOrderDescShouldReturnArtistsSortedDescending() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Adele", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val result = repository.getAll(SortOrder.DESC).asSnapshot()

      // Should be sorted descending ignoring "the" prefix
      assertThat(result.map { it.artist })
        .containsExactly("The Who", "The Beatles", "Adele")
        .inOrder()
    }
  }

  @Test
  fun searchWithSortOrderAscShouldReturnMatchingArtistsSortedAscending() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "The Beach Boys", dateAdded = 1000L),
          ArtistEntity(artist = "Queen", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val result = repository.search("The", SortOrder.ASC).asSnapshot()

      // Should return matching artists sorted ascending ignoring "the" prefix
      assertThat(result.map { it.artist })
        .containsExactly("The Beach Boys", "The Beatles", "The Who")
        .inOrder()
    }
  }

  @Test
  fun searchWithSortOrderDescShouldReturnMatchingArtistsSortedDescending() {
    runTest(testDispatcher) {
      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "The Beach Boys", dateAdded = 1000L),
          ArtistEntity(artist = "Queen", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )
      dao.insertAll(artists)

      val result = repository.search("The", SortOrder.DESC).asSnapshot()

      // Should return matching artists sorted descending ignoring "the" prefix
      assertThat(result.map { it.artist })
        .containsExactly("The Who", "The Beatles", "The Beach Boys")
        .inOrder()
    }
  }

  @Test
  fun getAlbumArtistsOnlyWithSortOrderAscShouldReturnArtistsSortedAscending() {
    runTest(testDispatcher) {
      val tracks =
        listOf(
          TrackEntity(
            artist = "John Lennon",
            title = "Track 1",
            album = "Album 1",
            albumArtist = "The Beatles",
            src = "track1.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Adele",
            title = "Track 2",
            album = "Album 2",
            albumArtist = "Adele",
            src = "track2.mp3",
            trackno = 1,
            disc = 1,
            genre = "Pop",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Roger Daltrey",
            title = "Track 3",
            album = "Album 3",
            albumArtist = "The Who",
            src = "track3.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )

      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Adele", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )

      database.trackDao().insertAll(tracks)
      dao.insertAll(artists)

      val result = repository.getAlbumArtistsOnly(SortOrder.ASC).asSnapshot()

      assertThat(result.map { it.artist })
        .containsExactly("Adele", "The Beatles", "The Who")
        .inOrder()
    }
  }

  @Test
  fun getAlbumArtistsOnlyWithSortOrderDescShouldReturnArtistsSortedDescending() {
    runTest(testDispatcher) {
      val tracks =
        listOf(
          TrackEntity(
            artist = "John Lennon",
            title = "Track 1",
            album = "Album 1",
            albumArtist = "The Beatles",
            src = "track1.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Adele",
            title = "Track 2",
            album = "Album 2",
            albumArtist = "Adele",
            src = "track2.mp3",
            trackno = 1,
            disc = 1,
            genre = "Pop",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          ),
          TrackEntity(
            artist = "Roger Daltrey",
            title = "Track 3",
            album = "Album 3",
            albumArtist = "The Who",
            src = "track3.mp3",
            trackno = 1,
            disc = 1,
            genre = "Rock",
            year = "2023",
            sortableYear = "2023",
            dateAdded = 1000L
          )
        )

      val artists =
        listOf(
          ArtistEntity(artist = "The Beatles", dateAdded = 1000L),
          ArtistEntity(artist = "Adele", dateAdded = 1000L),
          ArtistEntity(artist = "The Who", dateAdded = 1000L)
        )

      database.trackDao().insertAll(tracks)
      dao.insertAll(artists)

      val result = repository.getAlbumArtistsOnly(SortOrder.DESC).asSnapshot()

      assertThat(result.map { it.artist })
        .containsExactly("The Who", "The Beatles", "Adele")
        .inOrder()
    }
  }

  private val various = "Various Artists"

  private suspend fun insertCompilationLibrary(): Long {
    database.genreDao().insertAll(listOf(GenreEntity("Rock"), GenreEntity("Pop")))
    dao.insertAll(listOf(ArtistEntity("Guest"), ArtistEntity("The Band"), ArtistEntity("Singer")))
    fun track(src: String, artist: String, albumArtist: String, genre: String = "Rock") =
      TrackGenerator(genre = genre).generateTrack {
        this.src = src
        this.artist = artist
        this.albumArtist = albumArtist
      }
    database.trackDao().insertAll(
      listOf(
        track("1", "Guest", various),
        track("2", "Singer", various),
        track("3", "Guest", "The Band"),
        track("4", "The Band", "The Band"),
        track("5", "", ""),
        track("6", "Guest", "  "),
        track("7", "", "Zeta"),
        track("8", "Singer", "Singer", genre = "Pop")
      )
    )
    return database.genreDao().genres().first { it.genre == "Rock" }.id
  }

  @Test
  fun `the album artists of a genre include compilations and skip blank tags`() =
    runTest(testDispatcher) {
      val rock = insertCompilationLibrary()

      val ascending = repository.getAlbumArtistsByGenre(rock, SortOrder.ASC).asSnapshot()
      val descending = repository.getAlbumArtistsByGenre(rock, SortOrder.DESC).asSnapshot()

      assertThat(ascending.map { it.artist })
        .containsExactly("The Band", various, "Zeta").inOrder()
      assertThat(descending).containsExactlyElementsIn(ascending.reversed()).inOrder()
    }

  @Test
  fun `the track artists of a genre leave out names used only as album artists`() =
    runTest(testDispatcher) {
      val rock = insertCompilationLibrary()

      val artists = repository.getArtistByGenre(rock, SortOrder.ASC).asSnapshot()

      assertThat(artists.map { it.artist }).containsExactly("The Band", "Guest", "Singer").inOrder()
    }

  @Test
  fun `an album artist that is not stored as an artist still appears with a unique id`() =
    runTest(testDispatcher) {
      insertCompilationLibrary()

      val artists = repository.getAlbumArtistsOnly(SortOrder.ASC).asSnapshot()

      assertThat(artists.map { it.artist })
        .containsExactly("The Band", "Singer", various, "Zeta").inOrder()
      assertThat(artists.map { it.id }).containsNoDuplicates()
    }

  @Test
  fun `cached artists survive a fetch that fails before the first page`() =
    runTest(testDispatcher) {
      dao.insertAll(
        listOf(
          ArtistEntity(artist = "first", dateAdded = 500L),
          ArtistEntity(artist = "second", dateAdded = 500L)
        )
      )
      every { libraryApi.getArtists(any()) } returns flow { throw IOException("Network error") }

      val result = runCatching { repository.getRemote(null) }

      assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
      assertThat(dao.all().map { it.artist }).containsExactly("first", "second")
    }

  @Test
  fun `cached artists survive a fetch that fails after one page`() = runTest(testDispatcher) {
    dao.insertAll(
      listOf(
        ArtistEntity(artist = "refetched", dateAdded = 500L),
        ArtistEntity(artist = "not refetched", dateAdded = 500L)
      )
    )
    every { libraryApi.getArtists(any()) } returns flow {
      emit(
        listOf(
          ArtistDto(artist = "refetched"),
          ArtistDto(artist = "new")
        )
      )
      throw IOException("Network error")
    }

    val result = runCatching { repository.getRemote(null) }

    assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
    assertThat(dao.all().map { it.artist })
      .containsExactly("refetched", "not refetched", "new")
  }
}
