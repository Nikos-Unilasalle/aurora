package com.aurora.irc.net

import androidx.lifecycle.ViewModel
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

    fun connect(nick: String, firstChannel: String) = IrcRepository.connect(nick, firstChannel)

    fun disconnect() = IrcRepository.disconnect()

    fun selectTarget(target: String) = IrcRepository.selectTarget(target)

    fun send(input: String) = IrcRepository.send(input)
}
