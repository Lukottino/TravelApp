package com.example.travelapp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.travelapp.data.model.UserStats
import kotlinx.coroutines.flow.Flow

@Dao
interface UserStatsDao {

    // IGNORE: inserire due volte lo stesso userId non fa nulla -> usabile come "assicura che la riga esista"
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(stats: UserStats)

    @Update
    suspend fun update(stats: UserStats)

    @Query("SELECT * FROM user_stats WHERE userId = :userId")
    fun getStats(userId: Int): Flow<UserStats?>

    // lettura one-shot: serve alla logica che somma i punti dopo un'azione
    @Query("SELECT * FROM user_stats WHERE userId = :userId")
    suspend fun getStatsOnce(userId: Int): UserStats?
}
