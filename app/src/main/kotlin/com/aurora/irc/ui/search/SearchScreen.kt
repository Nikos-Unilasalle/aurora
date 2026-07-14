package com.aurora.irc.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aurora.irc.net.SearchResult
import com.aurora.irc.ui.chat.nickColor
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dateFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneId.systemDefault())

private const val DEBOUNCE_MS = 250L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onSearch: suspend (String) -> List<SearchResult>,
    channels: List<Pair<String, Int>>,
    nicks: List<String>,
    onOpenResult: (SearchResult) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenNick: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }

    // Debounce so we don't hit the DB on every keystroke.
    LaunchedEffect(query) {
        delay(DEBOUNCE_MS)
        results = onSearch(query)
    }

    val q = query.trim()
    val channelHits = remember(q, channels) {
        if (q.length < 2) emptyList()
        else channels.filter { it.first.contains(q, true) }.take(20)
    }
    val nickHits = remember(q, nicks) {
        if (q.length < 2) emptyList()
        else nicks.filter { it.contains(q, true) }.distinct().take(20)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Rechercher") },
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
                placeholder = { Text("Mots dans l'historique…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )

            val nothing = channelHits.isEmpty() && nickHits.isEmpty() && results.isEmpty()
            when {
                q.length < 2 -> Hint("Tape au moins 2 caractères")
                nothing -> Hint("Aucun résultat")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (channelHits.isNotEmpty()) {
                        item { SectionHeader("Canaux") }
                        items(channelHits, key = { "c-${it.first}" }) { (channel, users) ->
                            SimpleRow(channel, "$users membres") { onOpenChannel(channel) }
                        }
                    }
                    if (nickHits.isNotEmpty()) {
                        item { SectionHeader("Pseudos") }
                        items(nickHits, key = { "n-$it" }) { nick ->
                            SimpleRow(nick, "message privé") { onOpenNick(nick) }
                        }
                    }
                    if (results.isNotEmpty()) {
                        item { SectionHeader("Messages") }
                        items(results, key = { it.line.id }) { result ->
                            ResultRow(result, q) { onOpenResult(result) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(result: SearchResult, query: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                result.target,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = nickColor(result.target, darkTheme = false),
                modifier = Modifier.weight(1f),
            )
            Text(
                dateFmt.format(result.line.at),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Text(
            highlight("${result.line.sender}: ${result.line.text}", query),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun SimpleRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            title,
            fontWeight = FontWeight.SemiBold,
            color = nickColor(title, darkTheme = false),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun Hint(text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = MaterialTheme.colorScheme.outline)
    }
}

private fun highlight(text: String, query: String) = buildAnnotatedString {
    val terms = query.split(Regex("\\s+")).filter { it.length >= 2 }
    var i = 0
    while (i < text.length) {
        val match = terms
            .mapNotNull { term ->
                val idx = text.indexOf(term, i, ignoreCase = true)
                if (idx >= 0) idx to term.length else null
            }
            .minByOrNull { it.first }
        if (match == null) {
            append(text.substring(i))
            break
        }
        append(text.substring(i, match.first))
        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) {
            append(text.substring(match.first, match.first + match.second))
        }
        i = match.first + match.second
    }
}
