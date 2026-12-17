package com.tako.app.data.remote

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import com.tako.app.data.local.SecureSessionStore
import kotlinx.coroutines.tasks.await

/** FCM only carries wake-up/routing hints; Tako owns identity and authoritative app data. */
object PushRegistration {
    suspend fun refresh(context: Context, accessToken: String) {
        val currentFcmToken = FirebaseMessaging.getInstance().token.await()
        register(context, accessToken, currentFcmToken)
    }

    suspend fun register(context: Context, accessToken: String, fcmToken: String) {
        withValidSession(context) { api, freshToken, _ -> api.registerPush(freshToken, fcmToken) }
    }

    suspend fun unregister(context: Context) {
        // Best-effort revocation; logout still proceeds if this request or token refresh fails.
        withValidSession(context) { api, freshToken, _ -> api.unregisterPush(freshToken) }
    }

    suspend fun refreshIfSignedIn(context: Context, updatedToken: String? = null) {
        val fcmToken = updatedToken ?: FirebaseMessaging.getInstance().token.await()
        withValidSession(context) { api, freshToken, _ -> api.registerPush(freshToken, fcmToken) }
    }

    /** Refreshes once on 401 and persists the replacement pair before using it. */
    suspend fun <T> withValidSession(
        context: Context,
        action: suspend (api: AuthApi, accessToken: String, user: AuthUser) -> T
    ): T? {
        val store = SecureSessionStore(context.applicationContext)
        val tokens = store.read() ?: return null
        AuthApi(com.tako.app.BuildConfig.API_BASE_URL).use { api ->
            val (access, user) = try {
                tokens.accessToken to api.me(tokens.accessToken)
            } catch (error: AuthApiException) {
                if (error.statusCode != 401) throw error
                val refreshed = api.refresh(tokens.refreshToken)
                if (!store.save(refreshed.accessToken, refreshed.refreshToken)) {
                    throw IllegalStateException("Não foi possível salvar a sessão renovada com segurança.")
                }
                refreshed.accessToken to refreshed.user
            }
            return action(api, access, user)
        }
    }
}
