package com.tako.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import org.json.JSONObject

class AuthApi(baseUrl: String) : AutoCloseable {
    internal val baseUrl = baseUrl.trim().trimEnd('/')
    internal val client = HttpClient(OkHttp) {
        expectSuccess = false
        install(WebSockets)
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
    }

    suspend fun register(name: String, handle: String, email: String, password: String): RegistrationResult {
        val response = request(
            "/v1/register",
            JSONObject().put("name", name.trim()).put("handle", handle.trim())
                .put("email", email.trim()).put("password", password).put("device", "Android")
        )
        return if (response.optBoolean("verification_required")) RegistrationResult.NeedsEmailVerification
        else RegistrationResult.Session(response.toAuthSession())
    }

    suspend fun verifyEmail(email: String, code: String) {
        request("/v1/verify", JSONObject().put("email", email.trim()).put("code", code.trim()))
    }

    suspend fun resendVerification(email: String) {
        request("/v1/resend", JSONObject().put("email", email.trim()))
    }

    suspend fun login(identifier: String, password: String): AuthSession {
        val trimmed = identifier.trim()
        val payload = JSONObject().put("password", password).put("device", "Android")
        if (trimmed.contains('@')) payload.put("email", trimmed) else payload.put("handle", trimmed)
        return request("/v1/login", payload).toAuthSession()
    }

    suspend fun refresh(refreshToken: String): AuthSession = request(
        "/v1/refresh", JSONObject().put("refresh_token", refreshToken)
    ).toAuthSession()

    suspend fun me(accessToken: String): AuthUser {
        val response = client.get("$baseUrl/v1/me") { bearerAuth(accessToken) }
        return response.bodyAsText().asResponse(response.status.value).toAuthUser()
    }

    suspend fun registerPush(accessToken: String, token: String) = PushApi(this).register(accessToken, token)

    suspend fun unregisterPush(accessToken: String) = PushApi(this).unregister(accessToken)

    suspend fun pushStatus(accessToken: String): String = PushApi(this).status(accessToken)

    suspend fun sendPushTest(accessToken: String): String = PushApi(this).sendTest(accessToken)

    suspend fun logout(accessToken: String) {
        val response = client.delete("$baseUrl/v1/session") { bearerAuth(accessToken) }
        if (response.status.value !in 200..299) response.bodyAsText().asResponse(response.status.value)
    }

    internal suspend fun request(path: String, payload: JSONObject, token: String? = null): JSONObject {
        val response = client.post("$baseUrl$path") {
            contentType(ContentType.Application.Json)
            if (token != null) bearerAuth(token)
            setBody(payload.toString())
        }
        return response.bodyAsText().asResponse(response.status.value)
    }

    private fun String.asResponse(status: Int): JSONObject {
        val json = runCatching { JSONObject(this) }.getOrElse { JSONObject() }
        if (status !in 200..299) {
            val error = json.optString("error").ifBlank { "Falha de comunicação com o servidor ($status)." }
            throw AuthApiException(error, status)
        }
        return json
    }

    private fun JSONObject.toAuthSession(): AuthSession {
        val user = getJSONObject("user").toAuthUser()
        val expiresAt = optString("expires_at")
        val remaining = runCatching {
            val formatter = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            (formatter.parse(expiresAt)?.time?.div(1000) ?: return@runCatching 86_400L) - (System.currentTimeMillis() / 1000)
        }.getOrDefault(86_400L)
        return AuthSession(
            accessToken = getString("token"),
            refreshToken = getString("refresh_token"),
            expiresInSeconds = remaining.coerceAtLeast(60),
            user = user
        )
    }

    private fun JSONObject.toAuthUser() = AuthUser(
        id = optString("id"),
        email = optString("email"),
        username = optString("handle", optString("name")),
        emailVerified = optBoolean("email_verified", false),
        name = optString("name", optString("handle")),
        founder = optBoolean("founder", false),
        verified = optBoolean("verified", false),
        followersCount = if (has("followers_count") && !isNull("followers_count")) optLong("followers_count") else null,
        followingCount = if (has("following_count") && !isNull("following_count")) optLong("following_count") else null
    )

    override fun close() = client.close()
}

data class AuthUser(
    val id: String,
    val email: String,
    val username: String,
    val emailVerified: Boolean,
    val name: String = username,
    val founder: Boolean = false,
    val verified: Boolean = false,
    val followersCount: Long? = null,
    val followingCount: Long? = null
)
data class AuthSession(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long, val user: AuthUser)
sealed interface RegistrationResult {
    data class Session(val value: AuthSession) : RegistrationResult
    data object NeedsEmailVerification : RegistrationResult
}
data class StoredTokens(val accessToken: String, val refreshToken: String)
class AuthApiException(message: String, val statusCode: Int? = null) : Exception(message)
