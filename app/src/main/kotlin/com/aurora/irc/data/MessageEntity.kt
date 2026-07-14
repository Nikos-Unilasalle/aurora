package com.aurora.irc.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.aurora.irc.ui.chat.ChatLine
import java.time.Instant

/** One persisted chat line. System lines (joins/parts) are not stored. */
@Entity(
    tableName = "messages",
    indices = [
        Index("target", "at"),
        // Replayed history (IRCv3 chathistory) is inserted with IGNORE, so an
        // already-stored line never duplicates in the DB.
        Index(value = ["target", "at", "sender", "text"], unique = true),
    ],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val target: String,
    val sender: String,
    val text: String,
    /** Epoch millis — server-time when available, local otherwise. */
    val at: Long,
    val isSelf: Boolean,
    val isAction: Boolean,
    val isNotice: Boolean,
    val msgid: String? = null,
    val replyTo: String? = null,
)

fun ChatLine.toEntity(target: String): MessageEntity = MessageEntity(
    target = target,
    sender = sender,
    text = text,
    at = at.toEpochMilli(),
    isSelf = isSelf,
    isAction = isAction,
    isNotice = isNotice,
    msgid = msgid,
    replyTo = replyTo,
)

fun MessageEntity.toChatLine(runtimeId: Long): ChatLine = ChatLine(
    id = runtimeId,
    sender = sender,
    text = text,
    at = Instant.ofEpochMilli(at),
    isSelf = isSelf,
    isAction = isAction,
    isNotice = isNotice,
    msgid = msgid,
    replyTo = replyTo,
)
