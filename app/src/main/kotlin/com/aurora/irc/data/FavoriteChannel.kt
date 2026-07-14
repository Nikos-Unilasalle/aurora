package com.aurora.irc.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A channel the user pinned in the channel browser. */
@Entity(tableName = "favorite_channels")
data class FavoriteChannel(
    @PrimaryKey val channel: String,
    val addedAt: Long,
)
