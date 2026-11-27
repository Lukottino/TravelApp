package com.example.travelapp.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.travelapp.data.model.Badge
import com.example.travelapp.data.model.UserBadge
import kotlinx.coroutines.flow.Flow

@Dao
interface UserBadgeDao {

    // ritorna il rowId inserito, oppure -1 se il badge era gia' posseduto (IGNORE) -> cosi' sappiamo se e' NUOVO
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUserBadge(userBadge: UserBadge): Long

    @Query("SELECT badges.* FROM user_badges JOIN badges ON badgeId = badges.id WHERE userId = :userId")
    fun getBadgesForUser(userId: Int) : Flow<List<Badge>>

    // id dei badge gia' posseduti: serve al ricalcolo per riaccreditare i bonus dei badge gia' sbloccati
    @Query("SELECT badgeId FROM user_badges WHERE userId = :userId")
    suspend fun getEarnedBadgeIds(userId: Int): List<Int>
}