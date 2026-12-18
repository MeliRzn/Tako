package com.tako.app.data.remote

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Android client for the documented /v1 API. All IDs are opaque server IDs. */
class CommunityApi(private val auth: AuthApi) : AutoCloseable {
    private val mediaCache = ConcurrentHashMap<String, ByteArray>()
    override fun close() = auth.close()

    private suspend fun request(method: String, path: String, token: String, body: JSONObject? = null): String {
        val response = when (method) {
            "GET" -> auth.client.get("${auth.baseUrl}$path") { bearerAuth(token) }
            "POST" -> auth.client.post("${auth.baseUrl}$path") {
                bearerAuth(token); if (body != null) { contentType(ContentType.Application.Json); setBody(body.toString()) }
            }
            "PUT" -> auth.client.put("${auth.baseUrl}$path") {
                bearerAuth(token); if (body != null) { contentType(ContentType.Application.Json); setBody(body.toString()) }
            }
            "PATCH" -> auth.client.patch("${auth.baseUrl}$path") {
                bearerAuth(token); if (body != null) { contentType(ContentType.Application.Json); setBody(body.toString()) }
            }
            "DELETE" -> auth.client.delete("${auth.baseUrl}$path") { bearerAuth(token) }
            else -> error("Método HTTP não suportado")
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(text, response.status.value), response.status.value)
        return text
    }

    suspend fun getJson(path: String, token: String) = JSONObjectOrArray(request("GET", path, token))
    suspend fun postJson(path: String, token: String, body: JSONObject = JSONObject()) = JSONObjectOrArray(request("POST", path, token, body))
    suspend fun putJson(path: String, token: String, body: JSONObject = JSONObject()) = JSONObjectOrArray(request("PUT", path, token, body))
    suspend fun patchJson(path: String, token: String, body: JSONObject) = JSONObjectOrArray(request("PATCH", path, token, body))
    suspend fun delete(path: String, token: String) = JSONObjectOrArray(request("DELETE", path, token))

    suspend fun communities(token: String): List<CommunityItem> = JSONArray(request("GET", "/v1/communities", token)).items { item ->
        CommunityItem(item.optString("id"), item.optString("name"))
    }

    suspend fun channels(token: String): List<ChannelItem> = JSONArray(request("GET", "/v1/channels", token)).items { item ->
        val communityId = when (val community = item.opt("community")) {
            is JSONObject -> community.optString("id")
            is String -> community.ifBlank { item.optString("community_id") }
            else -> item.optString("community_id").ifBlank { item.optString("communityId") }
        }
        ChannelItem(item.optString("id"), item.optString("name"), item.optString("mood"), communityId)
    }

    suspend fun conversationDetails(token: String, currentUserId: String): List<ConversationSummary> =
        JSONArray(request("GET", "/v1/conversations", token)).items { item ->
            val channel = item.optJSONObject("channel")
            val channelId = channel?.optString("id").orEmpty()
            val members = item.optJSONArray("members") ?: channel?.optJSONArray("participants") ?: JSONArray()
            val peers = (0 until members.length()).mapNotNull { index ->
                val raw = members.optJSONObject(index) ?: return@mapNotNull null
                val member = raw.optJSONObject("user") ?: raw
                val id = member.optString("id").ifBlank { raw.optString("user_id") }
                if (id.isBlank() || id == currentUserId) return@mapNotNull null
                ConversationMember(
                    id = id,
                    name = member.optString("name").ifBlank { member.optString("handle") }.ifBlank { "Contato" },
                    verified = member.optBoolean("verified", false)
                )
            }
            val last = item.optJSONObject("last_message")
            ConversationSummary(channelId, peers.firstOrNull(), members.length(), last?.optString("text").orEmpty(), item.optInt("unread", 0))
        }.filter { it.channelId.isNotBlank() }

    suspend fun messages(token: String, channelId: String, after: Int = 0): List<ChatMessage> = JSONArray(
        request("GET", "/v1/channels/${channelId.pathPart()}/messages?after=$after", token)
    ).items { item ->
        val author = item.optJSONObject("author")
        val voice = item.optJSONObject("voice")
        ChatMessage(
            item.optInt("id"),
            author?.optString("name").orEmpty().ifBlank { "Pessoa" },
            item.optString("text"),
            author?.optString("id").orEmpty(),
            item.optString("attachment"),
            voice?.optInt("duration_ms") ?: 0
        )
    }

    suspend fun createCommunity(token: String, name: String) =
        postJson("/v1/communities", token, JSONObject().put("name", name))

    suspend fun joinCommunity(token: String, inviteCode: String) =
        postJson("/v1/join/${inviteCode.pathPart()}", token)

    suspend fun createInvite(token: String, communityId: String) =
        postJson("/v1/communities/${communityId.pathPart()}/invites", token)

    suspend fun createChannel(token: String, name: String, mood: String, communityId: String? = null) =
        postJson("/v1/channels", token, JSONObject().put("name", name).put("mood", mood).apply {
            if (!communityId.isNullOrBlank()) put("community", communityId)
        })

    suspend fun sendMessage(token: String, channelId: String, text: String) =
        postJson("/v1/channels/${channelId.pathPart()}/messages", token, JSONObject().put("text", text))

    suspend fun sendAttachment(token: String, channelId: String, fileId: String, text: String = "") =
        postJson("/v1/channels/${channelId.pathPart()}/messages", token, JSONObject().apply {
            if (text.isNotBlank()) put("text", text)
            put("attachment", fileId)
        })

    suspend fun sendVoiceAttachment(token: String, channelId: String, fileId: String, durationMs: Int) =
        postJson("/v1/channels/${channelId.pathPart()}/messages", token, JSONObject()
            .put("attachment", fileId)
            .put("kind", "voice")
            .put("duration_ms", durationMs.coerceAtLeast(0)))

    suspend fun uploadProfileImage(token: String, kind: String, bytes: ByteArray, mimeType: String) {
        require(kind == "avatar" || kind == "banner") { "Tipo de imagem inválido." }
        val maxBytes = if (kind == "avatar") 4 * 1024 * 1024 else 8 * 1024 * 1024
        require(bytes.isNotEmpty() && bytes.size <= maxBytes) { "Imagem vazia ou acima do limite permitido." }
        val response = auth.client.put("${auth.baseUrl}/v1/me/$kind") {
            bearerAuth(token)
            contentType(ContentType.parse(mimeType))
            setBody(bytes)
        }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(body, response.status.value), response.status.value)
        mediaCache.clear()
    }

    suspend fun userImage(token: String, userId: String, kind: String): ByteArray {
        require(kind == "avatar" || kind == "banner") { "Tipo de imagem inválido." }
        val cacheKey = "$kind:$userId"
        mediaCache[cacheKey]?.let { return it }
        val response = auth.client.get("${auth.baseUrl}/v1/users/${userId.pathPart()}/$kind") {
            bearerAuth(token)
        }
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(response.bodyAsText(), response.status.value), response.status.value)
        val bytes = response.bodyAsBytes()
        mediaCache[cacheKey] = bytes
        return bytes
    }

    suspend fun searchMessages(token: String, channelId: String, query: String) = getJson(
        "/v1/channels/${channelId.pathPart()}/search?q=${query.queryPart()}", token
    )

    suspend fun updateProfile(token: String, name: String, bio: String, status: String) = patchJson(
        "/v1/me", token, JSONObject().put("name", name).put("bio", bio).put("status", status)
    )

    suspend fun friends(token: String) = getJson("/v1/friends", token)
    suspend fun requestFriend(token: String, userId: String) = postJson("/v1/friends/${userId.pathPart()}", token)
    suspend fun removeFriend(token: String, userId: String) = delete("/v1/friends/${userId.pathPart()}", token)
    suspend fun blocks(token: String) = getJson("/v1/blocks", token)
    suspend fun block(token: String, userId: String) = putJson("/v1/blocks/${userId.pathPart()}", token)
    suspend fun unblock(token: String, userId: String) = delete("/v1/blocks/${userId.pathPart()}", token)
    suspend fun openDm(token: String, userId: String) = postJson("/v1/dm/${userId.pathPart()}", token)
    suspend fun createGroup(token: String, name: String, participants: JSONArray) = postJson(
        "/v1/groups", token, JSONObject().put("name", name).put("participants", participants)
    )

    suspend fun notifications(token: String) = getJson("/v1/notifications", token)
    suspend fun inbox(token: String) = getJson("/v1/inbox", token)
    suspend fun markRead(token: String, channelId: String, through: Int) = postJson(
        "/v1/channels/${channelId.pathPart()}/read", token, JSONObject().put("through", through)
    )
    suspend fun muteChannel(token: String, channelId: String, muted: Boolean) {
        val route = "/v1/channels/${channelId.pathPart()}/mute"
        if (muted) putJson(route, token) else delete(route, token)
    }
    suspend fun setReaction(token: String, channelId: String, messageId: Int, emoji: String) = postJson(
        "/v1/channels/${channelId.pathPart()}/messages/$messageId/reactions", token, JSONObject().put("emoji", emoji)
    )
    suspend fun editMessage(token: String, channelId: String, messageId: Int, text: String) = patchJson(
        "/v1/channels/${channelId.pathPart()}/messages/$messageId", token, JSONObject().put("text", text)
    )
    suspend fun deleteMessage(token: String, channelId: String, messageId: Int) =
        delete("/v1/channels/${channelId.pathPart()}/messages/$messageId", token)
    suspend fun vote(token: String, channelId: String, messageId: Int, choice: Int) = putJson(
        "/v1/channels/${channelId.pathPart()}/messages/$messageId/vote", token, JSONObject().put("choice", choice)
    )
    suspend fun pinMessage(token: String, channelId: String, messageId: Int, pinned: Boolean) {
        val route = "/v1/channels/${channelId.pathPart()}/messages/$messageId/pin"
        if (pinned) putJson(route, token) else delete(route, token)
    }
    suspend fun starMessage(token: String, channelId: String, messageId: Int, starred: Boolean) {
        val route = "/v1/channels/${channelId.pathPart()}/messages/$messageId/star"
        if (starred) putJson(route, token) else delete(route, token)
    }

    suspend fun uploadFile(token: String, channelId: String, bytes: ByteArray, mimeType: String = "application/octet-stream"): JSONObject {
        require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) { "Arquivo vazio ou acima do limite de 8 MiB." }
        val response = auth.client.post("${auth.baseUrl}/v1/channels/${channelId.pathPart()}/files") {
            bearerAuth(token); contentType(ContentType.parse(mimeType)); setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(text, response.status.value), response.status.value)
        return JSONObject(text)
    }

    suspend fun badgeImage(token: String, kind: String): ByteArray {
        require(kind == "verified" || kind == "founder") { "Selo inválido." }
        val response = auth.client.get("${auth.baseUrl}/v1/badges/${kind}.png") { bearerAuth(token) }
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(response.bodyAsText(), response.status.value), response.status.value)
        return response.bodyAsBytes()
    }

    suspend fun downloadFile(token: String, fileId: String): ByteArray {
        val response = auth.client.get("${auth.baseUrl}/v1/files/${fileId.pathPart()}") { bearerAuth(token) }
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(response.bodyAsText(), response.status.value), response.status.value)
        return response.bodyAsBytes()
    }

    suspend fun createMeeting(token: String, channelId: String) =
        postJson("/v1/channels/${channelId.pathPart()}/meeting", token)

    suspend fun createCall(token: String, dmId: String, kind: String) =
        postJson("/v1/dms/${dmId.pathPart()}/calls", token, JSONObject().put("kind", kind))

    suspend fun activeCalls(token: String) = getJson("/v1/calls?active=1", token)
    suspend fun call(token: String, callId: String) = getJson("/v1/calls/${callId.pathPart()}", token)
    suspend fun acceptCall(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/accept", token)
    suspend fun declineCall(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/decline", token)
    suspend fun endCall(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/end", token)
    suspend fun callMeeting(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/meeting", token)

    suspend fun communityAudit(token: String, communityId: String) = getJson("/v1/communities/${communityId.pathPart()}/audit", token)
    suspend fun communityReports(token: String, communityId: String) = getJson("/v1/communities/${communityId.pathPart()}/reports", token)
    suspend fun reportMember(token: String, communityId: String, userId: String, reason: String) = postJson(
        "/v1/communities/${communityId.pathPart()}/reports/${userId.pathPart()}", token, JSONObject().put("reason", reason)
    )
    suspend fun moderate(token: String, communityId: String, userId: String, action: String) = when (action) {
        "kick" -> postJson("/v1/communities/${communityId.pathPart()}/kick/${userId.pathPart()}", token)
        "ban" -> putJson("/v1/communities/${communityId.pathPart()}/bans/${userId.pathPart()}", token)
        "unban" -> delete("/v1/communities/${communityId.pathPart()}/bans/${userId.pathPart()}", token)
        "transfer" -> postJson("/v1/communities/${communityId.pathPart()}/transfer/${userId.pathPart()}", token)
        else -> error("Ação de moderação inválida")
    }
    suspend fun leaveCommunity(token: String, communityId: String) = delete("/v1/communities/${communityId.pathPart()}/membership", token)
    suspend fun setRole(token: String, communityId: String, userId: String, role: String) = putJson(
        "/v1/communities/${communityId.pathPart()}/roles/${userId.pathPart()}", token, JSONObject().put("role", role)
    )
    suspend fun createRole(token: String, communityId: String, name: String, base: String, color: String) = postJson(
        "/v1/communities/${communityId.pathPart()}/roles", token,
        JSONObject().put("name", name).put("base", base).put("color", color)
    )
    suspend fun setReadCursor(token: String, channelId: String, through: Int) = markRead(token, channelId, through)
    suspend fun getPulse(token: String) = getJson("/v1/pulse", token)
    suspend fun channelsSearch(token: String, channelId: String, query: String) = searchMessages(token, channelId, query)
    suspend fun thread(token: String, channelId: String, messageId: Int, after: Int = 0) = getJson(
        "/v1/channels/${channelId.pathPart()}/messages/$messageId/thread?after=$after", token
    )
    suspend fun closePoll(token: String, channelId: String, messageId: Int) = putJson(
        "/v1/channels/${channelId.pathPart()}/messages/$messageId/close", token
    )
    suspend fun unvote(token: String, channelId: String, messageId: Int) = delete(
        "/v1/channels/${channelId.pathPart()}/messages/$messageId/vote", token
    )
    suspend fun mute(token: String, channelId: String, muted: Boolean) = muteChannel(token, channelId, muted)

    suspend fun security(token: String) = getJson("/v1/security", token)
    suspend fun devices(token: String) = getJson("/v1/devices", token)
    suspend fun revokeDevice(token: String, deviceId: String) = delete("/v1/devices/${deviceId.pathPart()}", token)
    suspend fun registerPushToken(token: String, fcmToken: String) = putJson("/v1/push", token, JSONObject().put("token", fcmToken))
    suspend fun removePushToken(token: String) = delete("/v1/push", token)

    fun liveEvents(token: String, channelId: String): Flow<String> = channelFlow {
        val socketBase = auth.baseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        auth.client.webSocket(urlString = "$socketBase/v1/channels/${channelId.pathPart()}/live") {
            send(Frame.Text(JSONObject().put("token", token).toString()))
            for (frame in incoming) if (frame is Frame.Text) trySend(frame.readText())
        }
    }

    private fun String.pathPart() = java.net.URLEncoder.encode(this, Charsets.UTF_8.name()).replace("+", "%20")
    private fun String.queryPart() = java.net.URLEncoder.encode(this, Charsets.UTF_8.name())
    private fun errorMessage(body: String, status: Int): String {
        val data = runCatching { JSONObject(body) }.getOrNull()
        return data?.optString("error")?.takeIf { !it.isNullOrBlank() } ?: "Falha na API ($status)."
    }
}

private fun JSONObjectOrArray(raw: String): Any = runCatching { JSONObject(raw) }.getOrElse {
    runCatching { JSONArray(raw) }.getOrElse { raw }
}
private inline fun <T> JSONArray.items(transform: (JSONObject) -> T): List<T> =
    (0 until length()).mapNotNull { index -> optJSONObject(index)?.let(transform) }

data class CommunityItem(val id: String, val name: String)
data class ConversationMember(val id: String, val name: String, val verified: Boolean)
data class ConversationSummary(val channelId: String, val peer: ConversationMember?, val memberCount: Int, val lastMessage: String, val unread: Int)
data class ChannelItem(
    val id: String, val name: String, val mood: String, val communityId: String,
    val peerId: String = "", val peerVerified: Boolean = false, val memberCount: Int = 0,
    val lastMessage: String = "", val unreadCount: Int = 0
)
data class ChatMessage(val id: Int, val author: String, val text: String, val authorId: String = "", val attachment: String = "", val voiceDurationMs: Int = 0)
