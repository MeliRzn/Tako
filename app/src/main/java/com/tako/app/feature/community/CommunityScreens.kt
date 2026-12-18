package com.tako.app.feature.community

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val Panel = Color(0xFF101815)
private val Raised = Color(0xFF17231C)
private val Edge = Color(0xFF26392D)
private val Accent = Color(0xFF35C779)

@Composable
fun CommunitiesScreen(api: CommunityApi, token: String, onOpenChannel: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var selectedCommunityId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var showCreateChannel by remember { mutableStateOf(false) }
    var channelName by rememberSaveable { mutableStateOf("") }
    var channelMood by rememberSaveable { mutableStateOf("") }
    var inviteResult by remember { mutableStateOf<String?>(null) }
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
                    ) { Icon(Icons.Filled.Add, "Criar servidor", tint = Accent) }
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
                    Text("CANAIS E COMUNIDADES", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9BB3A4), letterSpacing = 1.sp)
                }
                if (selectedCommunity != null) IconButton(onClick = { showCreateChannel = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "Criar canal", tint = Accent)
                }
                IconButton(onClick = { scope.launch { reload() } }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Atualizar", tint = Color(0xFFB7C9BD))
                }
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
                        item {
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                SectionLabel("CONVITES")
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { scope.launch {
                                    runCatching { api.createInvite(token, selectedCommunity.id) }
                                        .onSuccess { result ->
                                            inviteResult = when (result) {
                                                is JSONObject -> result.optString("code").ifBlank { result.optString("invite_code") }.ifBlank { result.optString("invite") }.ifBlank { result.optString("url") }.ifBlank { result.toString() }
                                                else -> result.toString()
                                            }
                                        }
                                        .onFailure { error = it.message ?: "Não foi possível gerar o convite." }
                                } }) { Text("Gerar convite", color = Accent) }
                            }
                            inviteResult?.let { Text("Convite: $it", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall) }
                        }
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
    if (showCreateChannel && selectedCommunity != null) {
        AlertDialog(
            onDismissRequest = { showCreateChannel = false },
            title = { Text("Criar canal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(channelName, { channelName = it.take(48) }, label = { Text("Nome do canal") }, singleLine = true)
                    OutlinedTextField(channelMood, { channelMood = it.take(80) }, label = { Text("Descrição") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { scope.launch {
                    runCatching { api.createChannel(token, channelName.trim(), channelMood.trim(), selectedCommunity.id) }
                        .onSuccess { channelName = ""; channelMood = ""; showCreateChannel = false; reload() }
                        .onFailure { error = it.message ?: "Não foi possível criar o canal." }
                } }, enabled = channelName.isNotBlank()) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = { showCreateChannel = false }) { Text("Cancelar") } }
        )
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
fun ConversationsScreen(api: CommunityApi, token: String, initialChannelId: String? = null) {
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var inboxPreviews by remember { mutableStateOf<Map<String, InboxPreview>>(emptyMap()) }
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var messageSearchActive by rememberSaveable { mutableStateOf(false) }
    var messageQuery by rememberSaveable { mutableStateOf("") }
    var searchedMessages by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var messageMenuId by remember { mutableStateOf<Int?>(null) }
    var starredMessageIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var pinnedMessageIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    suspend fun refreshChannels() {
        loading = true
        runCatching {
            channels = api.channels(token)
            runCatching { parseInbox(api.inbox(token), channels) }.onSuccess { parsed ->
                channels = parsed.first
                inboxPreviews = parsed.second
            }
            if (!initialChannelId.isNullOrBlank()) selected = channels.firstOrNull { it.id == initialChannelId }
                ?: ChannelItem(initialChannelId, "Conversa", "Mensagem direta", "")
        }.onSuccess { error = null }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
        loading = false
    }
    suspend fun refreshMessages(channel: ChannelItem) {
        runCatching {
            messages = api.messages(token, channel.id)
            messages.lastOrNull()?.let { latest -> runCatching { api.setReadCursor(token, channel.id, latest.id) } }
        }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
    }
    LaunchedEffect(token, initialChannelId) { refreshChannels() }
    LaunchedEffect(token, selected?.id) {
        val active = selected ?: return@LaunchedEffect
        refreshMessages(active)
        while (true) {
            runCatching {
                api.liveEvents(token, active.id).collect { raw ->
                    val type = runCatching { JSONObject(raw).optString("type") }.getOrDefault("")
                    if (type == "message") refreshMessages(active)
                }
            }
            delay(2_000)
        }
    }

    if (selected == null) {
        Column(Modifier.fillMaxSize().background(Color(0xFF080D0B)).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar conversas") },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                leadingIcon = { Icon(Icons.Filled.ChatBubbleOutline, null, tint = Color(0xFF91A699)) }
            )
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            else if (channels.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(64.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.ChatBubbleOutline, null, tint = Accent, modifier = Modifier.size(28.dp))
                        }
                        Text("Suas conversas aparecerão aqui", color = Color(0xFFE5EEE8), fontWeight = FontWeight.SemiBold)
                        Text("Entre em uma comunidade para começar.", color = Color(0xFF91A096), style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(channels.filter { it.name.contains(search, true) || it.mood.contains(search, true) }, key = { it.id }) { channel ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { selected = channel }
                            .padding(horizontal = 5.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val avatarColor = Color(0xFF245A3A)
                        Box(Modifier.size(54.dp).clip(CircleShape).background(avatarColor), contentAlignment = Alignment.Center) {
                            Text(channel.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        }
                        Column(Modifier.weight(1f).padding(start = 13.dp)) {
                            Text(channel.name, color = Color(0xFFE5EEE8), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            val preview = inboxPreviews[channel.id]
                            Text(
                                preview?.text?.takeIf { it.isNotBlank() }
                                    ?: if (channel.communityId.isNotBlank()) "${channel.mood} · Comunidade" else channel.mood,
                                color = Color(0xFF91A096), style = MaterialTheme.typography.bodyMedium, maxLines = 1
                            )
                        }
                        inboxPreviews[channel.id]?.unread?.takeIf { it > 0 }?.let { unread ->
                            Box(Modifier.clip(CircleShape).background(Accent).padding(horizontal = 7.dp, vertical = 3.dp)) {
                                Text(unread.coerceAtMost(99).toString(), color = Color(0xFF082013), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    } else {
        val channel = selected!!
        Column(Modifier.fillMaxSize().background(Color(0xFF080D0B))) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = null; messages = emptyList() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Voltar", tint = Color(0xFFE7F1EA))
                }
                Column(Modifier.weight(1f)) {
                    Text(channel.name, color = Color(0xFFE7F1EA), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(if (channel.communityId.isNotBlank()) "Comunidade · ${channel.mood}" else channel.mood, color = Color(0xFF91A096), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { messageSearchActive = !messageSearchActive; searchedMessages = null; messageQuery = "" }) {
                    Icon(Icons.Filled.Search, contentDescription = "Buscar mensagens", tint = Color(0xFFE7F1EA))
                }
            }
            if (messageSearchActive) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = messageQuery,
                        onValueChange = { messageQuery = it.take(120) },
                        placeholder = { Text("Buscar nesta conversa") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    IconButton(onClick = {
                        val query = messageQuery.trim()
                        if (query.isBlank()) searchedMessages = null
                        else scope.launch {
                            runCatching { parseMessageResults(api.channelsSearch(token, channel.id, query)) }
                                .onSuccess { searchedMessages = it }
                                .onFailure { error = it.message ?: "Não foi possível pesquisar as mensagens." }
                        }
                    }) { Icon(Icons.Filled.Search, contentDescription = "Pesquisar", tint = Accent) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            val visibleMessages = searchedMessages ?: messages
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), reverseLayout = false, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(visibleMessages, key = { it.id }) { message ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                            Text(message.author.firstOrNull()?.uppercase() ?: "?", color = Color(0xFFB9E5C8), fontWeight = FontWeight.Bold)
                        }
                        Column(
                            Modifier.weight(1f).padding(start = 9.dp).clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp))
                                .background(Color(0xFF17231C)).padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(message.author, color = Color(0xFF75D79A), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text(message.text.ifBlank { "[conteúdo]" }, color = Color(0xFFE3ECE6), style = MaterialTheme.typography.bodyLarge)
                        }
                        Box {
                            IconButton(onClick = { messageMenuId = message.id }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Ações da mensagem", tint = Color(0xFF91A096))
                            }
                            DropdownMenu(expanded = messageMenuId == message.id, onDismissRequest = { messageMenuId = null }) {
                                DropdownMenuItem(
                                    text = { Text("Reagir com ❤️") }, leadingIcon = { Icon(Icons.Filled.Favorite, null) },
                                    onClick = {
                                        messageMenuId = null
                                        scope.launch { runCatching { api.setReaction(token, channel.id, message.id, "❤️") }.onFailure { error = it.message } }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (message.id in starredMessageIds) "Remover dos favoritos" else "Favoritar") },
                                    leadingIcon = { Icon(Icons.Filled.Star, null) },
                                    onClick = {
                                        val starred = message.id !in starredMessageIds
                                        messageMenuId = null
                                        scope.launch {
                                            runCatching { api.starMessage(token, channel.id, message.id, starred) }
                                                .onSuccess { starredMessageIds = if (starred) starredMessageIds + message.id else starredMessageIds - message.id }
                                                .onFailure { error = it.message ?: "Não foi possível atualizar os favoritos." }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (message.id in pinnedMessageIds) "Desafixar mensagem" else "Fixar mensagem") },
                                    leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                                    onClick = {
                                        val pinned = message.id !in pinnedMessageIds
                                        messageMenuId = null
                                        scope.launch {
                                            runCatching { api.pinMessage(token, channel.id, message.id, pinned) }
                                                .onSuccess { pinnedMessageIds = if (pinned) pinnedMessageIds + message.id else pinnedMessageIds - message.id }
                                                .onFailure { error = it.message ?: "Não foi possível fixar a mensagem." }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, "Anexo", tint = Color(0xFFB7C9BD)) }
                OutlinedTextField(value = draft, onValueChange = { draft = it.take(4000) }, placeholder = { Text("Mensagem") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp), singleLine = false)
                IconButton(onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) scope.launch {
                        runCatching { api.sendMessage(token, channel.id, text) }
                            .onSuccess { draft = ""; refreshMessages(channel); error = null }
                            .onFailure { error = it.message ?: "Falha ao enviar mensagem." }
                    }
                }, enabled = draft.isNotBlank()) {
                    Icon(Icons.Filled.Send, contentDescription = "Enviar mensagem", tint = Accent)
                }
            }
        }
    }
}


private data class InboxPreview(val text: String, val unread: Int)

private fun parseMessageResults(raw: Any): List<ChatMessage> {
    val array = when (raw) {
        is JSONArray -> raw
        is JSONObject -> raw.optJSONArray("messages") ?: raw.optJSONArray("results") ?: raw.optJSONArray("items") ?: JSONArray()
        else -> JSONArray()
    }
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val author = item.optJSONObject("author")?.optString("name")
            ?: item.optString("author").takeIf { it.isNotBlank() }
            ?: item.optString("username").takeIf { it.isNotBlank() }
            ?: "Pessoa"
        ChatMessage(item.optInt("id"), author, item.optString("text").ifBlank { item.optString("message") })
    }
}

private fun parseInbox(raw: Any, existing: List<ChannelItem>): Pair<List<ChannelItem>, Map<String, InboxPreview>> {
    val rows = when (raw) {
        is JSONArray -> raw
        is JSONObject -> raw.optJSONArray("inbox") ?: raw.optJSONArray("items") ?: raw.optJSONArray("conversations") ?: JSONArray()
        else -> JSONArray()
    }
    val result = existing.toMutableList()
    val previews = mutableMapOf<String, InboxPreview>()
    for (index in 0 until rows.length()) {
        val row = rows.optJSONObject(index) ?: continue
        val channel = row.optJSONObject("channel") ?: row.optJSONObject("conversation")
        val id = row.optString("channel_id").ifBlank { row.optString("channelId") }
            .ifBlank { row.optString("conversation_id") }.ifBlank { channel?.optString("id").orEmpty() }
            .ifBlank { row.optString("id") }
        if (id.isBlank()) continue
        val lastMessage = row.optJSONObject("last_message") ?: row.optJSONObject("lastMessage")
        val preview = row.optString("preview").ifBlank { row.optString("last_message_text") }
            .ifBlank { row.optString("message") }.ifBlank { lastMessage?.optString("text").orEmpty() }
        val unread = row.optInt("unread_count", row.optInt("unread", 0)).coerceAtLeast(0)
        previews[id] = InboxPreview(preview, unread)
        if (result.none { it.id == id }) {
            val peer = row.optJSONObject("user") ?: row.optJSONObject("recipient")
            val title = row.optString("name").ifBlank { row.optString("title") }
                .ifBlank { peer?.optString("name").orEmpty() }.ifBlank { peer?.optString("username").orEmpty() }
                .ifBlank { lastMessage?.optString("author").orEmpty() }
            val communityId = row.optString("community_id").ifBlank { channel?.optString("community_id").orEmpty() }
            val mood = row.optString("mood").ifBlank { if (communityId.isNotBlank()) "Comunidade" else "Mensagem direta" }
            result.add(ChannelItem(id, title.ifBlank { "Conversa" }, mood, communityId))
        }
    }
    return result to previews
}
