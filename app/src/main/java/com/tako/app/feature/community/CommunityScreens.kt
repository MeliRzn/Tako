package com.tako.app.feature.community

import android.graphics.BitmapFactory
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import java.io.File

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

private val Panel = Color(0xFF09090C)
private val Raised = Color(0xFF15151A)
private val Edge = Color(0xFF24242B)
private val Accent = Color(0xFF716BFF)

@Composable
fun CommunitiesScreen(api: CommunityApi, token: String, onOpenChannel: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var selectedCommunityId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        runCatching {
            communities = api.communities(token)
            channels = api.channels(token)
            if (selectedCommunityId.isBlank() || communities.none { it.id == selectedCommunityId }) {
                selectedCommunityId = communities.firstOrNull()?.id.orEmpty()
            }
        }.onFailure { error = it.message ?: "Não foi possível carregar os servidores." }
        loading = false
    }
    LaunchedEffect(token) { reload() }
    val selectedCommunity = communities.firstOrNull { it.id == selectedCommunityId }
    val communityChannels = channels.filter { it.communityId == selectedCommunityId }

    Row(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier.width(72.dp).fillMaxSize().background(Color(0xFF050506)).padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Accent).clickable { selectedCommunityId = "" },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.ChatBubbleOutline, null, tint = Color.White) }
            Box(Modifier.size(40.dp, 1.dp).background(Edge))
            LazyColumn(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(communities, key = { it.id }) { item ->
                    val active = item.id == selectedCommunityId
                    Box(
                        Modifier.size(48.dp)
                            .clip(if (active) RoundedCornerShape(15.dp) else CircleShape)
                            .background(if (active) Accent else Raised)
                            .border(1.dp, if (active) Accent else Edge, if (active) RoundedCornerShape(15.dp) else CircleShape)
                            .clickable { selectedCommunityId = item.id },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(item.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                item {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(Raised).clickable { selectedCommunityId = "" },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Add, "Criar servidor", tint = Color(0xFF83D9A1)) }
                }
            }
        }

        Column(Modifier.fillMaxSize().background(Panel).padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(selectedCommunity?.name ?: "Servidores", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("CANAIS E COMUNIDADES", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8C8C98), letterSpacing = 1.sp)
                }
                TextButton(onClick = { scope.launch { reload() } }) { Text("Atualizar", color = Color(0xFFA6A0FF)) }
            }
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (selectedCommunity != null) {
                        item { SectionLabel("CANAIS DE TEXTO") }
                        if (communityChannels.isEmpty()) item {
                            Text("Este servidor ainda não tem canais.", color = Color(0xFF8E8E99), modifier = Modifier.padding(vertical = 10.dp))
                        }
                        items(communityChannels, key = { it.id }) { channel ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenChannel(channel.id) }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Tag, null, tint = Color(0xFF858591), modifier = Modifier.size(20.dp))
                                Text(channel.name, Modifier.padding(start = 10.dp).weight(1f), color = Color(0xFFD5D5DD), style = MaterialTheme.typography.bodyLarge)
                                Text(channel.mood, color = Color(0xFF777780), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        item { Spacer(Modifier.height(10.dp)); SectionLabel("CONVITES") }
                        item {
                            OutlinedTextField(
                                value = invite,
                                onValueChange = { invite = it.take(80) },
                                label = { Text("Código de convite") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true
                            )
                            Button(
                                onClick = { scope.launch {
                                    runCatching { api.joinCommunity(token, invite.trim()) }
                                        .onSuccess { invite = ""; reload() }
                                        .onFailure { error = it.message ?: "Convite inválido." }
                                } },
                                enabled = invite.isNotBlank(), modifier = Modifier.fillMaxWidth()
                            ) { Text("Entrar em servidor") }
                        }
                    } else {
                        item {
                            Text("Seus servidores", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 12.dp))
                        }
                        items(communities, key = { it.id }) { item ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised)
                                    .clickable { selectedCommunityId = item.id }.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ServerBadge(item.name, Modifier.size(44.dp))
                                Text(item.name, Modifier.padding(start = 12.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        item {
                            if (communities.isEmpty()) Text("Você ainda não participa de servidores. Crie um ou use um convite.", color = Color(0xFF8E8E99), modifier = Modifier.padding(vertical = 12.dp))
                            Text("CRIAR SERVIDOR", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E8E99), modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                            OutlinedTextField(value = name.trim(), onValueChange = { name = it.take(48) }, label = { Text("Nome do servidor") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Button(onClick = { scope.launch {
                                runCatching { api.createCommunity(token, name.trim()) }
                                    .onSuccess { name = ""; reload() }
                                    .onFailure { error = it.message ?: "Não foi possível criar servidor." }
                            } }, enabled = name.trim().isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Criar servidor") }
                            Text("ENTRAR COM CONVITE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E8E99), modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                            OutlinedTextField(value = invite, onValueChange = { invite = it.take(80) }, label = { Text("Código") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Button(onClick = { scope.launch {
                                runCatching { api.joinCommunity(token, invite.trim()) }
                                    .onSuccess { invite = ""; reload() }
                                    .onFailure { error = it.message ?: "Convite inválido." }
                            } }, enabled = invite.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Entrar") }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
            }
        }
    }
}

@Composable
private fun ServerBadge(name: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(Accent), contentAlignment = Alignment.Center) {
        Text(name.firstOrNull()?.uppercase() ?: "T", color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color(0xFF858591), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
fun ConversationsScreen(api: CommunityApi, token: String, initialChannelId: String? = null, currentUserId: String = "", onConversationOpened: (Boolean) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var conversationChannelIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedCommunityId by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var lastLoadedMessageId by remember(selected?.id) { mutableIntStateOf(0) }
    var showAttachmentMenu by remember { mutableStateOf(false) }
    LaunchedEffect(selected?.id) { onConversationOpened(selected != null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    val latestMessages = rememberUpdatedState(messages)
    val messageListState = rememberLazyListState()
    var initialPositionRestored by remember(selected?.id) { mutableStateOf(false) }
    var scrollToLatestRequest by remember { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var incomingCall by remember { mutableStateOf<JSONObject?>(null) }
    var outgoingCall by remember { mutableStateOf<JSONObject?>(null) }
    var activeCall by remember { mutableStateOf<JSONObject?>(null) }
    var pendingCall by remember { mutableStateOf<JSONObject?>(null) }
    var pendingCallAccept by remember { mutableStateOf(false) }
    var callError by remember { mutableStateOf<String?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var recordingStartedAt by remember { mutableStateOf(0L) }
    suspend fun refreshChannels() {
        loading = true
        runCatching {
            val allChannels = api.channels(token)
            communities = api.communities(token)
            val conversations = runCatching { api.conversationDetails(token, currentUserId) }.getOrDefault(emptyList())
            conversationChannelIds = conversations.map { it.channelId }.toSet()
            val conversationByChannel = conversations.associateBy { it.channelId }
            val directOrder = conversations.withIndex().associate { it.value.channelId to it.index }
            channels = allChannels.map { channel ->
                val preview = conversationByChannel[channel.id]
                val peer = preview?.peer
                if (channel.communityId.isBlank() && preview != null && peer != null) {
                    channel.copy(
                        name = if (preview.memberCount > 2) channel.name.ifBlank { "Grupo" } else peer.name,
                        mood = preview.lastMessage.ifBlank { channel.mood },
                        peerId = if (preview.memberCount == 2) peer.id else "",
                        peerVerified = peer.verified,
                        memberCount = preview.memberCount,
                        lastMessage = preview.lastMessage,
                        unreadCount = preview.unread
                    )
                } else channel
            }.sortedWith(
                compareBy<ChannelItem> { if (it.communityId.isBlank()) 0 else 1 }
                    .thenBy { directOrder[it.id] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
            if (!initialChannelId.isNullOrBlank()) selected = channels.firstOrNull { it.id == initialChannelId }
        }.onSuccess { error = null }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
        loading = false
    }
    suspend fun refreshMessages(channel: ChannelItem, onlyNew: Boolean = false) {
        runCatching {
            // WebSocket events carry a notification, not a reason to download the entire history.
            // Fetch only IDs newer than the last message already rendered.
            val after = if (onlyNew) lastLoadedMessageId else 0
            val loaded = api.messages(token, channel.id, after).sortedBy { it.id }
            if (onlyNew) {
                if (loaded.isNotEmpty()) {
                    val knownIds = latestMessages.value.asSequence().map { it.id }.toHashSet()
                    val additions = loaded.filterNot { it.id in knownIds }
                    if (additions.isNotEmpty()) messages = (latestMessages.value + additions).sortedBy { it.id }
                }
            } else {
                messages = loaded
            }
            val newestId = loaded.maxOfOrNull { it.id } ?: 0
            if (newestId > lastLoadedMessageId) lastLoadedMessageId = newestId
            if (newestId > 0) {
                api.markRead(token, channel.id, newestId)
                channels = channels.map { if (it.id == channel.id) it.copy(unreadCount = 0) else it }
            }
        }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
    }
    val callSession = remember(context) { LiveKitCallSession(context) }
    val localVideo by callSession.localVideo.collectAsState()
    val remoteVideo by callSession.remoteVideo.collectAsState()
    val microphoneEnabled by callSession.microphoneEnabled.collectAsState()
    val cameraEnabled by callSession.cameraEnabled.collectAsState()
    val speakerEnabled by callSession.speakerEnabled.collectAsState()
    androidx.compose.runtime.DisposableEffect(callSession) {
        onDispose {
            CallForegroundService.stop(context)
            scope.launch { runCatching { callSession.disconnect() } }
        }
    }
    androidx.compose.runtime.DisposableEffect(incomingCall?.optString("id")) {
        val ringtone = if (incomingCall != null) {
            RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        } else null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone?.isLooping = true
        ringtone?.play()
        onDispose { ringtone?.stop() }
    }
    LaunchedEffect(outgoingCall?.optString("id"), activeCall?.optString("id")) {
        if (outgoingCall != null && activeCall == null) {
            val tone = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 75)
            try {
                while (outgoingCall != null && activeCall == null) {
                    tone.startTone(ToneGenerator.TONE_SUP_RINGTONE, 2_000)
                    delay(3_000)
                }
            } finally {
                tone.stopTone()
                tone.release()
            }
        }
    }
    fun beginVoiceRecording() {
        runCatching {
            val output = File(context.cacheDir, "tako-voice-${System.currentTimeMillis()}.m4a")
            val next = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioSamplingRate(44_100)
            next.setAudioEncodingBitRate(96_000)
            next.setOutputFile(output.absolutePath)
            next.prepare()
            next.start()
            recorder = next
            recordingFile = output
            recordingStartedAt = System.currentTimeMillis()
            isRecording = true
        }.onFailure { error = it.message ?: "Não foi possível iniciar a gravação." }
    }
    fun finishVoiceRecording(channel: ChannelItem) {
        val currentRecorder = recorder ?: return
        val output = recordingFile ?: return
        val duration = (System.currentTimeMillis() - recordingStartedAt).toInt()
        val stopped = runCatching { currentRecorder.stop() }.isSuccess
        currentRecorder.release()
        recorder = null
        recordingFile = null
        isRecording = false
        if (!stopped || duration < 1_000) {
            output.delete()
            error = "Gravação muito curta ou inválida. Grave por pelo menos um segundo."
            return
        }
        scope.launch {
            runCatching {
                val bytes = output.readBytes()
                require(bytes.size > 32) { "O áudio ficou vazio. Tente gravar novamente." }
                val metadata = api.uploadFile(token, channel.id, bytes, "audio/mp4")
                val fileId = metadata.optString("id")
                require(fileId.isNotBlank()) { "A API não retornou o identificador do áudio." }
                api.sendVoiceAttachment(token, channel.id, fileId, duration.coerceIn(1, 600_000))
            }.onSuccess { refreshMessages(channel); scrollToLatestRequest++; error = null }
                .onFailure { error = it.message ?: "Não foi possível enviar o áudio." }
            output.delete()
        }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginVoiceRecording() else error = "Permissão de microfone negada."
    }
    val callPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val call = pendingCall
        if (call != null) {
            scope.launch {
                val callId = call.optString("id")
                if (grants.values.all { it }) {
                    runCatching {
                        if (pendingCallAccept) api.acceptCall(token, callId)
                        val isVideoCall = call.optString("kind") == "video"
                        CallForegroundService.start(context, isVideoCall)
                        val meeting = api.callMeeting(token, callId) as JSONObject
                        callSession.connect(meeting.getString("url"), meeting.getString("token"), isVideoCall)
                        activeCall = call
                        incomingCall = null
                        outgoingCall = null
                        callError = null
                    }.onFailure {
                        CallForegroundService.stop(context)
                        callError = it.message ?: "Não foi possível conectar à ligação."
                        if (pendingCallAccept) runCatching { api.declineCall(token, callId) }
                        else runCatching { api.endCall(token, callId) }
                    }
                } else {
                    if (pendingCallAccept) runCatching { api.declineCall(token, callId) }
                    else runCatching { api.endCall(token, callId) }
                    callError = "Permissão de microfone/câmera negada."
                }
                pendingCall = null
            }
        }
    }
    LaunchedEffect(token, currentUserId) {
        while (true) {
            runCatching {
                val list = api.activeCalls(token) as? JSONArray ?: JSONArray()
                val calls = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
                incomingCall = calls.firstOrNull {
                    it.optString("callee") == currentUserId && it.optString("state") == "ringing"
                }
                val activeId = activeCall?.optString("id").orEmpty()
                if (activeId.isNotBlank()) {
                    val currentActive = calls.firstOrNull { it.optString("id") == activeId }
                    if (currentActive == null || currentActive.optString("state") != "active") {
                        runCatching { callSession.disconnect() }
                        CallForegroundService.stop(context)
                        activeCall = null
                    }
                }
                val outgoingId = outgoingCall?.optString("id").orEmpty()
                if (outgoingId.isNotBlank()) {
                    val current = calls.firstOrNull { it.optString("id") == outgoingId }
                    if (current == null || current.optString("state") in setOf("ended", "declined", "cancelled", "missed")) {
                        outgoingCall = null
                    } else if (current.optString("state") == "active" && pendingCall == null && activeCall == null) {
                        pendingCall = current
                        pendingCallAccept = false
                        val permissions = if (current.optString("kind") == "video") {
                            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                        } else arrayOf(Manifest.permission.RECORD_AUDIO)
                        callPermissionLauncher.launch(permissions)
                    }
                }
            }
            delay(3_000)
        }
    }
    suspend fun uploadPickedAttachment(uri: Uri, fallbackMime: String = "application/octet-stream") {
        val channel = selected ?: error("Conversa não selecionada.")
        val mime = context.contentResolver.getType(uri) ?: fallbackMime
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Não foi possível ler o arquivo.")
        require(bytes.isNotEmpty()) { "O arquivo selecionado está vazio." }
        val metadata = api.uploadFile(token, channel.id, bytes, mime)
        val fileId = metadata.optString("id")
        require(fileId.isNotBlank()) { "A API não retornou o identificador do arquivo." }
        api.sendAttachment(token, channel.id, fileId)
        refreshMessages(channel)
        scrollToLatestRequest++
    }
    val photoVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            runCatching { uploadPickedAttachment(uri, "application/octet-stream") }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: "Não foi possível enviar a mídia." }
        }
    }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { uploadPickedAttachment(uri) }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: "Não foi possível enviar o arquivo." }
        }
    }
    LaunchedEffect(token, initialChannelId) { refreshChannels() }
    LaunchedEffect(token, selected?.id) {
        val active = selected ?: return@LaunchedEffect
        messages = emptyList()
        lastLoadedMessageId = 0
        initialPositionRestored = false
        refreshMessages(active)
        // Keep one socket per open conversation. On each event, request only the new rows.
        while (true) {
            runCatching {
                api.liveEvents(token, active.id).collect { raw ->
                    val type = runCatching { JSONObject(raw).optString("type") }.getOrDefault("")
                    if (type == "message") refreshMessages(active, onlyNew = true)
                }
            }
            delay(2_000)
        }
    }

    LaunchedEffect(selected?.id, messages.size, scrollToLatestRequest) {
        if (selected != null && messages.isNotEmpty() && (!initialPositionRestored || scrollToLatestRequest > 0)) {
            messageListState.animateScrollToItem(messages.lastIndex)
            initialPositionRestored = true
            if (scrollToLatestRequest > 0) scrollToLatestRequest = 0
        }
    }

    if (selected == null) {
        if (selectedCommunityId.isNotBlank()) {
            val community = communities.firstOrNull { it.id == selectedCommunityId }
            val communityChannels = channels.filter { it.communityId == selectedCommunityId }
            Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selectedCommunityId = "" }) { Text("‹", color = Accent, style = MaterialTheme.typography.headlineMedium) }
                    Column(Modifier.weight(1f)) {
                        Text(community?.name ?: "Servidor", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("CANAIS DO SERVIDOR", color = Color(0xFF8B8B96), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                    }
                    TextButton(onClick = { scope.launch { refreshChannels() } }) { Text("Atualizar", color = Accent) }
                }
                if (communityChannels.isEmpty()) {
                    Text("Este servidor ainda não possui canais.", color = Color(0xFF8D8D97), modifier = Modifier.padding(top = 18.dp))
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(communityChannels, key = { it.id }) { channel ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { selected = channel }
                                    .padding(horizontal = 10.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Tag, null, tint = Accent, modifier = Modifier.size(22.dp))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(channel.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(channel.mood, color = Color(0xFF8E8E99), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Conversas", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { scope.launch { refreshChannels() } }, modifier = Modifier.size(42.dp)) {
                        Text("↻", style = MaterialTheme.typography.titleLarge, color = Accent)
                    }
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Pesquisar") },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Filled.ChatBubbleOutline, null) }
                )
                if (communities.isNotEmpty()) {
                    Text("SERVIDORES", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 14.dp, bottom = 7.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        communities.forEach { community ->
                            Row(
                                Modifier.clip(RoundedCornerShape(14.dp)).background(Raised).clickable { selectedCommunityId = community.id }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ServerBadge(community.name, Modifier.size(30.dp))
                                Text(community.name, Modifier.padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
                if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
                else {
                    val directChannels = channels.filter {
                        it.communityId.isBlank() && it.id in conversationChannelIds &&
                            (it.name.contains(search, true) || it.lastMessage.contains(search, true))
                    }
                    Text("CONTATOS", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 16.dp, bottom = 7.dp))
                    if (directChannels.isEmpty()) Text("Suas conversas aparecerão aqui.", color = Color(0xFF8D8D97), modifier = Modifier.padding(top = 8.dp))
                    else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(directChannels, key = { it.id }) { channel ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { selected = channel }
                                    .padding(horizontal = 4.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (channel.peerId.isNotBlank() && channel.memberCount == 2) {
                                    MessageAvatar(api, token, channel.peerId, channel.name)
                                } else {
                                    Box(Modifier.size(50.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                                        if (channel.memberCount > 2) Icon(Icons.Filled.Groups, contentDescription = "Grupo", tint = Accent)
                                        else Text(channel.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(channel.name.ifBlank { "Conversa" }, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                                        if (channel.peerVerified) Text("  ✓", color = Color(0xFF61A8FF), fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        channel.lastMessage.ifBlank { if (channel.memberCount > 2) "Grupo" else channel.mood },
                                        color = Color(0xFF94949E), style = MaterialTheme.typography.bodyMedium, maxLines = 1
                                    )
                                }
                                if (channel.unreadCount > 0) {
                                    Box(Modifier.clip(CircleShape).background(Accent).padding(horizontal = 7.dp, vertical = 3.dp)) {
                                        Text(channel.unreadCount.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        val channel = selected!!
        Column(Modifier.fillMaxSize().background(Color.Black).imePadding()) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).background(Panel).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = null; messages = emptyList(); onConversationOpened(false) }, modifier = Modifier.size(40.dp)) {
                    Text("‹", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                }
                if (channel.peerId.isNotBlank() && channel.memberCount == 2) {
                    MessageAvatar(api, token, channel.peerId, channel.name)
                } else {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                        if (channel.memberCount > 2) Icon(Icons.Filled.Groups, contentDescription = "Grupo", tint = Accent, modifier = Modifier.size(20.dp))
                        else Text(channel.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(channel.name, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        if (channel.peerVerified) Text("  ✓", color = Color(0xFF61A8FF), fontWeight = FontWeight.Bold)
                    }
                    Text(if (channel.communityId.isNotBlank()) "Canal · ${channel.mood}" else if (channel.memberCount > 2) "Grupo" else "Conversa privada", color = Color(0xFF8E8E99), style = MaterialTheme.typography.labelSmall)
                }
                if (channel.communityId.isBlank()) {
                    IconButton(onClick = {
                        scope.launch {
                            runCatching { api.createCall(token, channel.id, "audio") as JSONObject }
                                .onSuccess { outgoingCall = it; callError = null }
                                .onFailure { error = it.message ?: "Não foi possível iniciar a ligação." }
                        }
                    }, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Call, contentDescription = "Ligar", tint = Accent, modifier = Modifier.size(21.dp)) }
                    IconButton(onClick = {
                        scope.launch {
                            runCatching { api.createCall(token, channel.id, "video") as JSONObject }
                                .onSuccess { outgoingCall = it; callError = null }
                                .onFailure { error = it.message ?: "Não foi possível iniciar a videochamada." }
                        }
                    }, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Videocam, contentDescription = "Videochamada", tint = Accent, modifier = Modifier.size(21.dp)) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            LazyColumn(
                state = messageListState,
                modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFF0D0D13)).padding(horizontal = 12.dp, vertical = 10.dp),
                reverseLayout = false,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    val outgoing = message.authorId.isNotBlank() && message.authorId == currentUserId
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start
                    ) {
                        Column(
                            Modifier.fillMaxWidth(0.86f)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 16.dp,
                                        topEnd = 16.dp,
                                        bottomEnd = if (outgoing) 5.dp else 16.dp,
                                        bottomStart = if (outgoing) 16.dp else 5.dp
                                    )
                                )
                                .background(if (outgoing) Color(0xFF302B5C) else Color(0xFF1B1B23))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (channel.memberCount > 2 && !outgoing) {
                                Text(message.author, color = Color(0xFFB6B0FF), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            if (message.voiceDurationMs > 0 && message.attachment.isNotBlank()) {
                                VoiceMessagePlayer(api, token, message.attachment, message.id, message.voiceDurationMs)
                            } else if (message.attachment.isNotBlank()) {
                                AttachmentMessage(api, token, message.attachment, message.id)
                            } else {
                                Text(message.text.ifBlank { "[conteúdo]" }, color = Color(0xFFF0F0F4), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    IconButton(onClick = { showAttachmentMenu = true }, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Filled.Add, "Anexar mídia ou arquivo", tint = Color(0xFFB3B3BD))
                    }
                    DropdownMenu(expanded = showAttachmentMenu, onDismissRequest = { showAttachmentMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Fotos e vídeos") },
                            leadingIcon = { Icon(Icons.Filled.Image, null) },
                            onClick = {
                                showAttachmentMenu = false
                                photoVideoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Documento ou arquivo") },
                            leadingIcon = { Icon(Icons.Filled.AttachFile, null) },
                            onClick = { showAttachmentMenu = false; attachmentPicker.launch(arrayOf("*/*")) }
                        )
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(4000) },
                    placeholder = { Text("Mensagem") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(26.dp),
                    singleLine = true
                )
                if (draft.isBlank()) {
                    IconButton(
                        onClick = {
                            if (isRecording) finishVoiceRecording(channel)
                            else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginVoiceRecording()
                            else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic, if (isRecording) "Parar gravação" else "Gravar áudio", tint = if (isRecording) Color(0xFFFF7185) else Accent)
                    }
                } else {
                    IconButton(
                        onClick = {
                            val text = draft.trim()
                            if (text.isNotEmpty()) scope.launch {
                                runCatching { api.sendMessage(token, channel.id, text) }
                                    .onSuccess { draft = ""; refreshMessages(channel); scrollToLatestRequest++; error = null }
                                    .onFailure { error = it.message ?: "Falha ao enviar mensagem." }
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.size(42.dp)
                    ) { Icon(Icons.Filled.Send, "Enviar mensagem", tint = Accent) }
                }
            }
        }
    }

    if (incomingCall != null || outgoingCall != null || activeCall != null) {
        val call = activeCall ?: incomingCall ?: outgoingCall!!
        val contactName = selected?.name?.takeIf { it.isNotBlank() }
            ?: call.optString("caller").takeIf { it.isNotBlank() }
            ?: "Contato"
        CallScreenOverlay(
            contactName = contactName,
            kind = call.optString("kind"),
            incoming = incomingCall != null,
            outgoing = outgoingCall != null && activeCall == null,
            connected = activeCall != null,
            room = callSession.currentRoom(),
            localVideo = localVideo,
            remoteVideo = remoteVideo,
            microphoneEnabled = microphoneEnabled,
            cameraEnabled = cameraEnabled,
            speakerEnabled = speakerEnabled,
            onToggleMicrophone = { scope.launch { runCatching { callSession.toggleMicrophone() }.onFailure { callError = it.message } } },
            onToggleSpeaker = { runCatching { callSession.toggleSpeaker() }.onFailure { callError = it.message } },
            onToggleCamera = { scope.launch { runCatching { callSession.toggleCamera() }.onFailure { callError = it.message } } },
            onSwitchCamera = { runCatching { callSession.switchCamera() }.onFailure { callError = it.message } },
            onAccept = {
                pendingCall = incomingCall
                pendingCallAccept = true
                val permissions = if (call.optString("kind") == "video") {
                    arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                } else arrayOf(Manifest.permission.RECORD_AUDIO)
                callPermissionLauncher.launch(permissions)
            },
            onDecline = {
                scope.launch { runCatching { api.declineCall(token, call.optString("id")) } }
                incomingCall = null
            },
            onCancel = {
                scope.launch { runCatching { api.endCall(token, call.optString("id")) } }
                outgoingCall = null
            },
            onHangup = {
                scope.launch {
                    runCatching { api.endCall(token, call.optString("id")) }
                    runCatching { callSession.disconnect() }
                    CallForegroundService.stop(context)
                    activeCall = null
                    outgoingCall = null
                    incomingCall = null
                }
            }
        )
    }
    callError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
}

@Composable
private fun CallScreenOverlay(
    contactName: String,
    kind: String,
    incoming: Boolean,
    outgoing: Boolean,
    connected: Boolean,
    room: Room?,
    localVideo: VideoTrack?,
    remoteVideo: VideoTrack?,
    microphoneEnabled: Boolean,
    cameraEnabled: Boolean,
    speakerEnabled: Boolean,
    onToggleMicrophone: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCancel: () -> Unit,
    onHangup: () -> Unit
) {
    val videoCall = kind == "video"
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF08080E))) {
            if (connected && videoCall && room != null) {
                if (remoteVideo != null) {
                    CallVideoSurface(room, remoteVideo, Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(Color(0xFF15151D)), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(112.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                                Text(contactName.firstOrNull()?.uppercase() ?: "T", color = Color.White, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
                            }
                            Text("Aguardando vídeo da outra pessoa…", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (localVideo != null) {
                    CallVideoSurface(
                        room,
                        localVideo,
                        Modifier.align(Alignment.TopEnd).padding(top = 54.dp, end = 16.dp)
                            .size(width = 112.dp, height = 158.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                        mirror = true
                    )
                }
                Text(
                    contactName,
                    Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 26.dp)
                        .clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Box(Modifier.size(116.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                        Text(contactName.firstOrNull()?.uppercase() ?: "T", color = Color.White, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
                    }
                    Text(contactName, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            connected -> "Chamada conectada"
                            incoming -> if (videoCall) "Videochamada recebida" else "Chamada recebida"
                            outgoing -> "Chamando…"
                            else -> "Conectando…"
                        },
                        color = Color(0xFFB8B8C5), style = MaterialTheme.typography.titleMedium
                    )
                    if (videoCall && connected && localVideo != null && room != null) {
                        CallVideoSurface(room, localVideo, Modifier.width(180.dp).height(240.dp).clip(RoundedCornerShape(18.dp)), mirror = true)
                    }
                }
            }

            if (connected) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Color(0xDD101018)).padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(if (videoCall) "Videochamada" else "Chamada de voz", color = Color(0xFFB8B8C5), style = MaterialTheme.typography.labelLarge)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlButton(
                            icon = if (microphoneEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                            label = if (microphoneEnabled) "Mic ligado" else "Mic desligado",
                            active = microphoneEnabled,
                            onClick = onToggleMicrophone
                        )
                        CallControlButton(
                            icon = if (speakerEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeDown,
                            label = if (speakerEnabled) "Viva-voz" else "Alto-falante",
                            active = speakerEnabled,
                            onClick = onToggleSpeaker
                        )
                        if (videoCall) {
                            CallControlButton(
                                icon = if (cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                label = if (cameraEnabled) "Câmera ligada" else "Câmera desligada",
                                active = cameraEnabled,
                                onClick = onToggleCamera
                            )
                            if (cameraEnabled) {
                                CallControlButton(
                                    icon = Icons.Filled.Cameraswitch,
                                    label = "Virar câmera",
                                    active = false,
                                    onClick = onSwitchCamera
                                )
                            }
                        }
                        CallControlButton(
                            icon = Icons.Filled.CallEnd,
                            label = "Encerrar",
                            active = true,
                            danger = true,
                            onClick = onHangup
                        )
                    }
                }
            } else if (incoming) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 54.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = onDecline, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFB8324A))) { Text("Recusar") }
                    Button(onClick = onAccept, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFF2D9D68))) { Text("Atender") }
                }
            } else {
                Button(
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 54.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFB8324A))
                ) { Text("Cancelar chamada") }
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        androidx.compose.material3.IconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp).clip(CircleShape)
                .background(if (danger) Color(0xFFB8324A) else if (active) Color(0xFF454052) else Color(0xFF292933))
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Text(label, Modifier.width(60.dp), color = Color(0xFFD0D0D8), style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun CallVideoSurface(room: Room, track: VideoTrack, modifier: Modifier = Modifier, mirror: Boolean = false) {
    var attachedTrack by remember { mutableStateOf<VideoTrack?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            TextureViewRenderer(viewContext).apply {
                room.initVideoRenderer(this)
                setScalingType(livekit.org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setMirror(mirror)
            }
        },
        update = { renderer ->
            if (attachedTrack !== track) {
                attachedTrack?.removeRenderer(renderer)
                track.addRenderer(renderer)
                attachedTrack = track
            }
        },
        onRelease = { renderer ->
            attachedTrack?.removeRenderer(renderer)
            attachedTrack = null
            renderer.release()
        }
    )
}

@Composable
private fun AttachmentMessage(api: CommunityApi, token: String, fileId: String, messageId: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var image by remember(fileId) { mutableStateOf<ImageBitmap?>(null) }
    var attachmentFile by remember(fileId) { mutableStateOf<File?>(null) }
    var loading by remember(fileId) { mutableStateOf(true) }
    var error by remember(fileId) { mutableStateOf<String?>(null) }
    var showFullImage by remember(fileId) { mutableStateOf(false) }

    LaunchedEffect(token, fileId) {
        loading = true
        error = null
        runCatching {
            val bytes = withContext(Dispatchers.IO) { api.downloadFile(token, fileId) }
            val decoded = withContext(Dispatchers.IO) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
            if (decoded != null) {
                image = decoded
                attachmentFile = null
            } else {
                val file = withContext(Dispatchers.IO) {
                    File(context.cacheDir, "tako-attachment-$messageId").apply { writeBytes(bytes) }
                }
                attachmentFile = file
            }
        }.onFailure { error = it.message ?: "Não foi possível carregar o anexo." }
        loading = false
    }

    Column(Modifier.width(260.dp)) {
        if (image != null) {
            Image(
                bitmap = image!!,
                contentDescription = "Imagem enviada",
                modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(14.dp))
                    .clickable { showFullImage = true },
                contentScale = ContentScale.Crop
            )
        } else if (attachmentFile != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised)
                    .clickable {
                        val file = attachmentFile ?: return@clickable
                        runCatching {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "*/*")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(intent)
                        }.onFailure { error = it.message ?: "Não foi possível abrir o arquivo." }
                    }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Add, null, tint = Accent)
                Text("  Abrir arquivo anexado", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        } else if (loading) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.dp)
                Text("  Carregando imagem…", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        } else if (error != null) {
            TextButton(onClick = {
                error = null
                loading = true
                scope.launch {
                    runCatching {
                        val bytes = withContext(Dispatchers.IO) { api.downloadFile(token, fileId) }
                        val decoded = withContext(Dispatchers.IO) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                        if (decoded != null) {
                            image = decoded
                            attachmentFile = null
                        } else {
                            attachmentFile = withContext(Dispatchers.IO) {
                                File(context.cacheDir, "tako-attachment-$messageId").apply { writeBytes(bytes) }
                            }
                        }
                    }.onFailure { error = it.message ?: "Falha ao carregar arquivo." }
                    loading = false
                }
            }) { Text("📎 Tentar abrir anexo novamente", color = Accent) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    if (showFullImage && image != null) {
        Dialog(onDismissRequest = { showFullImage = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { showFullImage = false }, contentAlignment = Alignment.Center) {
                Image(bitmap = image!!, contentDescription = "Imagem em tela cheia", modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
            }
        }
    }
}

@Composable
private fun VoiceMessagePlayer(api: CommunityApi, token: String, fileId: String, messageId: Int, durationMs: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember(messageId) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(messageId) { mutableStateOf(false) }
    var loading by remember(messageId) { mutableStateOf(false) }
    var playbackError by remember(messageId) { mutableStateOf<String?>(null) }
    var positionMs by remember(messageId) { mutableStateOf(0) }
    var totalMs by remember(messageId) { mutableStateOf(durationMs.coerceAtLeast(1)) }
    val bars = remember(fileId) { List(38) { index -> 7 + ((index * 17 + index * index * 3) % 22) } }

    fun safelyPause() {
        val current = player ?: return
        val paused = runCatching { current.pause() }.isSuccess
        if (paused) playing = false else {
            runCatching { current.release() }
            player = null
            playing = false
            positionMs = 0
            playbackError = "O áudio foi reiniciado porque o player perdeu o estado. Toque para reproduzir novamente."
        }
    }

    androidx.compose.runtime.DisposableEffect(player) {
        val ownedPlayer = player
        onDispose {
            runCatching {
                ownedPlayer?.setOnCompletionListener(null)
                ownedPlayer?.setOnPreparedListener(null)
                ownedPlayer?.setOnErrorListener(null)
                ownedPlayer?.release()
            }
        }
    }
    LaunchedEffect(player, playing) {
        while (playing && player != null) {
            positionMs = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
            delay(200)
        }
    }

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF171722))
            .border(1.dp, Color(0xFF302D42), RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = {
                if (loading) {
                    Unit
                } else if (playing) {
                    safelyPause()
                } else {
                    val current = player
                    if (current != null) {
                        val resumed = runCatching { current.start() }.isSuccess
                        if (resumed) playing = true else {
                            runCatching { current.release() }
                            player = null
                            positionMs = 0
                            playbackError = "Não foi possível continuar este áudio. Toque novamente para recarregar."
                        }
                    } else if (!loading) {
                        scope.launch {
                            loading = true
                            playbackError = null
                            runCatching {
                                val bytes = withContext(Dispatchers.IO) { api.downloadFile(token, fileId) }
                                require(bytes.size > 128) { "O arquivo de áudio está vazio ou incompleto." }
                                val audioFile = withContext(Dispatchers.IO) {
                                    File(context.cacheDir, "tako-play-$messageId.m4a").apply { writeBytes(bytes) }
                                }
                                val next = MediaPlayer()
                                next.setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build()
                                )
                                next.setVolume(1f, 1f)
                                next.setOnPreparedListener { prepared ->
                                    runCatching {
                                        totalMs = prepared.duration.coerceAtLeast(1)
                                        prepared.start()
                                        player = prepared
                                        playing = true
                                    }.onFailure {
                                        playbackError = it.message ?: "Falha ao iniciar o áudio."
                                        runCatching { prepared.release() }
                                        player = null
                                        playing = false
                                    }
                                    loading = false
                                }
                                next.setOnCompletionListener { completed ->
                                    runCatching { completed.release() }
                                    if (player === completed) player = null
                                    playing = false
                                    positionMs = 0
                                    audioFile.delete()
                                }
                                next.setOnErrorListener { failed, _, _ ->
                                    runCatching { failed.release() }
                                    if (player === failed) player = null
                                    playing = false
                                    loading = false
                                    playbackError = "O formato deste áudio não pôde ser reproduzido."
                                    audioFile.delete()
                                    true
                                }
                                next.setDataSource(audioFile.absolutePath)
                                player = next
                                next.prepareAsync()
                            }.onFailure {
                                playbackError = it.message ?: "Não foi possível reproduzir o áudio."
                                loading = false
                            }
                        }
                    }
                }
            },
            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF292443))
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Accent, strokeWidth = 2.dp)
            else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pausar áudio" else "Reproduzir áudio", tint = Accent, modifier = Modifier.size(29.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Mensagem de voz", color = Color(0xFFE8E5F5), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("M4A", color = Color(0xFF9993B5), style = MaterialTheme.typography.labelSmall)
            }
            Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                bars.forEachIndexed { index, height ->
                    val played = index.toFloat() / bars.size <= positionMs.toFloat() / totalMs.coerceAtLeast(1)
                    Box(
                        Modifier.weight(1f).height(height.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (played) Accent else Color(0xFF777783))
                    )
                }
            }
            Text(
                "${positionMs / 60000}:${((positionMs / 1000) % 60).toString().padStart(2, '0')}  /  ${totalMs / 60000}:${((totalMs / 1000) % 60).toString().padStart(2, '0')}",
                color = Color(0xFFB9B9C4), style = MaterialTheme.typography.labelSmall
            )
        }
    }
    playbackError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun MessageAvatar(api: CommunityApi, token: String, userId: String, name: String) {
    var bitmap by remember(userId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(token, userId) {
        if (userId.isNotBlank()) {
            runCatching { api.userImage(token, userId, "avatar") }
                .onSuccess { bytes ->
                    bitmap = withContext(Dispatchers.IO) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                }
        }
    }
    Box(Modifier.size(38.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap = bitmap!!, contentDescription = "Foto de $name", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            Text(name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}
