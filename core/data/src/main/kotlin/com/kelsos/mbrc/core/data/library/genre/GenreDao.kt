package com.kelsos.mbrc.core.data.library.genre

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.kelsos.mbrc.core.data.library.SECTION_COUNTS
import com.kelsos.mbrc.core.data.library.SECTION_ORDER
import com.kelsos.mbrc.core.data.library.SectionCount
import kotlinx.coroutines.flow.Flow

@Dao
interface GenreDao {
  @Query(
    """
    $SECTION_COUNTS
    SELECT genre AS sortKey FROM genre
    $SECTION_ORDER
    """
  )
  fun genreSections(): Flow<List<SectionCount>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  fun insertAll(list: List<GenreEntity>)

  @Update
  fun update(list: List<GenreEntity>)

  @Query("select * from genre order by genre collate nocase asc")
  fun getAllAsc(): PagingSource<Int, GenreEntity>

  @Query("select * from genre order by genre collate nocase desc")
  fun getAllDesc(): PagingSource<Int, GenreEntity>

  @Query("select * from genre order by genre collate nocase")
  fun all(): List<GenreEntity>

  @Query("select id, genre from genre order by genre collate nocase")
  fun genres(): List<Genre>

  @Query(
    """
    select * from genre
    where genre like '%' || :term || '%'
    order by genre collate nocase asc
    """
  )
  fun searchAsc(term: String): PagingSource<Int, GenreEntity>

  @Query(
    """
    select * from genre
    where genre like '%' || :term || '%'
    order by genre collate nocase desc
    """
  )
  fun searchDesc(term: String): PagingSource<Int, GenreEntity>

  @Query("select count(*) from genre")
  fun count(): Long

  @Query("SELECT MAX(:now, COALESCE(MAX(date_added), 0) + 1) FROM genre")
  fun nextRefreshMarker(now: Long): Long

  @Query("delete from genre where date_added < :added")
  fun removePreviousEntries(added: Long)

  @Query("select * from genre where id = :id")
  fun getById(id: Long): GenreEntity?
}
