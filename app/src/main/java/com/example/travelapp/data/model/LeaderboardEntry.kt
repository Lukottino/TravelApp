package com.example.travelapp.data.model

// riga della classifica: risultato della query che unisce users e user_stats
// non e' una @Entity, e' solo il tipo di ritorno di una query con JOIN
data class LeaderboardEntry(
    val userId: Int,
    val name: String,
    val profileImageUri: String?,
    val points: Int,
    val level: Int
)
