package com.kelsos.mbrc.core.data.radio

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface RadioStationDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  fun insertAll(list: List<RadioStationEntity>)

  @Query("select * from radio_station")
  fun getAll(): PagingSource<Int, RadioStationEntity>

  @Query("select * from radio_station")
  fun all(): List<RadioStationEntity>

  @Query("select * from radio_station where name like '%' || :term || '%' ")
  fun search(term: String): PagingSource<Int, RadioStationEntity>

  @Query("select count(*) from radio_station")
  fun count(): Long

  @Query("SELECT MAX(:now, COALESCE(MAX(date_added), 0) + 1) FROM radio_station")
  fun nextRefreshMarker(now: Long): Long

  @Query("delete from radio_station where date_added != :added")
  fun removePreviousEntries(added: Long)

  @Query("select * from radio_station where id = :id")
  fun getById(id: Long): RadioStationEntity?
}
