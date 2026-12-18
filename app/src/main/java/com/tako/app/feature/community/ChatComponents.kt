package com.tako.app.feature.community

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.tako.app.R
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import com.tako.app.ui.theme.TakoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ContactsDirectory(
    api: CommunityApi,
    token: String,
    channels: List<ChannelItem>,
    conversationChannelIds: Set<String>,
    loading: Boolean,
    refreshing: Boolean,
    search: String,
    errorMessage: String?,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenChannel: (ChannelItem) -> Unit,
    onDismissError: () -> Unit
) {
    val contacts = channels.filter { channel ->
        channel.communityId.isBlank() && channel.memberCount <= 2 &&
            (conversationChannelIds.isEmpty() || channel.id in conversationChannelIds) &&
            (search.isBlank() || channel.name.contains(search, true) || channel.lastMessage.contains(search, true))
    }
    Column(Modifier.fillMaxSize().background(directoryBackground())) {
        DirectoryHeader(
            title = "Contatos",
            subtitle = "Suas conversas, sem ruído.",
            refreshing = refreshing,
            onRefresh = onRefresh
        )
        DirectorySearch(search, onSearchChange)
        errorMessage?.let {
            ErrorBanner(it, onDismissError, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        if (loading) {
            LoadingState(Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                item {
                    SectionHeader("Mensagens recentes", contacts.size, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
                if (contacts.isEmpty()) {
                    item { EmptyDirectory(search.isBlank()) }
                } else {
                    items(contacts, key = { it.id }) { channel ->
                        ContactRow(
                            api = api,
                            token = token,
                            channel = channel,
                            onClick = { onOpenChannel(channel) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GroupsDirectory(
    api: CommunityApi,
    token: String,
    channels: List<ChannelItem>,
    communities: List<CommunityItem>,
    conversationChannelIds: Set<String>,
    loading: Boolean,
    refreshing: Boolean,
    search: String,
    errorMessage: String?,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenChannel: (ChannelItem) -> Unit,
    onChanged: () -> Unit,
    onDismissError: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedCommunityId by rememberSaveable { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var communityName by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    var actionLoading by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    val selectedCommunity = communities.firstOrNull { it.id == selectedCommunityId }

    if (selectedCommunity != null) {
        CommunityChannels(
            community = selectedCommunity,
            channels = channels.filter { it.communityId == selectedCommunity.id },
            onBack = { selectedCommunityId = "" },
            onOpenChannel = onOpenChannel
        )
    } else {
        val groupChannels = channels.filter { channel ->
            // Server channels stay inside CommunityChannels. Only independent
            // multi-person conversations belong in this directory section.
            channel.communityId.isBlank() && channel.memberCount > 2 &&
                (conversationChannelIds.isEmpty() || channel.id in conversationChannelIds) &&
                (search.isBlank() || channel.name.contains(search, true) || channel.lastMessage.contains(search, true))
        }
        val visibleCommunities = communities.filter {
            search.isBlank() || it.name.contains(search, true)
        }
        Column(Modifier.fillMaxSize().background(directoryBackground())) {
            DirectoryHeader(
                title = "Grupos & servidores",
                subtitle = "Seus espaços coletivos.",
                refreshing = refreshing,
                onRefresh = onRefresh
            )
            DirectorySearch(search, onSearchChange)
            errorMessage?.let {
                ErrorBanner(it, onDismissError, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            if (loading) {
                LoadingState(Modifier.weight(1f))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    item {
                        SectionHeader("Seus servidores", visibleCommunities.size, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                    if (visibleCommunities.isEmpty()) {
                        item {
                            Text(
                                if (search.isBlank()) "Crie um servidor ou entre com um convite." else "Nenhum servidor encontrado.",
                                color = TakoColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        items(visibleCommunities, key = { it.id }) { community ->
                            ServerRow(community, onClick = { selectedCommunityId = community.id })
                        }
                    }
                    item {
                        SectionHeader(
                            title = "Conversas em grupo",
                            count = groupChannels.size,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)
                        )
                    }
                    if (groupChannels.isEmpty()) {
                        item {
                            Text(
                                if (search.isBlank()) "Seus grupos aparecerão aqui." else "Nenhuma conversa encontrada.",
                                color = TakoColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        items(groupChannels, key = { it.id }) { channel ->
                            GroupRow(channel, onClick = { onOpenChannel(channel) })
                        }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showCreate = true; actionError = null },
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(15.dp)
                            ) { Text("Criar servidor") }
                            Button(
                                onClick = { showJoin = true; actionError = null },
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TakoColors.Lavender,
                                    contentColor = TakoColors.OnLavender
                                )
                            ) { Text("Usar convite") }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialogLike(
            title = "Criar servidor",
            label = "Nome do servidor",
            value = communityName,
            onValueChange = { communityName = it.take(48) },
            actionLabel = "Criar",
            loading = actionLoading,
            errorMessage = actionError,
            onDismiss = { if (!actionLoading) showCreate = false },
            onAction = {
                val value = communityName.trim()
                if (value.isNotBlank() && !actionLoading) {
                    actionLoading = true
                    scope.launch {
                        runCatching { api.createCommunity(token, value) }
                            .onSuccess {
                                communityName = ""
                                showCreate = false
                                actionError = null
                                onChanged()
                            }
                            .onFailure { actionError = it.userMessage() }
                        actionLoading = false
                    }
                }
            }
        )
    }
    if (showJoin) {
        AlertDialogLike(
            title = "Entrar com convite",
            label = "Código do convite",
            value = invite,
            onValueChange = { invite = it.take(80) },
            actionLabel = "Entrar",
            loading = actionLoading,
            errorMessage = actionError,
            onDismiss = { if (!actionLoading) showJoin = false },
            onAction = {
                val value = invite.trim()
                if (value.isNotBlank() && !actionLoading) {
                    actionLoading = true
                    scope.launch {
                        runCatching { api.joinCommunity(token, value) }
                            .onSuccess {
                                invite = ""
                                showJoin = false
                                actionError = null
                                onChanged()
                            }
                            .onFailure { actionError = it.userMessage() }
                        actionLoading = false
                    }
                }
            }
        )
    }
}

@Composable
private fun AlertDialogLike(
    title: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    actionLabel: String,
    loading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onAction: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMessage?.let {
                    Text(it, color = TakoColors.Error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAction, enabled = value.isNotBlank() && !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(actionLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text("Cancelar") } }
    )
}

@Composable
private fun DirectoryHeader(title: String, subtitle: String, refreshing: Boolean, onRefresh: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(TakoColors.Lavender),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.tako_logo),
                    contentDescription = null,
                    tint = TakoColors.OnLavender,
                    modifier = Modifier.size(25.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("TAKO", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("seu espaço", color = TakoColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = !refreshing, modifier = Modifier.size(42.dp)) {
                if (refreshing) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp, color = TakoColors.Lavender)
                else Icon(
                    painter = painterResource(R.drawable.tako_refresh),
                    contentDescription = "Atualizar",
                    tint = TakoColors.TextSecondary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, color = TakoColors.TextPrimary)
        Text(subtitle, color = TakoColors.TextSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun DirectorySearch(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text("Buscar") },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.tako_search),
                contentDescription = null,
                tint = TakoColors.TextMuted,
                modifier = Modifier.size(21.dp)
            )
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Limpar busca", tint = TakoColors.TextMuted, modifier = Modifier.size(19.dp))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedContainerColor = TakoColors.Surface,
            unfocusedContainerColor = TakoColors.Surface,
            focusedBorderColor = TakoColors.Lavender,
            unfocusedBorderColor = TakoColors.OutlineSoft,
            focusedTextColor = TakoColors.TextPrimary,
            unfocusedTextColor = TakoColors.TextPrimary,
            cursorColor = TakoColors.Lavender
        )
    )
}

@Composable
private fun SectionHeader(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = TakoColors.TextSecondary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(count.toString(), color = TakoColors.TextMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ContactRow(api: CommunityApi, token: String, channel: ChannelItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(20.dp))
            .background(TakoColors.Surface).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (channel.peerId.isNotBlank()) {
            ContactAvatar(api, token, channel.peerId, channel.name, Modifier.size(52.dp))
        } else {
            InitialAvatar(channel.name, Modifier.size(52.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    channel.name.ifBlank { "Conversa" },
                    color = TakoColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (channel.peerVerified) {
                    Spacer(Modifier.width(5.dp))
                    Icon(Icons.Filled.CheckCircle, contentDescription = "Contato verificado", tint = TakoColors.Blue, modifier = Modifier.size(15.dp))
                }
            }
            Text(
                channel.lastMessage.ifBlank { channel.mood.ifBlank { "Toque para conversar" } },
                color = TakoColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (channel.unreadCount > 0) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(CircleShape).background(TakoColors.Mint).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(channel.unreadCount.toString(), color = TakoColors.OnMint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ServerRow(community: CommunityItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(20.dp))
            .background(TakoColors.Surface).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ServerAvatar(community.name, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(community.name, color = TakoColors.TextPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Servidor", color = TakoColors.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp))
        }
        Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null, tint = TakoColors.TextMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun GroupRow(channel: ChannelItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(20.dp))
            .background(TakoColors.Surface).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ServerAvatar(channel.name.ifBlank { "Grupo" }, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(channel.name.ifBlank { "Grupo" }, color = TakoColors.TextPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (channel.communityId.isNotBlank()) "Canal · ${channel.mood}" else "Grupo · ${channel.memberCount} participantes",
                color = TakoColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        if (channel.unreadCount > 0) {
            Box(Modifier.clip(CircleShape).background(TakoColors.Mint).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(channel.unreadCount.toString(), color = TakoColors.OnMint, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CommunityChannels(community: CommunityItem, channels: List<ChannelItem>, onBack: () -> Unit, onOpenChannel: (ChannelItem) -> Unit) {
    Column(Modifier.fillMaxSize().background(directoryBackground())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painter = painterResource(R.drawable.tako_back), contentDescription = "Voltar", tint = TakoColors.TextPrimary)
            }
            ServerAvatar(community.name, Modifier.size(44.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(community.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("CANAIS DO SERVIDOR", color = TakoColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (channels.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Este servidor ainda não tem canais.", color = TakoColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(channels, key = { it.id }) { channel -> GroupRow(channel, onClick = { onOpenChannel(channel) }) }
            }
        }
    }
}

@Composable
private fun EmptyDirectory(hasSearch: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 54.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(74.dp).clip(CircleShape).background(TakoColors.LavenderContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null, tint = TakoColors.Lavender, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            if (hasSearch) "Nada por aqui ainda" else "Sua conversa começa aqui",
            color = TakoColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Text(
            if (hasSearch) "Tente outro nome ou mensagem." else "Quando você conversar com alguém, esse espaço aparece aqui.",
            color = TakoColors.TextMuted,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 7.dp)
        )
    }
}

@Composable
private fun LoadingState(modifier: Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = TakoColors.Lavender, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TakoColors.ErrorContainer).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(message, color = TakoColors.Error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = onDismiss) { Text("OK", color = TakoColors.Error) }
    }
}

@Composable
fun ChatConversation(
    api: CommunityApi,
    token: String,
    channel: ChannelItem,
    currentUserId: String,
    messages: List<ChatMessage>,
    messagesLoading: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    sending: Boolean,
    uploading: Boolean,
    isRecording: Boolean,
    errorMessage: String?,
    messageListState: LazyListState,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onPickPhotos: () -> Unit,
    onPickFile: () -> Unit,
    onToggleVoice: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    onDismissError: () -> Unit
) {
    var showAttachmentMenu by remember(channel.id) { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    // The activity uses adjustResize. Adding imePadding here as well would
    // subtract the keyboard twice on devices that already resize the window.
    Column(Modifier.fillMaxSize().background(TakoColors.Background)) {
        ChatHeader(api, token, channel, onBack, onVoiceCall, onVideoCall)
        errorMessage?.let {
            ErrorBanner(it, onDismissError, Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
        }
        if (messagesLoading && messages.isEmpty()) {
            LoadingState(Modifier.weight(1f))
        } else {
            LazyColumn(
                state = messageListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (messages.isEmpty()) {
                    item { EmptyMessages(channel) }
                } else {
                    items(messages, key = { it.id }) { message ->
                        MessageBubble(api, token, channel, message, currentUserId)
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
        if (isRecording) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(TakoColors.Error))
                Spacer(Modifier.width(8.dp))
                Text("Gravando áudio…", color = TakoColors.Error, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onToggleVoice) { Text("Parar", color = TakoColors.Error) }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(TakoColors.Surface).padding(horizontal = 9.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                IconButton(onClick = { showAttachmentMenu = true }, enabled = !uploading, modifier = Modifier.size(42.dp)) {
                    if (uploading) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp, color = TakoColors.Lavender)
                    else Icon(
                        painter = painterResource(R.drawable.tako_add),
                        contentDescription = "Anexar",
                        tint = TakoColors.TextSecondary,
                        modifier = Modifier.size(23.dp)
                    )
                }
                DropdownMenu(expanded = showAttachmentMenu, onDismissRequest = { showAttachmentMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Fotos e vídeos") },
                        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null, tint = TakoColors.Lavender) },
                        onClick = {
                            showAttachmentMenu = false
                            onPickPhotos()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Documento ou arquivo") },
                        leadingIcon = { Icon(Icons.Filled.AttachFile, contentDescription = null, tint = TakoColors.Lavender) },
                        onClick = {
                            showAttachmentMenu = false
                            onPickFile()
                        }
                    )
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { onDraftChange(it.take(4000)) },
                placeholder = { Text("Escreva uma mensagem") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(22.dp),
                maxLines = 4,
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TakoColors.BackgroundDeep,
                    unfocusedContainerColor = TakoColors.BackgroundDeep,
                    focusedBorderColor = TakoColors.Lavender,
                    unfocusedBorderColor = TakoColors.OutlineSoft,
                    focusedTextColor = TakoColors.TextPrimary,
                    unfocusedTextColor = TakoColors.TextPrimary,
                    cursorColor = TakoColors.Lavender
                )
            )
            if (draft.isBlank()) {
                IconButton(onClick = onToggleVoice, modifier = Modifier.size(42.dp)) {
                    Icon(
                        if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (isRecording) "Parar gravação" else "Gravar áudio",
                        tint = if (isRecording) TakoColors.Error else TakoColors.Lavender,
                        modifier = Modifier.size(23.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = { onSend(draft) },
                    enabled = !sending && draft.isNotBlank(),
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(TakoColors.Lavender)
                ) {
                    if (sending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = TakoColors.OnLavender)
                    else Icon(
                        painter = painterResource(R.drawable.tako_send),
                        contentDescription = "Enviar mensagem",
                        tint = TakoColors.OnLavender,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatHeader(
    api: CommunityApi,
    token: String,
    channel: ChannelItem,
    onBack: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit
) {
    val direct = channel.communityId.isBlank() && channel.memberCount <= 2
    Row(
        Modifier.fillMaxWidth().background(TakoColors.Surface).padding(horizontal = 7.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(42.dp)) {
            Icon(painter = painterResource(R.drawable.tako_back), contentDescription = "Voltar", tint = TakoColors.TextPrimary, modifier = Modifier.size(23.dp))
        }
        if (direct && channel.peerId.isNotBlank()) {
            ContactAvatar(api, token, channel.peerId, channel.name, Modifier.size(42.dp))
        } else {
            ServerAvatar(channel.name.ifBlank { "Grupo" }, Modifier.size(42.dp))
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                channel.name.ifBlank { "Conversa" },
                color = TakoColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                when {
                    channel.communityId.isNotBlank() -> "Canal · ${channel.mood}"
                    channel.memberCount > 2 -> "Grupo · ${channel.memberCount} participantes"
                    else -> "Conversa privada"
                },
                color = TakoColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (direct) {
            IconButton(onClick = onVoiceCall, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Call, contentDescription = "Ligação de voz", tint = TakoColors.Lavender, modifier = Modifier.size(21.dp))
            }
            IconButton(onClick = onVideoCall, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Videocam, contentDescription = "Videochamada", tint = TakoColors.Lavender, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun EmptyMessages(channel: ChannelItem) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 70.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(68.dp).clip(CircleShape).background(TakoColors.LavenderContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null, tint = TakoColors.Lavender, modifier = Modifier.size(31.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Diga olá para ${channel.name.ifBlank { "essa conversa" }}", color = TakoColors.TextPrimary, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text("As mensagens ficam aqui, do seu jeito.", color = TakoColors.TextMuted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun MessageBubble(api: CommunityApi, token: String, channel: ChannelItem, message: ChatMessage, currentUserId: String) {
    val outgoing = message.authorId.isNotBlank() && message.authorId == currentUserId
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
        Column(Modifier.fillMaxWidth(0.88f), horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start) {
            if (channel.memberCount > 2 && !outgoing) {
                Text(message.author, color = TakoColors.Peach, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
            }
            Column(
                Modifier.clip(
                    RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomEnd = if (outgoing) 6.dp else 20.dp,
                        bottomStart = if (outgoing) 20.dp else 6.dp
                    )
                ).background(if (outgoing) TakoColors.Lavender else TakoColors.SurfaceRaised)
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (message.voiceDurationMs > 0 && message.attachment.isNotBlank()) {
                    VoiceMessagePlayer(api, token, message.attachment, message.id, message.voiceDurationMs, outgoing)
                } else if (message.attachment.isNotBlank()) {
                    AttachmentMessage(api, token, message.attachment, message.id, outgoing)
                }
                if (message.text.isNotBlank()) {
                    Text(
                        message.text,
                        color = if (outgoing) TakoColors.OnLavender else TakoColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                if (message.text.isBlank() && message.attachment.isBlank()) {
                    Text("[conteúdo]", color = if (outgoing) TakoColors.OnLavender else TakoColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun ContactAvatar(api: CommunityApi, token: String, userId: String, name: String, modifier: Modifier = Modifier.size(52.dp)) {
    var bitmap by remember(userId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(token, userId) {
        if (userId.isNotBlank()) {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { api.userImage(token, userId, "avatar") }
                withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            }.onSuccess { bitmap = it }
        }
    }
    Box(
        modifier.clip(CircleShape).background(avatarColor(name)).border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = "Foto de $name",
                modifier = Modifier.fillMaxSize().clip(CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(initials(name), color = TakoColors.OnLavender, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InitialAvatar(name: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(avatarColor(name)), contentAlignment = Alignment.Center) {
        Text(initials(name), color = TakoColors.OnLavender, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ServerAvatar(name: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(avatarColor(name)), contentAlignment = Alignment.Center) {
        Text(initials(name), color = TakoColors.OnLavender, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AttachmentMessage(api: CommunityApi, token: String, fileId: String, messageId: Int, outgoing: Boolean) {
    val context = LocalContext.current
    var image by remember(fileId) { mutableStateOf<ImageBitmap?>(null) }
    var attachmentFile by remember(fileId) { mutableStateOf<File?>(null) }
    var loading by remember(fileId) { mutableStateOf(true) }
    var loadError by remember(fileId) { mutableStateOf<String?>(null) }
    var showFullImage by remember(fileId) { mutableStateOf(false) }
    var reloadRequest by remember(fileId) { mutableIntStateOf(0) }

    LaunchedEffect(token, fileId, messageId, reloadRequest) {
        loading = true
        loadError = null
        runCatching {
            val bytes = withContext(Dispatchers.IO) { api.downloadFile(token, fileId) }
            val decoded = withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            if (decoded != null) {
                image = decoded
                attachmentFile = null
            } else {
                val file = withContext(Dispatchers.IO) {
                    File(context.cacheDir, "tako-attachment-$messageId-${fileId.hashCode()}").apply { writeBytes(bytes) }
                }
                attachmentFile = file
                image = null
            }
        }.onFailure { loadError = it.userMessage() }
        loading = false
    }

    Column(Modifier.fillMaxWidth()) {
        when {
            image != null -> Image(
                bitmap = image!!,
                contentDescription = "Imagem enviada",
                modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(15.dp)).clickable { showFullImage = true },
                contentScale = ContentScale.Crop
            )
            attachmentFile != null -> Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (outgoing) Color.White.copy(alpha = 0.18f) else TakoColors.Surface)
                    .clickable {
                        val file = attachmentFile ?: return@clickable
                        runCatching {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            )
                        }.onFailure { loadError = it.userMessage() }
                    }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, tint = if (outgoing) TakoColors.OnLavender else TakoColors.Lavender, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Text("Abrir arquivo anexado", color = if (outgoing) TakoColors.OnLavender else TakoColors.TextPrimary, style = MaterialTheme.typography.bodySmall)
            }
            loading -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp, color = if (outgoing) TakoColors.OnLavender else TakoColors.Lavender)
                Spacer(Modifier.width(8.dp))
                Text("Carregando anexo…", color = if (outgoing) TakoColors.OnLavender else TakoColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            loadError != null -> TextButton(onClick = { reloadRequest++ }) {
                Text("Tentar carregar novamente", color = if (outgoing) TakoColors.OnLavender else TakoColors.Lavender)
            }
        }
        loadError?.let {
            Text(it, color = if (outgoing) TakoColors.OnLavender else TakoColors.Error, style = MaterialTheme.typography.bodySmall)
        }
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
private fun VoiceMessagePlayer(
    api: CommunityApi,
    token: String,
    fileId: String,
    messageId: Int,
    durationMs: Int,
    outgoing: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember(messageId) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(messageId) { mutableStateOf(false) }
    var loading by remember(messageId) { mutableStateOf(false) }
    var playbackError by remember(messageId) { mutableStateOf<String?>(null) }
    var positionMs by remember(messageId) { mutableStateOf(0) }
    var totalMs by remember(messageId) { mutableStateOf(durationMs.coerceAtLeast(1)) }
    val bars = remember(fileId) { List(28) { index -> 5 + ((index * 17 + index * index * 3) % 18) } }
    val foreground = if (outgoing) TakoColors.OnLavender else TakoColors.Lavender
    val secondary = if (outgoing) TakoColors.OnLavender.copy(alpha = 0.65f) else TakoColors.TextMuted

    fun safelyPause() {
        val current = player ?: return
        if (runCatching { current.pause() }.isSuccess) playing = false
        else {
            runCatching { current.release() }
            player = null
            playing = false
            positionMs = 0
            playbackError = "O áudio foi reiniciado. Toque para reproduzir novamente."
        }
    }

    DisposableEffect(player) {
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

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (outgoing) Color.White.copy(alpha = 0.10f) else TakoColors.SurfaceSoft)
            .padding(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    if (loading) Unit
                    else if (playing) safelyPause()
                    else {
                        val current = player
                        if (current != null) {
                            if (runCatching { current.start() }.isSuccess) playing = true
                            else {
                                runCatching { current.release() }
                                player = null
                                positionMs = 0
                                playbackError = "Não foi possível continuar este áudio."
                            }
                        } else if (!loading) {
                            scope.launch {
                                loading = true
                                playbackError = null
                                runCatching {
                                    val bytes = withContext(Dispatchers.IO) { api.downloadFile(token, fileId) }
                                    require(bytes.size > 128) { "O arquivo de áudio está vazio ou incompleto." }
                                    val audioFile = withContext(Dispatchers.IO) {
                                        File(context.cacheDir, "tako-play-$messageId-${fileId.hashCode()}.m4a").apply { writeBytes(bytes) }
                                    }
                                    val next = MediaPlayer()
                                    next.setAudioAttributes(
                                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                                    )
                                    next.setOnPreparedListener { prepared ->
                                        runCatching {
                                            totalMs = prepared.duration.coerceAtLeast(1)
                                            prepared.start()
                                            player = prepared
                                            playing = true
                                        }.onFailure {
                                            playbackError = it.userMessage()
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
                                    playbackError = it.userMessage()
                                    loading = false
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(
                    if (outgoing) Color.White.copy(alpha = 0.16f) else TakoColors.LavenderContainer
                )
            ) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = foreground, strokeWidth = 2.dp)
                else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pausar áudio" else "Reproduzir áudio", tint = foreground, modifier = Modifier.size(27.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    bars.forEachIndexed { index, height ->
                        val played = index.toFloat() / bars.size <= positionMs.toFloat() / totalMs.coerceAtLeast(1)
                        Box(Modifier.weight(1f).height(height.dp).clip(RoundedCornerShape(2.dp)).background(if (played) foreground else secondary.copy(alpha = 0.45f)))
                    }
                }
                Text(
                    "Áudio  ·  ${positionMs / 60000}:${((positionMs / 1000) % 60).toString().padStart(2, '0')} / ${totalMs / 60000}:${((totalMs / 1000) % 60).toString().padStart(2, '0')}",
                    color = secondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        playbackError?.let { Text(it, color = if (outgoing) TakoColors.OnLavender else TakoColors.Error, style = MaterialTheme.typography.bodySmall) }
    }
}

private fun directoryBackground() = Brush.verticalGradient(listOf(TakoColors.BackgroundDeep, TakoColors.Background))

private fun initials(name: String): String = name.trim().split(Regex("\\s+"))
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercase() }
    .ifBlank { "?" }

private fun avatarColor(name: String): Color {
    val palette = listOf(TakoColors.Lavender, TakoColors.Mint, TakoColors.Peach, TakoColors.Pink, TakoColors.Blue)
    val index = ((name.hashCode().toLong() and 0x7fffffffL) % palette.size).toInt()
    return palette[index]
}

private fun Throwable.userMessage(): String = message?.takeIf { it.isNotBlank() }
    ?: "Não foi possível concluir. Tente novamente."
