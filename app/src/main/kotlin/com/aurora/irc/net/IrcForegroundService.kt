package com.aurora.irc.net

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aurora.irc.ConnectionState
import com.aurora.irc.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the IRC socket alive while the app is backgrounded.
 *
 * Shows a persistent low-priority status notification (required for a
 * foreground service) and fires heads-up notifications for mentions/DMs when
 * the Activity isn't visible. The connection itself lives in [IrcRepository];
 * this service only pins the process and mirrors state into notifications.
 */
class IrcForegroundService : Service() {

    private companion object {
        const val CHANNEL_STATUS = "connection_status"
        const val CHANNEL_MENTIONS = "mentions"
        const val NOTIFICATION_ID_STATUS = 1
        const val ACTION_DISCONNECT = "com.aurora.irc.DISCONNECT"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mentionId = 1000

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            IrcRepository.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }

        // Restarted by the system with no live session? Nothing to keep alive.
        if (IrcRepository.ui.value.phase != Phase.CHAT && intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID_STATUS, buildStatusNotification(IrcRepository.ui.value))
        observeState()
        observeMentions()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // --- Observation ------------------------------------------------------------

    private fun observeState() {
        scope.launch {
            var lastText: String? = null
            IrcRepository.ui.collectLatest { state ->
                if (state.phase != Phase.CHAT) {
                    stopSelf()
                    return@collectLatest
                }
                // State updates on every chat line; only re-post when the
                // visible status text actually changed.
                val text = statusText(state)
                if (text != lastText) {
                    lastText = text
                    notifyIfAllowed(NOTIFICATION_ID_STATUS, buildStatusNotification(state))
                }
            }
        }
    }

    private fun observeMentions() {
        scope.launch {
            IrcRepository.mentions.collect { mention ->
                if (!IrcRepository.isAppVisible) postMentionNotification(mention)
            }
        }
    }

    // --- Notifications ------------------------------------------------------------

    private fun createChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_STATUS,
                "Connexion",
                NotificationManager.IMPORTANCE_MIN,
            ).apply { description = "État de la connexion IRC" },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MENTIONS,
                "Mentions",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = "Quelqu'un vous mentionne ou vous écrit" },
        )
    }

    private fun statusText(state: ChatUiState): String {
        val channels = state.targets.count { it.startsWith("#") }
        return when (state.connection) {
            ConnectionState.CONNECTED ->
                "Connecté · ${state.nick} · $channels ${if (channels > 1) "canaux" else "canal"}"
            ConnectionState.CONNECTING -> "Connexion à Libera.Chat…"
            ConnectionState.RECONNECTING -> "Reconnexion…"
            ConnectionState.REGISTERING -> "Enregistrement…"
            ConnectionState.DISCONNECTED -> "Hors ligne"
        }
    }

    private fun buildStatusNotification(state: ChatUiState): android.app.Notification {
        val text = statusText(state)

        val disconnectIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, IrcForegroundService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Aurora")
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Se déconnecter", disconnectIntent)
            .build()
    }

    private fun postMentionNotification(mention: Mention) {
        val notification = NotificationCompat.Builder(this, CHANNEL_MENTIONS)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("${mention.sender} · ${mention.target}")
            .setContentText(mention.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mention.text))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        notifyIfAllowed(mentionId++, notification)
    }

    private fun notifyIfAllowed(id: Int, notification: android.app.Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(this).notify(id, notification)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )
}
