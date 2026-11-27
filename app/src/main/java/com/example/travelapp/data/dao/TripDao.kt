package com.example.travelapp.data.dao

import androidx.lifecycle.LiveData
import androidx.room.*
import com.example.travelapp.data.model.Trip
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {

    @Insert
    suspend fun insertTrip(trip: Trip): Long

    @Update
    suspend fun updateTrip(trip: Trip)

    @Delete
    suspend fun deleteTrip(trip: Trip)

    @Query("SELECT * FROM trips ORDER BY startDate DESC")
    fun getAllTrips(): LiveData<List<Trip>>

    // conteggio viaggi creati dall'utente (owner): serve per il ricalcolo retroattivo dei punti
    @Query("SELECT COUNT(*) FROM trips WHERE userId = :userId")
    suspend fun countTripsByUser(userId: Int): Int

    // destinazioni diverse visitate: serve per il badge "Giramondo"
    @Query("SELECT COUNT(DISTINCT destination) FROM trips WHERE userId = :userId")
    suspend fun countDistinctDestinations(userId: Int): Int

    @Query("SELECT COUNT(DISTINCT destination) FROM trips WHERE userId = :userId")
    fun countDistinctDestinationsFlow(userId: Int): Flow<Int>

    @Query("SELECT * FROM trips WHERE id = :tripId")
    fun getTripById(tripId: Int): LiveData<Trip>

    @Query("""
        SELECT DISTINCT t.* FROM trips t
        LEFT JOIN trip_participants tp ON tp.tripId = t.id
        WHERE t.userId = :userId OR tp.userId = :userId
        ORDER BY t.createdAt DESC
    """)
    fun getTripsForUser(userId: Int): LiveData<List<Trip>>

    @Query("""
        SELECT DISTINCT t.* FROM trips t
        LEFT JOIN trip_participants tp ON tp.tripId = t.id
        WHERE t.userId = :userId OR tp.userId = :userId
        ORDER BY t.createdAt DESC
    """)
    suspend fun getTripsForUserSuspend(userId: Int): List<Trip>

    @Query("""
        SELECT DISTINCT t.* FROM trips t
        LEFT JOIN friendships f ON f.userId = :userId
        WHERE (t.userId = :userId OR t.userId = f.friendId)
          AND t.status != 'DRAFT'
        ORDER BY t.createdAt DESC
    """)
    fun getFeed(userId: Int): LiveData<List<Trip>>
}
