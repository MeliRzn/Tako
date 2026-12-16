package com.tako.app.data.remote

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import com.tako.app.data.local.SecureSessionStore
import kotlinx.coroutines.tasks.await

/** Registers the current FCM installation token against the Tako session; never sends user data to FCM. */
object PushRegistration {
    suspend fun refresh(context: Context, accessToken: String) {
        register(context, accessToken, FirebaseMessaging.getInstance().token.await())
    }

    suspend fun register(context: Context, accessToken: String, fcmToken: String) {
        AuthApi(com.tako.app.BuildConfig.API_BASE_URL).use { it.registerPush(accessToken, fcmToken) }
    }

    suspend fun unregister(context: Context, accessToken: String) {
        AuthApi(com.tako.app.BuildConfig.API_BASE_URL).use { it.unregisterPush(accessToken) }
    }

    suspend fun refreshIfSignedIn(context: Context, updatedToken: String? = null) {
        val tokens = SecureSessionStore(context).read() ?: return
        if (updatedToken == null) refresh(context, tokens.accessToken)
        else register(context, tokens.accessToken, updatedToken)
    }
}
