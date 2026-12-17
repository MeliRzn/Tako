package com.tako.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.tako.app.data.remote.AuthApi
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.PushRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/** FCM is only a wake-up hint. Validate IDs and current call state with the authenticated Go API. */
class TakoMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Firebase may rotate the installation token while the app is backgrounded.
        Thread {
            runCatching { runBlocking(Dispatchers.IO) { PushRegistration.refreshIfSignedIn(applicationContext, token) } }
        }.start()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val kind = data["kind"].orEmpty()
        if (kind.isBlank()) return
        ensureNotificationChannels()
        runCatching {
            runBlocking(Dispatchers.IO) {
                PushRegistration.withValidSession(applicationContext) { auth, accessToken, user ->
                    val api = CommunityApi(auth)
                    when (kind) {
                        "incoming_call" -> showValidatedIncomingCall(api, accessToken, user.id, data)
                        "test" -> showOnce("test:${message.messageId.orEmpty()}", CHANNEL_SYSTEM, null, null, null, "Você tem uma nova notificação")
                        else -> showValidatedNotice(api, accessToken, data)
                    }
                }
            }
        }.onFailure {
            // Fail closed: do not show stale or unvalidated content. Never log token/payload details.
        }
    }

    private suspend fun showValidatedIncomingCall(
        api: CommunityApi,
        accessToken: String,
        userId: String,
        data: Map<String, String>
    ) {
        val callId = data["call"]?.takeIf(String::isNotBlank) ?: return
        // Per the official contract this call push is data-only; it has call/channel, not notice.
        val result = api.getCall(accessToken, callId) as? JSONObject ?: return
        if (result.optString("id") != callId || result.optString("state") != "ringing" || result.optString("callee") != userId) return
        val channelId = result.optString("channel").takeIf(String::isNotBlank) ?: data["channel"]?.takeIf(String::isNotBlank)
        if (channelId.isNullOrBlank()) return
        showOnce("call:$callId", CHANNEL_CALLS, callId, null, channelId, "Ligação recebida")
    }

    private suspend fun showValidatedNotice(api: CommunityApi, accessToken: String, data: Map<String, String>) {
        val noticeId = data["notice"]?.takeIf(String::isNotBlank) ?: return
        val notices = api.notifications(accessToken) as? JSONArray ?: return
        val notice = (0 until notices.length()).asSequence()
            .mapNotNull(notices::optJSONObject)
            .firstOrNull { it.optString("id") == noticeId } ?: return
        val kind = notice.optString("kind", data["kind"].orEmpty())
        val channelId = notice.optString("channel").takeIf(String::isNotBlank)
        val category = when (kind) {
            "friend_request", "friend_accepted", "follow" -> CHANNEL_SOCIAL
            "dm", "reply", "mention" -> CHANNEL_MESSAGES
            else -> CHANNEL_SYSTEM
        }
        showOnce("notice:$noticeId", category, null, noticeId, channelId, "Você tem uma nova notificação")
    }

    private fun showOnce(key: String, channel: String, callId: String?, noticeId: String?, channelId: String?, body: String) {
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        if (!claimDelivery(key)) return
        val deepLink = Uri.Builder().scheme("tako").authority("sync").apply {
            callId?.let { appendQueryParameter("call", it) }
            noticeId?.let { appendQueryParameter("notice", it) }
            channelId?.let { appendQueryParameter("channel", it) }
        }.build()
        val intent = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(deepLink)
        val notificationId = key.hashCode()
        val pending = PendingIntent.getActivity(
            this, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val isCall = channel == CHANNEL_CALLS
        val notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("TAKO")
            .setContentText(body)
            .setCategory(if (isCall) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(if (isCall) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(this).notify(notificationId, notification)
    }

    private fun claimDelivery(key: String): Boolean {
        val preferences = getSharedPreferences("tako_fcm_delivery", MODE_PRIVATE)
        synchronized(preferences) {
            val existing = preferences.getStringSet("seen_ids", emptySet()).orEmpty()
            if (key in existing) return false
            val next = LinkedHashSet(existing)
            next += key
            while (next.size > 128) next.remove(next.first())
            preferences.edit().putStringSet("seen_ids", next).apply()
            return true
        }
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        listOf(
            NotificationChannel(CHANNEL_MESSAGES, "Mensagens", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_SOCIAL, "Social", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_CALLS, "Chamadas", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CHANNEL_SYSTEM, "Sistema", NotificationManager.IMPORTANCE_DEFAULT)
        ).forEach(manager::createNotificationChannel)
    }

    companion object {
        private const val CHANNEL_MESSAGES = "tako_messages"
        private const val CHANNEL_SOCIAL = "tako_social"
        private const val CHANNEL_CALLS = "tako_calls"
        private const val CHANNEL_SYSTEM = "tako_system"
    }
}
