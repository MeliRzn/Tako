package com.tako.app.feature.community

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import com.tako.app.ui.theme.TakoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class ChatDirectoryMode {
    CONTACTS,
    GROUPS
}

@Composable
fun ConversationsScreen(
    api: CommunityApi,
    token: String,
    initialChannelId: String? = null,
    currentUserId: String = "",
    mode: ChatDirectoryMode = ChatDirectoryMode.CONTACTS,
    onConversationOpened: (Boolean) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var conversationChannelIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var initialChannelConsumed by remember { mutableStateOf(false) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    val messageListState = rememberLazyListState()
    var initialPositionRestored by remember(selected?.id) { mutableStateOf(false) }
    var scrollToLatestRequest by remember { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var messagesLoading by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var callStarting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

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

    suspend fun refreshChannels(initial: Boolean = false) {
        if (initial) loading = true else refreshing = true
        runCatching {
            coroutineScope {
                val channelsRequest = async { api.channels(token) }
                val communitiesRequest = async<List<CommunityItem>> {
                    if (mode == ChatDirectoryMode.GROUPS) {
                        runCatching { api.communities(token) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }
                val conversationsRequest = async {
                    runCatching { api.conversationDetails(token, currentUserId) }.getOrDefault(emptyList())
                }
                val allChannels = channelsRequest.await()
                val communityList = communitiesRequest.await()
                val conversations = conversationsRequest.await()
                val conversationByChannel = conversations.associateBy { it.channelId }
                val directOrder = conversations.withIndex().associate { it.value.channelId to it.index }
                conversationChannelIds = conversations.map { it.channelId }.toSet()
                channels = allChannels.map { channel ->
                    val preview = conversationByChannel[channel.id]
                    val peer = preview?.peer
                    if (channel.communityId.isBlank() && preview != null) {
                        channel.copy(
                            name = if (preview.memberCount > 2) channel.name.ifBlank { "Grupo" } else peer?.name ?: channel.name,
                            mood = preview.lastMessage.ifBlank { channel.mood },
                            peerId = if (preview.memberCount == 2) peer?.id.orEmpty() else "",
                            peerVerified = peer?.verified ?: false,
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
                communities = communityList
                selected?.let { current ->
                    selected = channels.firstOrNull { it.id == current.id } ?: current
                }
                if (!initialChannelConsumed && !initialChannelId.isNullOrBlank()) {
                    channels.firstOrNull { it.id == initialChannelId }?.let {
                        initialChannelConsumed = true
                        selected = it
                    }
                }
            }
        }.onSuccess {
            errorMessage = null
        }.onFailure {
            errorMessage = it.userMessage()
        }
        if (initial) loading = false else refreshing = false
    }

    suspend fun refreshMessages(channel: ChannelItem, showLoading: Boolean = false) {
        if (showLoading) messagesLoading = true
        runCatching {
            val loaded = withContext(Dispatchers.IO) { api.messages(token, channel.id) }.sortedBy { it.id }
            messages = loaded
            val lastVisibleId = loaded.maxOfOrNull { it.id } ?: 0
            if (lastVisibleId > 0) {
                channels = channels.map { if (it.id == channel.id) it.copy(unreadCount = 0) else it }
                runCatching { api.markRead(token, channel.id, lastVisibleId) }
            }
            errorMessage = null
        }.onFailure {
            errorMessage = it.userMessage()
        }
        if (showLoading) messagesLoading = false
    }

    LaunchedEffect(token, currentUserId, mode, initialChannelId) {
        selected = null
        initialChannelConsumed = false
        search = ""
        draft = ""
        messages = emptyList()
        refreshChannels(initial = true)
    }
    LaunchedEffect(selected?.id) {
        onConversationOpened(selected != null)
    }
    LaunchedEffect(token, selected?.id) {
        val active = selected ?: return@LaunchedEffect
        messages = emptyList()
        initialPositionRestored = false
        refreshMessages(active, showLoading = true)
        while (true) {
            runCatching {
                api.liveEvents(token, active.id).collect { raw ->
                    val type = runCatching { JSONObject(raw).optString("type") }.getOrDefault("")
                    if (type == "message") refreshMessages(active)
                }
            }
            delay(2_500)
        }
    }
    LaunchedEffect(selected?.id, messages.lastOrNull()?.id, scrollToLatestRequest) {
        if (selected != null && messages.isNotEmpty() && (!initialPositionRestored || scrollToLatestRequest > 0)) {
            runCatching { messageListState.scrollToItem(messages.lastIndex) }
            initialPositionRestored = true
            if (scrollToLatestRequest > 0) scrollToLatestRequest = 0
        }
    }

    val callSession = remember(context) { LiveKitCallSession(context) }
    val localVideo by callSession.localVideo.collectAsState()
    val remoteVideo by callSession.remoteVideo.collectAsState()
    val microphoneEnabled by callSession.microphoneEnabled.collectAsState()
    val cameraEnabled by callSession.cameraEnabled.collectAsState()
    val speakerEnabled by callSession.speakerEnabled.collectAsState()

    DisposableEffect(callSession) {
        onDispose {
            CallForegroundService.stop(context)
            scope.launch { runCatching { callSession.disconnect() } }
        }
    }
    DisposableEffect(incomingCall?.optString("id")) {
        val ringtone = if (incomingCall != null) {
            RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        } else null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone?.isLooping = true
        ringtone?.play()
        onDispose { ringtone?.stop() }
    }
    LaunchedEffect(outgoingCall?.optString("id"), activeCall?.optString("id")) {
        if (outgoingCall != null && activeCall == null) {
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 75) }.getOrNull()
            if (tone != null) {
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
    }

    fun beginVoiceRecording() {
        if (isRecording) return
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
            errorMessage = null
        }.onFailure { errorMessage = it.userMessage() }
    }

    fun finishVoiceRecording(channel: ChannelItem) {
        val currentRecorder = recorder ?: return
        val output = recordingFile ?: return
        val duration = (System.currentTimeMillis() - recordingStartedAt).toInt()
        val stopped = runCatching { currentRecorder.stop() }.isSuccess
        runCatching { currentRecorder.release() }
        recorder = null
        recordingFile = null
        isRecording = false
        if (!stopped || duration < 1_000) {
            output.delete()
            errorMessage = "Gravação muito curta ou inválida. Grave por pelo menos um segundo."
            return
        }
        scope.launch {
            uploading = true
            runCatching {
                val bytes = withContext(Dispatchers.IO) { output.readBytes() }
                require(bytes.size > 32) { "O áudio ficou vazio. Tente gravar novamente." }
                val metadata = api.uploadFile(token, channel.id, bytes, "audio/mp4")
                val fileId = metadata.optString("id")
                require(fileId.isNotBlank()) { "A API não retornou o identificador do áudio." }
                api.sendVoiceAttachment(token, channel.id, fileId, duration.coerceIn(1, 600_000))
            }.onSuccess {
                refreshMessages(channel)
                scrollToLatestRequest++
                errorMessage = null
            }.onFailure {
                errorMessage = it.userMessage()
            }
            withContext(Dispatchers.IO) { output.delete() }
            uploading = false
        }
    }

    fun cancelVoiceRecording() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        recordingFile?.delete()
        recordingFile = null
        isRecording = false
    }
    DisposableEffect(Unit) {
        onDispose { cancelVoiceRecording() }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginVoiceRecording() else errorMessage = "Permissão de microfone negada."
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
                        callError = it.userMessage()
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
        val channel = selected ?: throw IllegalStateException("Conversa não selecionada.")
        val mime = context.contentResolver.getType(uri) ?: fallbackMime
        val bytes = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalArgumentException("Não foi possível ler o arquivo.")
        }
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
            uploading = true
            runCatching { uploadPickedAttachment(uri, "application/octet-stream") }
                .onSuccess { errorMessage = null }
                .onFailure { errorMessage = it.userMessage() }
            uploading = false
        }
    }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            uploading = true
            runCatching { uploadPickedAttachment(uri) }
                .onSuccess { errorMessage = null }
                .onFailure { errorMessage = it.userMessage() }
            uploading = false
        }
    }

    fun openChannel(channel: ChannelItem) {
        initialChannelConsumed = true
        selected = channel
        errorMessage = null
    }
    fun closeChat() {
        cancelVoiceRecording()
        selected = null
        messages = emptyList()
        onConversationOpened(false)
    }
    fun sendMessage(channel: ChannelItem, text: String) {
        val value = text.trim()
        if (value.isEmpty() || sending) return
        sending = true
        scope.launch {
            runCatching { api.sendMessage(token, channel.id, value) }
                .onSuccess {
                    draft = ""
                    refreshMessages(channel)
                    scrollToLatestRequest++
                    errorMessage = null
                }
                .onFailure { errorMessage = it.userMessage() }
            sending = false
        }
    }
    fun startCall(channel: ChannelItem, kind: String) {
        if (callStarting) return
        callStarting = true
        scope.launch {
            runCatching { api.createCall(token, channel.id, kind) as JSONObject }
                .onSuccess {
                    outgoingCall = it
                    callError = null
                    errorMessage = null
                }
                .onFailure { errorMessage = it.userMessage() }
            callStarting = false
        }
    }
    fun toggleVoiceRecording(channel: ChannelItem) {
        if (isRecording) {
            finishVoiceRecording(channel)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            beginVoiceRecording()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Box(Modifier.fillMaxSize().background(TakoColors.Background)) {
        val activeChannel = selected
        if (activeChannel == null) {
            when (mode) {
                ChatDirectoryMode.CONTACTS -> ContactsDirectory(
                    api = api,
                    token = token,
                    channels = channels,
                    conversationChannelIds = conversationChannelIds,
                    loading = loading,
                    refreshing = refreshing,
                    search = search,
                    errorMessage = errorMessage,
                    onSearchChange = { search = it },
                    onRefresh = { scope.launch { refreshChannels() } },
                    onOpenChannel = { openChannel(it) },
                    onDismissError = { errorMessage = null }
                )
                ChatDirectoryMode.GROUPS -> GroupsDirectory(
                    api = api,
                    token = token,
                    channels = channels,
                    communities = communities,
                    conversationChannelIds = conversationChannelIds,
                    loading = loading,
                    refreshing = refreshing,
                    search = search,
                    errorMessage = errorMessage,
                    onSearchChange = { search = it },
                    onRefresh = { scope.launch { refreshChannels() } },
                    onOpenChannel = { openChannel(it) },
                    onChanged = { scope.launch { refreshChannels() } },
                    onDismissError = { errorMessage = null }
                )
            }
        } else {
            ChatConversation(
                api = api,
                token = token,
                channel = activeChannel,
                currentUserId = currentUserId,
                messages = messages,
                messagesLoading = messagesLoading,
                draft = draft,
                onDraftChange = { draft = it },
                sending = sending,
                uploading = uploading,
                isRecording = isRecording,
                errorMessage = errorMessage,
                messageListState = messageListState,
                onBack = { closeChat() },
                onSend = { sendMessage(activeChannel, it) },
                onPickPhotos = {
                    photoVideoPicker.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageAndVideo
                        )
                    )
                },
                onPickFile = { attachmentPicker.launch(arrayOf("*/*")) },
                onToggleVoice = { toggleVoiceRecording(activeChannel) },
                onVoiceCall = { startCall(activeChannel, "audio") },
                onVideoCall = { startCall(activeChannel, "video") },
                onDismissError = { errorMessage = null }
            )
        }
    }

    if (incomingCall != null || outgoingCall != null || activeCall != null) {
        val call = activeCall ?: incomingCall ?: outgoingCall ?: JSONObject()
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
            errorMessage = callError,
            onToggleMicrophone = { scope.launch { runCatching { callSession.toggleMicrophone() }.onFailure { callError = it.userMessage() } } },
            onToggleSpeaker = { runCatching { callSession.toggleSpeaker() }.onFailure { callError = it.userMessage() } },
            onToggleCamera = { scope.launch { runCatching { callSession.toggleCamera() }.onFailure { callError = it.userMessage() } } },
            onSwitchCamera = { runCatching { callSession.switchCamera() }.onFailure { callError = it.userMessage() } },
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
}

private fun Throwable.userMessage(): String = message?.takeIf { it.isNotBlank() }
    ?: "Não foi possível concluir. Tente novamente."
