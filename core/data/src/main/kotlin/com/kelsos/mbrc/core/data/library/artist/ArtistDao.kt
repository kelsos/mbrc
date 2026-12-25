package com.kelsos.mbrc.core.data.library.artist

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.kelsos.mbrc.core.data.library.ARTIST_KEY
import com.kelsos.mbrc.core.data.library.SECTION_COUNTS
import com.kelsos.mbrc.core.data.library.SECTION_ORDER
import com.kelsos.mbrc.core.data.library.SectionCount
import kotlinx.coroutines.flow.Flow

private const val ALBUM_ARTIST_TRACKS =
  """
  select min(id) as id, album_artist as artist, 0 as date_added
  from track where trim(album_artist) != ''
  """

/**
 * One row per album artist, identified by one of its tracks. The artist table only holds track
 * artists, so a name used solely as an album artist, such as "Various Artists", is missing from it.
 */
private const val ALBUM_ARTISTS = "($ALBUM_ARTIST_TRACKS group by album_artist)"

private const val GENRE_ALBUM_ARTISTS =
  """
  ($ALBUM_ARTIST_TRACKS and genre = (select genre from genre where id = :genreId)
  group by album_artist)
  """

@Dao
interface ArtistDao {
  @Query(
    """
    $SECTION_COUNTS
    SELECT $ARTIST_KEY AS sortKey FROM artist
    $SECTION_ORDER
    """
  )
  fun artistSections(): Flow<List<SectionCount>>

  @Query(
    """
    $SECTION_COUNTS
    SELECT $ARTIST_KEY AS sortKey FROM $ALBUM_ARTISTS
    $SECTION_ORDER
    """
  )
  fun albumArtistSections(): Flow<List<SectionCount>>

  @Query("delete from artist")
  fun deleteAll()

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  fun insertAll(list: List<ArtistEntity>)

  @Query(
    """
      select distinct artist.id, artist.artist, artist.date_added
      from artist
        inner join track on artist.artist = track.artist
        inner join genre on genre.genre = track.genre
      where genre.id = :genreId group by artist.artist
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE ASC
      """
  )
  fun getArtistByGenreAsc(genreId: Long): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select distinct artist.id, artist.artist, artist.date_added
      from artist
        inner join track on artist.artist = track.artist
        inner join genre on genre.genre = track.genre
      where genre.id = :genreId group by artist.artist
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE DESC
      """
  )
  fun getArtistByGenreDesc(genreId: Long): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from artist
      where artist like '%' || :term || '%'
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE ASC
    """
  )
  fun searchAsc(term: String): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from artist
      where artist like '%' || :term || '%'
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE DESC
    """
  )
  fun searchDesc(term: String): PagingSource<Int, ArtistEntity>

  @Query("select count(*) from artist")
  fun count(): Long

  @Query("SELECT MAX(:now, COALESCE(MAX(date_added), 0) + 1) FROM artist")
  fun nextRefreshMarker(now: Long): Long

  @Query("delete from artist where date_added < :added")
  fun removePreviousEntries(added: Long)

  @Query(
    """
      select * from artist
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE ASC
    """
  )
  fun getAllAsc(): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from artist
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE DESC
    """
  )
  fun getAllDesc(): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from artist
      order by
        CASE
          WHEN LOWER(artist.artist) LIKE 'the %' THEN SUBSTR(artist.artist, 5)
          ELSE artist.artist
        END COLLATE NOCASE ASC
    """
  )
  fun all(): List<ArtistEntity>

  @Query(
    """
      select * from $ALBUM_ARTISTS
      order by $ARTIST_KEY COLLATE NOCASE ASC
    """
  )
  fun getAlbumArtistsAsc(): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from $ALBUM_ARTISTS
      order by $ARTIST_KEY COLLATE NOCASE DESC
    """
  )
  fun getAlbumArtistsDesc(): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from $GENRE_ALBUM_ARTISTS
      order by $ARTIST_KEY COLLATE NOCASE ASC
    """
  )
  fun getAlbumArtistsByGenreAsc(genreId: Long): PagingSource<Int, ArtistEntity>

  @Query(
    """
      select * from $GENRE_ALBUM_ARTISTS
      order by $ARTIST_KEY COLLATE NOCASE DESC
    """
  )
  fun getAlbumArtistsByGenreDesc(genreId: Long): PagingSource<Int, ArtistEntity>

  @Query("select * from artist where id = :id")
  fun getById(id: Long): ArtistEntity?
}
