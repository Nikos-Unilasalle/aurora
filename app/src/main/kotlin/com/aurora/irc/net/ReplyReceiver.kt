package com.aurora.irc.net

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput

/**
 * Handles inline replies typed straight into a conversation notification.
 *
 * Sends the text through [IrcRepository] and immediately re-posts the
 * notification with the reply appended — that's what dismisses the reply
 * spinner in the shade.
 */
class ReplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NotificationHelper.ACTION_REPLY) return
        val target = intent.getStringExtra(NotificationHelper.EXTRA_TARGET) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(NotificationHelper.KEY_REPLY)
            ?.toString()
            ?.trim()
            .orEmpty()
        if (text.isEmpty()) return

        IrcRepository.sendTo(target, text)
        NotificationHelper.postConversation(context, target, pendingReply = text)
    }
}
