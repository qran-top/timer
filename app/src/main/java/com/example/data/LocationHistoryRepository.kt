package com.example.data

import kotlinx.coroutines.flow.Flow

class LocationHistoryRepository(private val dao: LocationHistoryDao) {
    val allLocations: Flow<List<LocationHistoryEntity>> = dao.getAllLocations()

    suspend fun insert(location: LocationHistoryEntity) = dao.insertLocation(location)
    suspend fun insertAll(locations: List<LocationHistoryEntity>) = dao.insertAll(locations)
    suspend fun replaceAll(locations: List<LocationHistoryEntity>) = dao.replaceAll(locations)
    suspend fun update(location: LocationHistoryEntity) = dao.updateLocation(location)
    suspend fun markUsed(id: Int, usedAt: Long = System.currentTimeMillis()) =
        dao.markLocationUsed(id, usedAt)
    suspend fun deleteById(id: Int) = dao.deleteLocationById(id)
}
