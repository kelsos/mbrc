package com.kelsos.mbrc.core.data.library.album

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.kelsos.mbrc.core.data.library.ARTIST_KEY
import com.kelsos.mbrc.core.data.library.SECTION_COUNTS
import com.kelsos.mbrc.core.data.library.SECTION_ORDER
import com.kelsos.mbrc.core.data.library.SectionCount
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {
  @Query(
    """
    $SECTION_COUNTS
    SELECT album AS sortKey FROM (
      SELECT CASE WHEN album = '' THEN '' ELSE artist END AS artist, album FROM album
      GROUP BY CASE WHEN album = '' THEN '' ELSE artist END, album)
    $SECTION_ORDER
    """
  )
  fun nameSections(): Flow<List<SectionCount>>

  @Query(
    """
    $SECTION_COUNTS
    SELECT $ARTIST_KEY AS sortKey FROM (
      SELECT CASE WHEN album = '' THEN '' ELSE artist END AS artist, album FROM album
      GROUP BY CASE WHEN album = '' THEN '' ELSE artist END, album)
    $SECTION_ORDER
    """
  )
  fun artistSections(): Flow<List<SectionCount>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  fun insert(list: List<AlbumEntity>)

  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY album COLLATE NOCASE ASC
    """
  )
  fun getAll(): PagingSource<Int, AlbumEntity>

  // Sort by album name ASC
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY album COLLATE NOCASE ASC
    """
  )
  fun getAllByNameAsc(): PagingSource<Int, AlbumEntity>

  // Sort by album name DESC
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY album COLLATE NOCASE DESC
    """
  )
  fun getAllByNameDesc(): PagingSource<Int, AlbumEntity>

  // Sort by artist ASC (ignoring "The" prefix)
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY
      CASE
        WHEN LOWER(CASE WHEN album = '' THEN '' ELSE artist END) LIKE 'the %'
        THEN SUBSTR(CASE WHEN album = '' THEN '' ELSE artist END, 5)
        ELSE CASE WHEN album = '' THEN '' ELSE artist END
      END COLLATE NOCASE ASC,
      album COLLATE NOCASE ASC
    """
  )
  fun getAllByArtistAsc(): PagingSource<Int, AlbumEntity>

  // Sort by artist DESC (ignoring "The" prefix)
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY
      CASE
        WHEN LOWER(CASE WHEN album = '' THEN '' ELSE artist END) LIKE 'the %'
        THEN SUBSTR(CASE WHEN album = '' THEN '' ELSE artist END, 5)
        ELSE CASE WHEN album = '' THEN '' ELSE artist END
      END COLLATE NOCASE DESC,
      album COLLATE NOCASE ASC
    """
  )
  fun getAllByArtistDesc(): PagingSource<Int, AlbumEntity>

  // Search by album name ASC
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    WHERE album LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY album COLLATE NOCASE ASC
    """
  )
  fun searchByNameAsc(term: String): PagingSource<Int, AlbumEntity>

  // Search by album name DESC
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    WHERE album LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY album COLLATE NOCASE DESC
    """
  )
  fun searchByNameDesc(term: String): PagingSource<Int, AlbumEntity>

  // Search by artist ASC (ignoring "The" prefix)
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    WHERE album LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY
      CASE
        WHEN LOWER(CASE WHEN album = '' THEN '' ELSE artist END) LIKE 'the %'
        THEN SUBSTR(CASE WHEN album = '' THEN '' ELSE artist END, 5)
        ELSE CASE WHEN album = '' THEN '' ELSE artist END
      END COLLATE NOCASE ASC,
      album COLLATE NOCASE ASC
    """
  )
  fun searchByArtistAsc(term: String): PagingSource<Int, AlbumEntity>

  // Search by artist DESC (ignoring "The" prefix)
  @Query(
    """
    SELECT
      CASE WHEN album = '' THEN '' ELSE artist END AS artist,
      album,
      MIN(date_added) AS date_added,
      MIN(id) AS id,
      NULL AS cover
    FROM album
    WHERE album LIKE '%' || :term || '%' OR artist LIKE '%' || :term || '%'
    GROUP BY
      CASE WHEN album = '' THEN '' ELSE artist END,
      album
    ORDER BY
      CASE
        WHEN LOWER(CASE WHEN album = '' THEN '' ELSE artist END) LIKE 'the %'
        THEN SUBSTR(CASE WHEN album = '' THEN '' ELSE artist END, 5)
        ELSE CASE WHEN album = '' THEN '' ELSE artist END
      END COLLATE NOCASE DESC,
      album COLLATE NOCASE ASC
    """
  )
  fun searchByArtistDesc(term: String): PagingSource<Int, AlbumEntity>

  @Query("select count(*) from album")
  fun count(): Long

  @Query("select * from album")
  fun all(): List<AlbumEntity>

  @Query("SELECT MAX(:now, COALESCE(MAX(date_added), 0) + 1) FROM album")
  fun nextRefreshMarker(now: Long): Long

  @Query("delete from album where date_added < :added")
  fun removePreviousEntries(added: Long)

  // Get albums by artist sorted by album name ASC
  @Query(
    """
        SELECT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        WHERE track.artist = :artist OR track.album_artist = :artist
        GROUP BY album.id
        ORDER BY album.album COLLATE NOCASE ASC
    """
  )
  fun getAlbumsByArtistByNameAsc(artist: String): PagingSource<Int, AlbumEntity>

  // Get albums by artist sorted by album name DESC
  @Query(
    """
        SELECT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        WHERE track.artist = :artist OR track.album_artist = :artist
        GROUP BY album.id
        ORDER BY album.album COLLATE NOCASE DESC
    """
  )
  fun getAlbumsByArtistByNameDesc(artist: String): PagingSource<Int, AlbumEntity>

  @Query("select album, artist, cover as hash from album")
  fun getCovers(): List<AlbumCover>

  @Query("select count(*) from album where cover is not null")
  fun coverCount(): Long

  @Query("update album set cover = :cover where artist = :artist and album = :album")
  fun updateCover(artist: String, album: String, cover: String)

  @Transaction
  fun updateCovers(updated: List<AlbumCover>) {
    for ((artist, album, hash) in updated) {
      if (hash.isNullOrEmpty()) {
        continue
      }
      updateCover(
        artist = artist.orEmpty(),
        album = album.orEmpty(),
        cover = hash
      )
    }
  }

  @Query("select * from album where id = :id")
  fun getById(id: Long): AlbumEntity?

  @Query(
    """
        SELECT DISTINCT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        INNER JOIN genre ON genre.genre = track.genre
        WHERE genre.id = :genreId
        GROUP BY album.id
        ORDER BY album.album COLLATE NOCASE ASC
    """
  )
  fun getAlbumsByGenre(genreId: Long): PagingSource<Int, AlbumEntity>

  // Get albums by genre sorted by album name ASC
  @Query(
    """
        SELECT DISTINCT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        INNER JOIN genre ON genre.genre = track.genre
        WHERE genre.id = :genreId
        GROUP BY album.id
        ORDER BY album.album COLLATE NOCASE ASC
    """
  )
  fun getAlbumsByGenreByNameAsc(genreId: Long): PagingSource<Int, AlbumEntity>

  // Get albums by genre sorted by album name DESC
  @Query(
    """
        SELECT DISTINCT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        INNER JOIN genre ON genre.genre = track.genre
        WHERE genre.id = :genreId
        GROUP BY album.id
        ORDER BY album.album COLLATE NOCASE DESC
    """
  )
  fun getAlbumsByGenreByNameDesc(genreId: Long): PagingSource<Int, AlbumEntity>

  // Get albums by genre sorted by artist ASC (ignoring "The" prefix)
  @Query(
    """
        SELECT DISTINCT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        INNER JOIN genre ON genre.genre = track.genre
        WHERE genre.id = :genreId
        GROUP BY album.id
        ORDER BY
          CASE
            WHEN LOWER(album.artist) LIKE 'the %' THEN SUBSTR(album.artist, 5)
            ELSE album.artist
          END COLLATE NOCASE ASC,
          album.album COLLATE NOCASE ASC
    """
  )
  fun getAlbumsByGenreByArtistAsc(genreId: Long): PagingSource<Int, AlbumEntity>

  // Get albums by genre sorted by artist DESC (ignoring "The" prefix)
  @Query(
    """
        SELECT DISTINCT album.artist AS artist, album.album AS album,
        album.date_added AS date_added, album.id AS id, album.cover AS cover
        FROM album
        INNER JOIN track ON album.album = track.album AND track.album_artist = album.artist
        INNER JOIN genre ON genre.genre = track.genre
        WHERE genre.id = :genreId
        GROUP BY album.id
        ORDER BY
          CASE
            WHEN LOWER(album.artist) LIKE 'the %' THEN SUBSTR(album.artist, 5)
            ELSE album.artist
          END COLLATE NOCASE DESC,
          album.album COLLATE NOCASE ASC
    """
  )
  fun getAlbumsByGenreByArtistDesc(genreId: Long): PagingSource<Int, AlbumEntity>
}
