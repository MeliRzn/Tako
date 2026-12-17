package com.tako.app.feature.community

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.AuthApiException
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Real channel-room client. Credentials are always minted by Tako's authenticated API. */
@Composable
fun LiveKitRoomPanel(api: CommunityApi, token: String, channelId: String, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var room by remember(channelId) { mutableStateOf<Room?>(null) }
    var connected by remember(channelId) { mutableStateOf(false) }
    var connecting by remember(channelId) { mutableStateOf(false) }
    var microphone by remember(channelId) { mutableStateOf(false) }
    var camera by remember(channelId) { mutableStateOf(false) }
    var participantCount by remember(channelId) { mutableStateOf(0) }
    var requestMedia by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) requestMedia = false
    }

    LaunchedEffect(channelId) {
        try {
            connecting = true
            val credentials = api.createMeeting(token, channelId) as? JSONObject
                ?: error("A API não retornou as credenciais LiveKit.")
            val url = credentials.optString("url").takeIf { it.startsWith("wss://") || it.startsWith("ws://") }
                ?: error("URL LiveKit inválida retornada pela API.")
            val jwt = credentials.optString("token").takeIf(String::isNotBlank)
                ?: error("Token de entrada LiveKit ausente.")
            val liveRoom = LiveKit.create(context.applicationContext)
            liveRoom.connect(url, jwt)
            room = liveRoom
            connected = true
            participantCount = liveRoom.remoteParticipants.size
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                liveRoom.localParticipant.setMicrophoneEnabled(true)
                microphone = true
            } else {
                requestMedia = true
                permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
            var accessCheck = 0
            while (true) {
                delay(1_000)
                participantCount = liveRoom.remoteParticipants.size
                accessCheck++
                if (accessCheck >= 5) {
                    accessCheck = 0
                    try {
                        api.channelDetails(token, channelId)
                    } catch (failure: AuthApiException) {
                        if (failure.statusCode == 403 || failure.statusCode == 404) {
                            liveRoom.disconnect()
                            connected = false
                            throw failure
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            onError(t.message ?: "Não foi possível conectar à sala de voz.")
        } finally {
            connecting = false
        }
    }

    LaunchedEffect(requestMedia) {
        if (requestMedia && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            room?.localParticipant?.setMicrophoneEnabled(true)
            microphone = true
            requestMedia = false
        }
    }

    androidx.compose.runtime.DisposableEffect(channelId) {
        onDispose {
            val active = room
            if (active != null) scope.launch {
                runCatching { active.disconnect() }
            }
            room = null
            connected = false
            microphone = false
            camera = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(when { connecting -> "Conectando à sala LiveKit…"; connected -> "Conectado · $participantCount participante(s) remoto(s)"; else -> "Sala de voz desconectada" })
        if (connecting) CircularProgressIndicator()
        if (connected) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val active = room ?: return@Button
                scope.launch {
                    runCatching { active.localParticipant.setMicrophoneEnabled(!microphone) }
                        .onSuccess { microphone = !microphone }
                        .onFailure { onError(it.message ?: "Não foi possível alterar o microfone.") }
                }
            }) { Text(if (microphone) "Microfone ligado" else "Microfone desligado") }
            Button(onClick = {
                val active = room ?: return@Button
                val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                if (!allowed) permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                else scope.launch {
                    runCatching { active.localParticipant.setCameraEnabled(!camera) }
                        .onSuccess { camera = !camera }
                        .onFailure { onError(it.message ?: "Não foi possível alterar a câmera.") }
                }
            }) { Text(if (camera) "Câmera ligada" else "Câmera desligada") }
        }
    }
}
