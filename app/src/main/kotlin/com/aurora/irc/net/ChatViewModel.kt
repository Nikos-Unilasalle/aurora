package com.aurora.irc.net

import androidx.lifecycle.ViewModel
import com.aurora.irc.IrcEvent
import com.aurora.irc.data.FavoriteChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin facade over [IrcRepository] for Compose.
 *
 * All connection state and logic live in the repository (kept alive by
 * [IrcForegroundService]); this class only adapts it to the ViewModel API so
 * screens survive configuration changes without special handling.
 */
class ChatViewModel : ViewModel() {

    val ui: StateFlow<ChatUiState> = IrcRepository.ui
    val channelList: StateFlow<ChannelListState> = IrcRepository.channelList
    val whois: SharedFlow<IrcEvent.Whois> = IrcRepository.whois
    val favorites: Flow<List<FavoriteChannel>> = IrcRepository.favorites
    val mentionInbox: StateFlow<List<MentionItem>> = IrcRepository.mentionInbox
    val digest: StateFlow<List<DigestEntry>> = IrcRepository.digest

    fun connect(
        nick: String,
        firstChannel: String,
        saslAccount: String? = null,
        saslPassword: String? = null,
    ) = IrcRepository.connect(nick, firstChannel, saslAccount, saslPassword)

    fun disconnect() = IrcRepository.disconnect()
    fun sendTyping(state: com.aurora.irc.TypingState) = IrcRepository.sendTyping(state)
    fun selectTarget(target: String) = IrcRepository.selectTarget(target)
    fun openConversation(target: String) = IrcRepository.openConversation(target)
    fun send(input: String) = IrcRepository.send(input)
    fun sendInput(text: String, replyTo: String?) = IrcRepository.sendInput(text, replyTo)
    fun toggleReaction(target: String, msgid: String, emoji: String) =
        IrcRepository.toggleReaction(target, msgid, emoji)
    fun setTopic(channel: String, topic: String) = IrcRepository.setTopic(channel, topic)
    fun leaveTarget(target: String) = IrcRepository.leaveTarget(target)

    fun requestChannelList(elist: String? = null) = IrcRepository.requestChannelList(elist)
    fun requestWhois(nick: String) = IrcRepository.requestWhois(nick)
    fun refreshMembers(channel: String) = IrcRepository.refreshMembers(channel)
    fun toggleFavorite(channel: String, isFavorite: Boolean) =
        IrcRepository.toggleFavorite(channel, isFavorite)

    suspend fun searchMessages(query: String): List<SearchResult> =
        IrcRepository.searchMessages(query)

    fun openChannel(channel: String) = IrcRepository.send("/join $channel")

    fun markAllMentionsRead() = IrcRepository.markAllMentionsRead()
    fun clearDigest() = IrcRepository.clearDigest()
    fun clearError() = IrcRepository.clearError()
}
