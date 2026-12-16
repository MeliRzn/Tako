package com.tako.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.contentType
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import org.json.JSONObject

class AuthApi(baseUrl: String) : AutoCloseable {
    private val baseUrl = baseUrl.trim().trimEnd('/')
    private val client = HttpClient(OkHttp) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 15_000
            socketTimeoutMillis = 15_000
        }
    }

    suspend fun register(email: String, username: String, password: String): AuthSession = request(
        path = "/v1/auth/register",
        payload = JSONObject().put("email", email).put("username", username).put("password", password)
    ).toAuthSession()

    suspend fun login(identifier: String, password: String): AuthSession = request(
        path = "/v1/auth/login",
        payload = JSONObject().put("identifier", identifier).put("password", password)
    ).toAuthSession()

    suspend fun refresh(refreshToken: String): AuthSession = request(
        path = "/v1/auth/refresh",
        payload = JSONObject().put("refresh_token", refreshToken)
    ).toAuthSession()

    suspend fun me(accessToken: String): AuthUser {
        val response = client.get("$baseUrl/v1/me") { bearerAuth(accessToken) }
        val json = response.bodyAsText().asResponse(response.status.value)
        return json.toAuthUser()
    }

    suspend fun logout(accessToken: String) {
        val response = client.post("$baseUrl/v1/auth/logout") { bearerAuth(accessToken) }
        if (response.status.value !in 200..299) response.bodyAsText().asResponse(response.status.value)
    }

    private suspend fun request(path: String, payload: JSONObject): JSONObject {
        val response = client.post("$baseUrl$path") {
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        return response.bodyAsText().asResponse(response.status.value)
    }

    private fun String.asResponse(status: Int): JSONObject {
        val json = runCatching { JSONObject(this) }.getOrElse { JSONObject() }
        if (status !in 200..299) {
            val error = json.optJSONObject("error")
            throw AuthApiException(error?.optString("message").orEmpty().ifBlank { "Falha de comunicação com o servidor ($status)." }, status)
        }
        return json
    }

    private fun JSONObject.toAuthSession(): AuthSession {
        val user = getJSONObject("user").toAuthUser()
        return AuthSession(
            accessToken = getString("access_token"),
            refreshToken = getString("refresh_token"),
            expiresInSeconds = optLong("expires_in", 900),
            user = user
        )
    }

    private fun JSONObject.toAuthUser() = AuthUser(
        id = getString("id"),
        email = getString("email"),
        username = getString("username"),
        emailVerified = optBoolean("email_verified", false)
    )

    override fun close() = client.close()
}

data class AuthUser(val id: String, val email: String, val username: String, val emailVerified: Boolean)
data class AuthSession(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long, val user: AuthUser)
data class StoredTokens(val accessToken: String, val refreshToken: String)
class AuthApiException(message: String, val statusCode: Int? = null) : Exception(message)
