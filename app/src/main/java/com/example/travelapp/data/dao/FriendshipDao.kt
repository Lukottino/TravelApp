package com.example.travelapp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.travelapp.data.model.Friendship
import com.example.travelapp.data.model.LeaderboardEntry
import com.example.travelapp.data.model.User
import kotlinx.coroutines.flow.Flow

@Dao
interface FriendshipDao {

    @Insert
    suspend fun insert(friendship: Friendship)

    @Query("""
        SELECT u.* FROM users u
        INNER JOIN friendships f ON u.id = f.friendId
        WHERE f.userId = :userId
        ORDER BY u.name ASC
    """)
    fun getFriends(userId: Int): Flow<List<User>>

    @Query("""
        SELECT COUNT(*) FROM friendships
        WHERE userId = :userId AND friendId = :friendId
    """)
    suspend fun areFriends(userId: Int, friendId: Int): Int

    @Query("DELETE FROM friendships WHERE (userId = :userId AND friendId = :friendId) OR (userId = :friendId AND friendId = :userId)")
    suspend fun removeFriendship(userId: Int, friendId: Int)

    // conteggio amici: serve per il badge "Socievole"
    @Query("SELECT COUNT(*) FROM friendships WHERE userId = :userId")
    suspend fun countFriends(userId: Int): Int

    // classifica: l'utente stesso + i suoi amici, ordinati per punti.
    // LEFT JOIN su user_stats con COALESCE: chi non ha ancora stats compare con 0 punti / livello 1
    @Query("""
        SELECT u.id AS userId, u.name AS name, u.profileImageUri AS profileImageUri,
               COALESCE(s.points, 0) AS points, COALESCE(s.level, 1) AS level
        FROM users u
        LEFT JOIN user_stats s ON s.userId = u.id
        WHERE u.id = :userId
           OR u.id IN (SELECT friendId FROM friendships WHERE userId = :userId)
        ORDER BY points DESC, u.name ASC
    """)
    fun getLeaderboard(userId: Int): Flow<List<LeaderboardEntry>>
}