package com.aurora.irc.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MessageDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity)

    /** Most recent lines of a conversation strictly before [before] (epoch ms). */
    @Query(
        "SELECT * FROM messages WHERE target = :target AND at < :before " +
            "ORDER BY at DESC, id DESC LIMIT :limit",
    )
    suspend fun recentBefore(target: String, before: Long, limit: Int): List<MessageEntity>

    /** Drop lines older than [cutoff] (epoch ms) to keep the DB bounded. */
    @Query("DELETE FROM messages WHERE at < :cutoff")
    suspend fun prune(cutoff: Long)
}
