package com.aurora.irc.data

import androidx.room.Entity
import androidx.room.Fts4

/**
 * Full-text mirror of [MessageEntity], kept in sync by Room via the content
 * link. Powers conversation search — MATCH over sender + text.
 */
@Fts4(contentEntity = MessageEntity::class)
@Entity(tableName = "messages_fts")
data class MessageFts(
    val target: String,
    val sender: String,
    val text: String,
)
