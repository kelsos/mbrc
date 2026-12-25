package com.kelsos.mbrc.core.data.library.track

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.kelsos.mbrc.core.data.library.ALBUM_ARTIST_KEY
import com.kelsos.mbrc.core.data.library.SECTION_COUNTS
import com.kelsos.mbrc.core.data.library.SECTION_ORDER
import com.kelsos.mbrc.core.data.library.SectionCount
import com.kelsos.mbrc.core.data.library.TRACK_ARTIST_KEY
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
  @Query(
    """
    $SECTION_COUNTS
    SELECT title AS sortKey FROM track
    $SECTION_ORDER
    """
  )
  fun titleSections(): Flow<List<SectionCount>>

  @Query(
    """
    $SECTION_COUNTS
    SELECT $TRACK_ARTIST_KEY AS sortKey FROM track
    $SECTION_ORDER
    """
  )
  fun artistSections(): Flow<List<SectionCount>>

  @Query(
    """
    $SECTION_COUNTS
    SELECT album AS sortKey FROM track
    $SECTION_ORDER
    """
  )
  fun albumSections(): Flow<List<SectionCount>>

  @Query(
    """
    $SECTION_COUNTS
    SELECT $ALBUM_ARTIST_KEY AS sortKey FROM track
    $SECTION_ORDER
    """
  )
  fun albumArtistSections(): Flow<List<SectionCount>>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  fun insertAll(list: List<TrackEntity>)

  @Query(
    """
    select * from track
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAll(): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun all(): List<TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun search(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where album = :album and album_artist = :artist
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAlbumTracks(album: String, artist: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where album = '' and (album_artist = :artist or :artist = '')
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getNonAlbumTracks(artist: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select src from track where genre = :genre
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getGenreTrackPaths(genre: String): List<String>

  @Query(
    """
    select src from track where artist = :artist or album_artist = :artist
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getArtistTrackPaths(artist: String): List<String>

  @Query(
    """
    select src from track
    where album = :album and ((album_artist = :artist or artist = :artist) or :artist = '')
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAlbumTrackPaths(album: String, artist: String): List<String>

  @Query(
    """
    select src from track
    order by album_artist collate nocase asc, album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAllTrackPaths(): List<String>

  @Query("select count(*) from track")
  fun count(): Long

  @Query("delete from track where src in (:paths)")
  fun deletePaths(paths: List<String>)

  @Query("SELECT MAX(:now, COALESCE(MAX(date_added), 0) + 1) FROM track")
  fun nextRefreshMarker(now: Long): Long

  @Query("delete from track where date_added != :added")
  fun removePreviousEntries(added: Long)

  @Query("select src, id from track where src in (:paths)")
  fun findMatchingIds(paths: List<String>): List<TrackPath>

  @Update
  fun update(data: List<TrackEntity>)

  @Query("select * from track where id = :id")
  fun getById(id: Long): TrackEntity?

  @Query("select * from track where src = :path")
  fun getByPath(path: String): TrackEntity?

  // Sorted getAll methods
  @Query("select * from track order by title collate nocase asc")
  fun getAllByTitleAsc(): PagingSource<Int, TrackEntity>

  @Query("select * from track order by title collate nocase desc")
  fun getAllByTitleDesc(): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    order by $TRACK_ARTIST_KEY collate nocase asc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAllByArtistAsc(): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    order by $TRACK_ARTIST_KEY collate nocase desc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAllByArtistDesc(): PagingSource<Int, TrackEntity>

  @Query("select * from track order by album collate nocase asc, disc asc, trackno asc")
  fun getAllByAlbumAsc(): PagingSource<Int, TrackEntity>

  @Query("select * from track order by album collate nocase desc, disc asc, trackno asc")
  fun getAllByAlbumDesc(): PagingSource<Int, TrackEntity>

  // Sorted search methods
  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by title collate nocase asc
    """
  )
  fun searchByTitleAsc(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by title collate nocase desc
    """
  )
  fun searchByTitleDesc(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by $TRACK_ARTIST_KEY collate nocase asc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun searchByArtistAsc(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by $TRACK_ARTIST_KEY collate nocase desc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun searchByArtistDesc(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by album collate nocase asc, disc asc, trackno asc
    """
  )
  fun searchByAlbumAsc(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by album collate nocase desc, disc asc, trackno asc
    """
  )
  fun searchByAlbumDesc(term: String): PagingSource<Int, TrackEntity>

  // Album artist sorting
  @Query(
    """
    select * from track
    order by $ALBUM_ARTIST_KEY collate nocase asc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAllByAlbumArtistAsc(): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    order by $ALBUM_ARTIST_KEY collate nocase desc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getAllByAlbumArtistDesc(): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by $ALBUM_ARTIST_KEY collate nocase asc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun searchByAlbumArtistAsc(term: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track
    where title LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    order by $ALBUM_ARTIST_KEY collate nocase desc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun searchByAlbumArtistDesc(term: String): PagingSource<Int, TrackEntity>

  // Sorted genre methods
  @Query(
    """
    select * from track where genre = :genre
    order by title collate nocase asc
    """
  )
  fun getGenreTracksByTitleAsc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by title collate nocase desc
    """
  )
  fun getGenreTracksByTitleDesc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by $TRACK_ARTIST_KEY collate nocase asc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getGenreTracksByArtistAsc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by $TRACK_ARTIST_KEY collate nocase desc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getGenreTracksByArtistDesc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getGenreTracksByAlbumAsc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by album collate nocase desc, disc asc, trackno asc
    """
  )
  fun getGenreTracksByAlbumDesc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by $ALBUM_ARTIST_KEY collate nocase asc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getGenreTracksByAlbumArtistAsc(genre: String): PagingSource<Int, TrackEntity>

  @Query(
    """
    select * from track where genre = :genre
    order by $ALBUM_ARTIST_KEY collate nocase desc,
      album collate nocase asc, disc asc, trackno asc
    """
  )
  fun getGenreTracksByAlbumArtistDesc(genre: String): PagingSource<Int, TrackEntity>
}
