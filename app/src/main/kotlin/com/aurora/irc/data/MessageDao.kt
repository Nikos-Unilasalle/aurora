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

    /**
     * Full-text search across all stored messages. [query] is an FTS MATCH
     * expression (callers append '*' for prefix search). Newest first.
     */
    @Query(
        "SELECT m.* FROM messages m JOIN messages_fts f ON m.id = f.docid " +
            "WHERE messages_fts MATCH :query ORDER BY m.at DESC LIMIT :limit",
    )
    suspend fun search(query: String, limit: Int): List<MessageEntity>
}
