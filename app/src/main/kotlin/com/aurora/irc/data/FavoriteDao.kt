package com.aurora.irc.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {

    @Query("SELECT * FROM favorite_channels ORDER BY addedAt DESC")
    fun all(): Flow<List<FavoriteChannel>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(favorite: FavoriteChannel)

    @Query("DELETE FROM favorite_channels WHERE channel = :channel")
    suspend fun remove(channel: String)
}
