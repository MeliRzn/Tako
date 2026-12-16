package com.tako.app.data.remote

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import org.json.JSONArray
import org.json.JSONObject

class CommunityApi(private val auth: AuthApi) : AutoCloseable {
    override fun close() = auth.close()

    private suspend fun get(path: String, token: String): String {
        val response = auth.client.get("${auth.baseUrl}$path") { bearerAuth(token) }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(body, response.status.value), response.status.value)
        return body
    }

    suspend fun communities(token: String): List<CommunityItem> = JSONArray(get("/v1/communities", token)).items { item ->
        CommunityItem(item.optString("id"), item.optString("name"))
    }

    suspend fun channels(token: String): List<ChannelItem> = JSONArray(get("/v1/channels", token)).items { item ->
        ChannelItem(item.optString("id"), item.optString("name"), item.optString("mood"), item.optString("community"))
    }

    suspend fun messages(token: String, channelId: String): List<ChatMessage> = JSONArray(
        get("/v1/channels/${channelId.pathPart()}/messages?after=0", token)
    ).items { item ->
        val author = item.optJSONObject("author")
        ChatMessage(item.optInt("id"), author?.optString("name").orEmpty().ifBlank { "Pessoa" }, item.optString("text"))
    }

    suspend fun createCommunity(token: String, name: String) {
        auth.request("/v1/communities", JSONObject().put("name", name), token)
    }

    suspend fun sendMessage(token: String, channelId: String, text: String) {
        auth.request("/v1/channels/${channelId.pathPart()}/messages", JSONObject().put("text", text), token)
    }

    private fun String.pathPart() = java.net.URLEncoder.encode(this, Charsets.UTF_8.name()).replace("+", "%20")

    private fun errorMessage(body: String, status: Int): String {
        val data = runCatching { JSONObject(body) }.getOrNull()
        return data?.optString("error")?.takeIf { !it.isNullOrBlank() } ?: "Falha na API ($status)."
    }
}

private inline fun <T> JSONArray.items(transform: (JSONObject) -> T): List<T> =
    (0 until length()).mapNotNull { index -> optJSONObject(index)?.let(transform) }

data class CommunityItem(val id: String, val name: String)
data class ChannelItem(val id: String, val name: String, val mood: String, val communityId: String)
data class ChatMessage(val id: Int, val author: String, val text: String)
