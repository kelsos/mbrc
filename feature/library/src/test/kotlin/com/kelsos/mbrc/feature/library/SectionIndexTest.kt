package com.kelsos.mbrc.feature.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.kelsos.mbrc.core.common.settings.SortOrder
import com.kelsos.mbrc.core.data.Database
import com.kelsos.mbrc.core.data.library.SectionCount
import com.kelsos.mbrc.core.data.library.SectionIndex
import com.kelsos.mbrc.core.data.library.album.AlbumEntity
import com.kelsos.mbrc.core.data.library.artist.ArtistEntity
import com.kelsos.mbrc.core.data.library.genre.GenreEntity
import com.kelsos.mbrc.core.data.library.indexSections
import com.kelsos.mbrc.core.data.library.track.TrackEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SectionIndexTest {
  private val database = Room.inMemoryDatabaseBuilder(
    ApplicationProvider.getApplicationContext<Context>(),
    Database::class.java
  ).allowMainThreadQueries().build()

  @After
  fun close() = database.close()

  @Test
  fun `section boundaries clamp stale positions and preserve separate symbol groups`() {
    val index = SectionIndex(
      listOf(SectionCount("1", 2), SectionCount("A", 2), SectionCount("~", 1)),
      SortOrder.ASC
    )
    assertThat((-1..5).map(index::labelAt))
      .containsExactly("#", "#", "#", "A", "A", "#", "#").inOrder()
    assertThat(SectionIndex(emptyList(), SortOrder.ASC).labelAt(0)).isNull()
    for (size in listOf(-1, 0)) {
      assertThrows(IllegalArgumentException::class.java) {
        SectionIndex(listOf(SectionCount("A", size)), SortOrder.ASC)
      }
    }
  }

  @Test
  fun `genre counts update on insert and keep non Latin letters`() = runTest {
    val dao = database.genreDao()
    dao.genreSections().indexSections(SortOrder.ASC).test {
      assertThat(awaitItem().labelAt(0)).isNull()
      dao.insertAll(listOf(GenreEntity("Rock"), GenreEntity("rap"), GenreEntity("音楽")))
      val index = awaitItem()
      assertThat((0..2).map(index::labelAt)).containsExactly("R", "R", "音").inOrder()
    }
  }

  @Test
  fun `section labels follow SQLite nocase ordering before display casing`() = runTest {
    val dao = database.genreDao()
    val names = listOf("Αγάπη", "βροχή", "Été", "z", "Βροχή", "αγάπη", "école", "ß", "A", "a")
    dao.insertAll(names.map { GenreEntity(it) })
    dao.genreSections().assertSections("A", "A", "Z", "É", "ß", "É", "Α", "Β", "Α", "Β")
  }

  @Test
  fun `album counts use the same grouping as the browser`() = runTest {
    val dao = database.albumDao()
    dao.insert(
      listOf(
        AlbumEntity("One", ""),
        AlbumEntity("Two", ""),
        AlbumEntity("The Beatles", "Revolver"),
        AlbumEntity("ABBA", "Voyage")
      )
    )
    dao.nameSections().assertSections("#", "R", "V")
    dao.artistSections().assertSections("#", "A", "B")
  }

  @Test
  fun `artist and track sections follow each sort and album artist filter`() = runTest {
    val tracks = database.trackDao()
    val artists = database.artistDao()
    artists.insertAll(listOf(ArtistEntity("The Doors"), ArtistEntity("ABBA"), ArtistEntity("Z")))
    val track = TrackEntity("The Beatles", "The End", "one", 1, 1, "The Doors", "Abbey", "", "", "")
    tracks.insertAll(
      listOf(track, track.copy(artist = "abba", title = "1", src = "two", album = "Zero"))
    )
    tracks.titleSections().assertSections("#", "T")
    tracks.artistSections().assertSections("A", "B")
    tracks.albumSections().assertSections("A", "Z")
    tracks.albumArtistSections().assertSections("D", "D")
    artists.artistSections().assertSections("A", "D", "Z")
    artists.albumArtistSections().assertSections("D")
    tracks.insertAll(
      listOf(
        track.copy(albumArtist = "Various Artists", src = "three"),
        track.copy(albumArtist = "", src = "four")
      )
    )
    artists.albumArtistSections().assertSections("D", "V")
  }

  @Test
  fun `a track without an artist counts under its album artist`() = runTest {
    val tracks = database.trackDao()
    val track = TrackEntity("Moss", "One", "one", 1, 1, "Zeta", "Album", "", "", "")
    tracks.insertAll(
      listOf(
        track,
        track.copy(artist = "", src = "two"),
        track.copy(artist = " ", albumArtist = "The Beatles", src = "three"),
        track.copy(artist = "", albumArtist = "", src = "four")
      )
    )

    tracks.artistSections().assertSections("#", "B", "M", "Z")
  }

  private suspend fun Flow<List<SectionCount>>.assertSections(vararg labels: String) {
    test {
      val counts = awaitItem()
      assertThat(counts.sumOf { it.size }).isEqualTo(labels.size)
      val asc = SectionIndex(counts, SortOrder.ASC)
      val desc = SectionIndex(counts, SortOrder.DESC)
      assertThat(labels.indices.map(asc::labelAt)).containsExactlyElementsIn(labels).inOrder()
      assertThat(labels.indices.map(desc::labelAt)).containsExactlyElementsIn(labels.reversed())
        .inOrder()
    }
  }
}
