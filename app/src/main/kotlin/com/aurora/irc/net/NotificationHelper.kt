package com.aurora.irc.net

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.aurora.irc.BubbleActivity
import com.aurora.irc.MainActivity
import com.aurora.irc.R
import kotlin.math.abs

/**
 * Builds conversation notifications: MessagingStyle, generated avatars,
 * long-lived conversation shortcuts (required for bubbles on API 30+),
 * bubble metadata, and an inline-reply action handled by [ReplyReceiver].
 */
object NotificationHelper {

    const val CHANNEL_MENTIONS = "mentions"
    const val KEY_REPLY = "key_reply"
    const val EXTRA_TARGET = "extra_target"
    const val ACTION_REPLY = "com.aurora.irc.REPLY"

    private const val CONVERSATION_NOTIFICATION_ID = 2
    private const val STYLE_HISTORY = 8
    private const val AVATAR_SIZE_PX = 128
    private const val BUBBLE_HEIGHT_DP = 600

    /**
     * Post (or refresh) the conversation notification for [target] from
     * current repository state. [pendingReply] is appended as our own message
     * so an inline reply shows instantly even before the server echo.
     */
    fun postConversation(context: Context, target: String, pendingReply: String? = null) {
        if (!canNotify(context)) return

        val state = IrcRepository.ui.value
        val myNick = state.nick.ifEmpty { "moi" }
        val me = Person.Builder().setName(myNick).setKey("me").build()

        val style = NotificationCompat.MessagingStyle(me)
            .setGroupConversation(target.startsWith("#"))
            .setConversationTitle(if (target.startsWith("#")) target else null)

        val lines = state.linesByTarget[target].orEmpty()
            .filterNot { it.isSystem }
            .takeLast(STYLE_HISTORY)
        lines.forEach { line ->
            val sender = if (line.isSelf) me else personFor(line.sender)
            style.addMessage(line.text, line.at.toEpochMilli(), sender)
        }
        pendingReply?.let { style.addMessage(it, System.currentTimeMillis(), me) }
        if (style.messages.isEmpty()) return

        pushConversationShortcut(context, target)

        val notification = NotificationCompat.Builder(context, CHANNEL_MENTIONS)
            .setSmallIcon(R.drawable.ic_notification)
            .setStyle(style)
            .setShortcutId(shortcutId(target))
            .setBubbleMetadata(bubbleMetadata(context, target))
            .addAction(replyAction(context, target))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            // Hide message content on the lock screen; show a redacted line.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(redactedPublicVersion(context, target))
            .setOnlyAlertOnce(pendingReply != null)
            .build()

        NotificationManagerCompat.from(context)
            .notify(target, CONVERSATION_NOTIFICATION_ID, notification)
    }

    // --- Building blocks ----------------------------------------------------------

    /** Lock-screen face: shows there's activity, not who or what was said. */
    private fun redactedPublicVersion(context: Context, target: String): android.app.Notification =
        NotificationCompat.Builder(context, CHANNEL_MENTIONS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Aurora")
            .setContentText(if (target.startsWith("#")) "Nouvelle mention" else "Nouveau message privé")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

    private fun replyAction(context: Context, target: String): NotificationCompat.Action {
        val remoteInput = RemoteInput.Builder(KEY_REPLY).setLabel("Répondre").build()
        val intent = Intent(context, ReplyReceiver::class.java)
            .setAction(ACTION_REPLY)
            .putExtra(EXTRA_TARGET, target)
        val pending = PendingIntent.getBroadcast(
            context,
            requestCodeFor(target),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return NotificationCompat.Action.Builder(0, "Répondre", pending)
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(true)
            .build()
    }

    private fun bubbleMetadata(
        context: Context,
        target: String,
    ): NotificationCompat.BubbleMetadata {
        val intent = Intent(context, BubbleActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(conversationUri(target))
        val pending = PendingIntent.getActivity(
            context,
            requestCodeFor(target),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return NotificationCompat.BubbleMetadata.Builder(pending, avatarIcon(target))
            .setDesiredHeight(BUBBLE_HEIGHT_DP)
            .setSuppressNotification(false)
            .build()
    }

    /** Long-lived dynamic shortcut: the OS conversation/bubble anchor. */
    private fun pushConversationShortcut(context: Context, target: String) {
        val shortcut = ShortcutInfoCompat.Builder(context, shortcutId(target))
            .setShortLabel(target)
            .setLongLived(true)
            .setIcon(avatarIcon(target))
            .setPerson(personFor(target))
            .setIntent(
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .setData(conversationUri(target)),
            )
            .build()
        ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
    }

    private fun personFor(name: String): Person = Person.Builder()
        .setName(name)
        .setKey(name)
        .setIcon(avatarIcon(name))
        .build()

    /** Round avatar: pastel disc in the nick's hue + white initial. */
    private fun avatarIcon(name: String): IconCompat {
        val size = AVATAR_SIZE_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val hue = (abs(name.lowercase().hashCode()) % 360).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.color = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.80f))
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)

        paint.color = android.graphics.Color.WHITE
        paint.textSize = size * 0.5f
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        val initial = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#"
        val centerY = size / 2f - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(initial, size / 2f, centerY, paint)

        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun conversationUri(target: String): Uri =
        Uri.parse("aurora://conversation/${Uri.encode(target)}")

    private fun shortcutId(target: String): String = "conv_$target"

    private fun requestCodeFor(target: String): Int = abs(target.hashCode())

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
}
