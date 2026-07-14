package com.aurora.irc.ui.channels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aurora.irc.net.ChannelInfo
import com.aurora.irc.net.ChannelListState
import com.aurora.irc.ui.chat.nickColor
import com.aurora.irc.ui.chat.nickPastel

private enum class Sort { USERS, NAME }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelBrowserScreen(
    state: ChannelListState,
    favorites: Set<String>,
    onBack: () -> Unit,
    onSearch: (elist: String?) -> Unit,
    onJoin: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(Sort.USERS) }

    val shown = remember(state.items, query, sort, favorites) {
        val filtered =
            if (query.isBlank()) state.items
            else state.items.filter {
                it.channel.contains(query, true) || it.topic.contains(query, true)
            }
        when (sort) {
            Sort.USERS -> filtered.sortedByDescending { it.users }
            Sort.NAME -> filtered.sortedBy { it.channel.lowercase() }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Explorer les canaux") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Rechercher un canal…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSearch = {
                        // Push the term to the server as an ELIST mask for a
                        // narrower fetch, and also filter locally as results arrive.
                        onSearch(query.trim().takeIf { it.isNotBlank() }?.let { "*$it*" })
                    },
                ),
            )

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(sort == Sort.USERS, { sort = Sort.USERS }, { Text("Tendances") })
                FilterChip(sort == Sort.NAME, { sort = Sort.NAME }, { Text("A→Z") })
                if (state.loading) {
                    CircularProgressIndicator(
                        Modifier.padding(start = 8.dp).size(18.dp),
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    "${shown.size}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }

            PullToRefreshBox(
                isRefreshing = state.loading,
                onRefresh = {
                    onSearch(query.trim().takeIf { it.isNotBlank() }?.let { "*$it*" })
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.channel }) { info ->
                        ChannelRow(
                            info = info,
                            isFavorite = info.channel in favorites,
                            onJoin = { onJoin(info.channel) },
                            onToggleFavorite = { fav -> onToggleFavorite(info.channel, fav) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    info: ChannelInfo,
    isFavorite: Boolean,
    onJoin: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    info.channel,
                    fontWeight = FontWeight.SemiBold,
                    color = nickColor(info.channel, darkTheme = false),
                    style = MaterialTheme.typography.bodyLarge,
                )
                UserBadge(info.users)
            }
            if (info.topic.isNotBlank()) {
                Text(
                    info.topic,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        IconButton(onClick = { onToggleFavorite(!isFavorite) }) {
            if (isFavorite) {
                Icon(Icons.Filled.Star, contentDescription = "Retirer", tint = MaterialTheme.colorScheme.tertiary)
            } else {
                Icon(Icons.Outlined.StarBorder, contentDescription = "Épingler")
            }
        }
        androidx.compose.material3.TextButton(onClick = onJoin) { Text("Rejoindre") }
    }
}

@Composable
private fun UserBadge(users: Int) {
    androidx.compose.material3.Surface(
        color = nickPastel(users.toString()),
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            "$users",
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = androidx.compose.ui.graphics.Color(0xFF241F35),
        )
    }
}
