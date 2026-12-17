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

/** Android client for the documented /v1 API. All IDs are opaque server IDs. */
class CommunityApi(private val auth: AuthApi) : AutoCloseable {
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
        val roles = item.optJSONObject("roles")
        val custom = item.optJSONObject("custom")
        val availableRoles = mutableListOf<String>()
        roles?.keys()?.forEach { key -> roles.optString(key).takeIf(String::isNotBlank)?.let(availableRoles::add) }
        custom?.keys()?.forEach { key -> key.takeIf(String::isNotBlank)?.let(availableRoles::add) }
        CommunityItem(item.optString("id"), item.optString("name"), item.optString("icon"), availableRoles.distinct())
    }

    suspend fun communityChannels(token: String, communityId: String): List<ChannelItem> = JSONArray(
        request("GET", "/v1/communities/${communityId.pathPart()}/channels", token)
    ).items(::channelItem)

    suspend fun communityMembers(token: String, communityId: String): List<JSONObject> = JSONArray(
        request("GET", "/v1/communities/${communityId.pathPart()}/members", token)
    ).items { it }

    suspend fun channelDetails(token: String, channelId: String): ChannelItem =
        channelItem(getJson("/v1/channels/${channelId.pathPart()}", token) as JSONObject)

    suspend fun patchChannel(token: String, channelId: String, body: JSONObject) =
        patchJson("/v1/channels/${channelId.pathPart()}", token, body)

    suspend fun adminStats(token: String) = getJson("/v1/admin/stats", token)
    suspend fun adminReports(token: String) = getJson("/v1/admin/reports", token)
    suspend fun resolveAdminReport(token: String, reportId: String) = delete("/v1/admin/reports/${reportId.pathPart()}", token)

    suspend fun messages(token: String, channelId: String, after: Int = 0): List<ChatMessage> = JSONArray(
        request("GET", "/v1/channels/${channelId.pathPart()}/messages?after=$after", token)
    ).items { item ->
        val author = item.optJSONObject("author")
        ChatMessage(item.optInt("id"), author?.optString("name").orEmpty().ifBlank { "Pessoa" }, item.optString("text"), author?.let { JSONObject(it.toString()) } ?: JSONObject())
    }

    suspend fun createCommunity(token: String, name: String) =
        postJson("/v1/communities", token, JSONObject().put("name", name))

    suspend fun joinCommunity(token: String, inviteCode: String) =
        postJson("/v1/join/${inviteCode.pathPart()}", token)

    suspend fun createInvite(token: String, communityId: String) =
        postJson("/v1/communities/${communityId.pathPart()}/invites", token)

    suspend fun createChannel(
        token: String,
        name: String,
        mood: String,
        communityId: String? = null,
        category: String? = null,
        minimumRole: String? = null,
        type: String = "text",
        isPrivate: Boolean = false,
        allowedUsers: List<String> = emptyList(),
        allowedRoles: List<String> = emptyList()
    ) = postJson("/v1/channels", token, JSONObject().put("name", name).put("mood", mood).put("type", type).apply {
        if (!communityId.isNullOrBlank()) put("community", communityId)
        if (!category.isNullOrBlank()) put("category", category)
        if (isPrivate) {
            put("private", true)
            put("allowed_users", JSONArray(allowedUsers))
            put("allowed_roles", JSONArray(allowedRoles))
        } else if (!minimumRole.isNullOrBlank()) put("minimum", minimumRole)
    })

    suspend fun sendMessage(token: String, channelId: String, text: String) =
        postJson("/v1/channels/${channelId.pathPart()}/messages", token, JSONObject().put("text", text))

    suspend fun searchMessages(token: String, channelId: String, query: String) = getJson(
        "/v1/channels/${channelId.pathPart()}/search?q=${query.queryPart()}", token
    )

    suspend fun updateProfile(
        token: String,
        name: String,
        bio: String,
        status: String,
        pronouns: String = "",
        website: String = ""
    ) = patchJson(
        "/v1/me", token,
        JSONObject().put("name", name).put("bio", bio).put("status", status)
            .put("pronouns", pronouns).put("website", website)
    )

    suspend fun uploadProfileImage(token: String, kind: String, mimeType: String, bytes: ByteArray): Any {
        require(kind == "avatar" || kind == "banner")
        val limit = if (kind == "avatar") 4 * 1024 * 1024 else 8 * 1024 * 1024
        require(bytes.size in 1..limit) { "A imagem excede o limite de ${limit / (1024 * 1024)} MiB." }
        require(mimeType == "image/jpeg" || mimeType == "image/png") { "Escolha uma imagem PNG ou JPEG." }
        val response = auth.client.put("${auth.baseUrl}/v1/me/$kind") {
            bearerAuth(token); contentType(ContentType.parse(mimeType)); setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(text, response.status.value), response.status.value)
        return JSONObjectOrArray(text)
    }

    suspend fun deleteProfileImage(token: String, kind: String): Any {
        require(kind == "avatar" || kind == "banner")
        val response = auth.client.delete("${auth.baseUrl}/v1/me/$kind") { bearerAuth(token) }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(text, response.status.value), response.status.value)
        return JSONObjectOrArray(text)
    }

    suspend fun downloadProfileImage(token: String, reference: String): ByteArray {
        require(reference.startsWith("/v1/users/") && !reference.contains("..") && !reference.contains("://"))
        val response = auth.client.get("${auth.baseUrl.trimEnd('/')}$reference") { bearerAuth(token) }
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(response.bodyAsText(), response.status.value), response.status.value)
        return response.bodyAsBytes()
    }

    suspend fun searchUsers(token: String, query: String): List<JSONObject> = JSONArray(
        request("GET", "/v1/users/search?q=${query.queryPart()}", token)
    ).items { it }

    suspend fun friends(token: String) = getJson("/v1/friends", token)
    suspend fun conversations(token: String): List<JSONObject> = JSONArray(request("GET", "/v1/conversations", token)).items { it }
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
    suspend fun getCall(token: String, callId: String) = getJson("/v1/calls/${callId.pathPart()}", token)
    suspend fun activeCalls(token: String) = getJson("/v1/calls?active=1", token)
    suspend fun startCall(token: String, channelId: String, kind: String) = postJson(
        "/v1/dms/${channelId.pathPart()}/calls", token, JSONObject().put("kind", kind)
    )
    suspend fun acceptCall(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/accept", token)
    suspend fun declineCall(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/decline", token)
    suspend fun endCall(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/end", token)
    suspend fun callMeeting(token: String, callId: String) = postJson("/v1/calls/${callId.pathPart()}/meeting", token)
    suspend fun channelMeeting(token: String, channelId: String) = postJson("/v1/channels/${channelId.pathPart()}/meeting", token)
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

    suspend fun uploadFile(token: String, channelId: String, bytes: ByteArray): JSONObject {
        require(bytes.size <= 8 * 1024 * 1024) { "O arquivo excede o limite de 8 MiB." }
        val response = auth.client.post("${auth.baseUrl}/v1/channels/${channelId.pathPart()}/files") {
            bearerAuth(token); contentType(ContentType.Application.OctetStream); setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(text, response.status.value), response.status.value)
        return JSONObject(text)
    }

    suspend fun downloadFile(token: String, fileId: String): ByteArray {
        val response = auth.client.get("${auth.baseUrl}/v1/files/${fileId.pathPart()}") { bearerAuth(token) }
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(response.bodyAsText(), response.status.value), response.status.value)
        return response.bodyAsBytes()
    }

    suspend fun createMeeting(token: String, channelId: String) =
        JSONObjectOrArray(request("POST", "/v1/channels/${channelId.pathPart()}/meeting", token))

    suspend fun privateCallMeeting(token: String, callId: String) =
        JSONObjectOrArray(request("POST", "/v1/calls/${callId.pathPart()}/meeting", token))

    suspend fun forumTopics(token: String, channelId: String, after: Int? = null): JSONArray {
        val suffix = after?.let { "?after=$it" }.orEmpty()
        return getJson("/v1/channels/${channelId.pathPart()}/topics$suffix", token) as? JSONArray ?: JSONArray()
    }

    suspend fun forumThread(token: String, channelId: String, messageNumber: Int, after: Int = 0): Any =
        thread(token, channelId, messageNumber, after)

    suspend fun createCommunityIcon(token: String, communityId: String, mimeType: String, bytes: ByteArray): JSONObject {
        require(bytes.size in 1..(4 * 1024 * 1024)) { "A imagem deve ter até 4 MiB." }
        require(mimeType == "image/jpeg" || mimeType == "image/png") { "Escolha uma imagem PNG ou JPEG." }
        val response = auth.client.put("${auth.baseUrl}/v1/communities/${communityId.pathPart()}/icon") {
            bearerAuth(token); contentType(ContentType.parse(mimeType)); setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(text, response.status.value), response.status.value)
        return JSONObject(text)
    }

    suspend fun deleteCommunityIcon(token: String, communityId: String) =
        delete("/v1/communities/${communityId.pathPart()}/icon", token)

    suspend fun downloadCommunityIcon(token: String, reference: String): ByteArray {
        require(reference.startsWith("/v1/communities/") && !reference.contains("..") && !reference.contains("://"))
        val response = auth.client.get("${auth.baseUrl.trimEnd('/')}$reference") { bearerAuth(token) }
        if (response.status.value !in 200..299) throw AuthApiException(errorMessage(response.bodyAsText(), response.status.value), response.status.value)
        return response.bodyAsBytes()
    }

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

    /** Personal event stream is read-only after the first-frame Tako token. */
    fun personalEvents(token: String): Flow<String> = channelFlow {
        val socketBase = auth.baseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        auth.client.webSocket(urlString = "$socketBase/v1/events") {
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

private fun channelItem(item: JSONObject) = ChannelItem(
    item.optString("id"), item.optString("name"), item.optString("mood"),
    item.optString("community"), item.optString("category"),
    item.optJSONArray("participants")?.let { peers -> (0 until peers.length()).map { peers.optString(it) } } ?: emptyList(),
    item.optString("type", "text"), item.optBoolean("private"),
    item.optJSONArray("allowed_users")?.let { values -> (0 until values.length()).map { values.optString(it) } } ?: emptyList(),
    item.optJSONArray("allowed_roles")?.let { values -> (0 until values.length()).map { values.optString(it) } } ?: emptyList()
)

data class CommunityItem(val id: String, val name: String, val icon: String = "", val roleNames: List<String> = emptyList())
data class ChannelItem(
    val id: String,
    val name: String,
    val mood: String,
    val communityId: String,
    val category: String = "",
    val participants: List<String> = emptyList(),
    val type: String = "text",
    val isPrivate: Boolean = false,
    val allowedUsers: List<String> = emptyList(),
    val allowedRoles: List<String> = emptyList()
) {
    val isDirectMessage: Boolean get() = participants.isNotEmpty()
}
data class ChatMessage(val id: Int, val author: String, val text: String, val authorProfile: JSONObject = JSONObject())
