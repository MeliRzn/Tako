package com.tako.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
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
        scope.launch { runCatching { PushRegistration.refreshIfSignedIn(applicationContext) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        // The backend's notification inbox is authoritative. Push payloads contain only opaque routing IDs.
        val kind = message.data["kind"].orEmpty()
        val callId = message.data["call"].orEmpty()
        val noticeId = message.data["notice"].orEmpty()
        val channelId = message.data["channel"].orEmpty()
        val title = "TAKO"
        val body = if (kind == "incoming_call") "Ligação recebida" else "Você tem uma nova notificação"
        val uri = Uri.Builder().scheme("tako").authority("sync").apply {
            if (callId.isNotBlank()) appendQueryParameter("call", callId)
            if (noticeId.isNotBlank()) appendQueryParameter("notice", noticeId)
            if (channelId.isNotBlank()) appendQueryParameter("channel", channelId)
        }.build()
        val intent = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
        val pending = PendingIntent.getActivity(this, ids.incrementAndGet(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(body)
            .setCategory(if (kind == "incoming_call") NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true).setContentIntent(pending).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Mensagens e atividades", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            NotificationManagerCompat.from(this).notify(ids.incrementAndGet(), notification)
        }
    }

    companion object {
        private const val CHANNEL = "tako_activity"
        private val ids = AtomicInteger(1000)
    }
}
