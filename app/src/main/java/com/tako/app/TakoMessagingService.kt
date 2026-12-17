package com.tako.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.tako.app.data.remote.PushRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

class TakoMessagingService : FirebaseMessagingService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        scope.launch { runCatching { PushRegistration.refreshIfSignedIn(applicationContext, token) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        // Notification body stays generic; authenticated Tako API remains the source of truth.
        val data = message.data
        val kind = data["kind"].orEmpty()
        val call = kind == "incoming_call"
        val noticeId = data["notice"].orEmpty()
        val callId = data["call"].orEmpty()
        val channelId = data["channel"].orEmpty()
        val notificationChannel = when {
            call -> CHANNEL_CALLS
            kind in setOf("friend", "follow", "follow_request", "friend_request", "social") -> CHANNEL_SOCIAL
            kind in setOf("dm", "reply", "mention", "message") -> CHANNEL_MESSAGES
            else -> CHANNEL_SYSTEM
        }
        val deepLink = Uri.Builder().scheme("tako").authority("sync").apply {
            if (callId.isNotBlank()) appendQueryParameter("call", callId)
            if (noticeId.isNotBlank()) appendQueryParameter("notice", noticeId)
            if (channelId.isNotBlank()) appendQueryParameter("channel", channelId)
        }.build()
        val intent = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(deepLink)
        val pending = PendingIntent.getActivity(this, ids.incrementAndGet(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, notificationChannel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("TAKO")
            .setContentText(if (call) "Ligação recebida" else "Você tem uma nova notificação")
            .setCategory(if (call) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(if (call) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
            .build()
        ensureNotificationChannels()
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            NotificationManagerCompat.from(this).notify(ids.incrementAndGet(), notification)
        }
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val notificationSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val callSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val notificationAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val callAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        listOf(
            NotificationChannel(CHANNEL_MESSAGES, "Mensagens", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(notificationSound, notificationAudio)
                enableVibration(true)
            },
            NotificationChannel(CHANNEL_SOCIAL, "Social", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(notificationSound, notificationAudio)
                enableVibration(true)
            },
            NotificationChannel(CHANNEL_CALLS, "Chamadas", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(callSound, callAudio)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CHANNEL_SYSTEM, "Sistema", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(notificationSound, notificationAudio)
                enableVibration(true)
            }
        ).forEach(manager::createNotificationChannel)
    }

    companion object {
        private const val CHANNEL_MESSAGES = "tako_messages_v2"
        private const val CHANNEL_SOCIAL = "tako_social_v2"
        private const val CHANNEL_CALLS = "tako_calls_v2"
        private const val CHANNEL_SYSTEM = "tako_system_v2"
        private val ids = AtomicInteger(1000)
    }
}
