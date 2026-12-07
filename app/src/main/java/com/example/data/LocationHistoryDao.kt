package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationHistoryDao {
    @Query("SELECT * FROM location_history ORDER BY timestamp DESC")
    fun getAllLocations(): Flow<List<LocationHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocation(location: LocationHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(locations: List<LocationHistoryEntity>)

    @Update
    suspend fun updateLocation(location: LocationHistoryEntity)

    @Query("DELETE FROM location_history WHERE id = :id")
    suspend fun deleteLocationById(id: Int)

    @Query("DELETE FROM location_history")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(locations: List<LocationHistoryEntity>) {
        deleteAll()
        insertAll(locations)
    }

    @Query("SELECT * FROM location_history WHERE name = :name LIMIT 1")
    suspend fun getLocationByName(name: String): LocationHistoryEntity?

    @Query("DELETE FROM location_history WHERE name = :name")
    suspend fun deleteLocationByName(name: String)
}
