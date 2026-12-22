package com.tako.app.data.remote

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.put
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import org.json.JSONObject

/** Push is only a wake-up hint; all notification data is fetched from Tako's authenticated API. */
class PushApi(private val api: AuthApi) {
    suspend fun status(accessToken: String): String {
        val response = api.client.get("${api.baseUrl}/v1/push") { bearerAuth(accessToken) }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw AuthApiException("Não foi possível consultar notificações (${response.status.value}).", response.status.value)
        }
        return body
    }

    suspend fun sendTest(accessToken: String): String {
        val response = api.client.post("${api.baseUrl}/v1/push/test") { bearerAuth(accessToken) }
        val body = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw AuthApiException("Não foi possível enviar a notificação de teste (${response.status.value}).", response.status.value)
        }
        return body
    }

    suspend fun register(accessToken: String, token: String) {
        val response = api.client.put("${api.baseUrl}/v1/push") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(JSONObject().put("token", token).toString())
        }
        if (response.status.value !in 200..299) {
            throw AuthApiException("Não foi possível registrar notificações (${response.status.value}).", response.status.value)
        }
    }

    suspend fun unregister(accessToken: String) {
        val response = api.client.delete("${api.baseUrl}/v1/push") { bearerAuth(accessToken) }
        if (response.status.value !in 200..299) {
            throw AuthApiException("Não foi possível remover notificações (${response.status.value}).", response.status.value)
        }
    }
}
