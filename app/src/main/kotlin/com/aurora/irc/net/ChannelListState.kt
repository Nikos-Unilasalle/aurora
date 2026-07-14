package com.aurora.irc.net

/** One row in the server channel browser. */
data class ChannelInfo(
    val channel: String,
    val users: Int,
    val topic: String,
)

/** State of a LIST request: accumulating items until the server sends 323. */
data class ChannelListState(
    val loading: Boolean = false,
    val items: List<ChannelInfo> = emptyList(),
    val lastQuery: String = "",
)
