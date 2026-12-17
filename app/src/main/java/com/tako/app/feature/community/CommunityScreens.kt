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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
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
import org.json.JSONObject

private val Panel = Color(0xFF09090C)
private val Raised = Color(0xFF15151A)
private val Edge = Color(0xFF24242B)
private val Accent = Color(0xFF716BFF)

@Composable
fun CommunitiesScreen(api: CommunityApi, token: String, onOpenChannel: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var friends by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedCommunityId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var showCreateGroup by rememberSaveable { mutableStateOf(false) }
    var groupName by rememberSaveable { mutableStateOf("") }
    var selectedParticipantIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        runCatching {
            communities = api.communities(token)
            channels = api.channels(token)
            runCatching { friends = api.friends(token).asUserList("friends") }
                .onFailure { friends = emptyList() }
            if (selectedCommunityId.isNotBlank() && communities.none { it.id == selectedCommunityId }) {
                selectedCommunityId = ""
            }
        }.onFailure { error = it.message ?: "Não foi possível carregar os servidores." }
        loading = false
    }
    LaunchedEffect(token) { reload() }
    val selectedCommunity = communities.firstOrNull { it.id == selectedCommunityId }
    val communityChannels = channels.filter { it.communityId == selectedCommunityId }

    if (showCreateGroup) {
        AlertDialog(
            onDismissRequest = { showCreateGroup = false },
            title = { Text("Criar grupo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(groupName, { groupName = it.take(48) }, label = { Text("Nome do grupo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Escolha participantes", style = MaterialTheme.typography.labelLarge)
                    LazyColumn(Modifier.height(220.dp)) {
                        items(friends, key = { "group-member:${it.optString("id")}" }) { friend ->
                            val id = friend.optString("id")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = id in selectedParticipantIds, onCheckedChange = { checked ->
                                    selectedParticipantIds = if (checked) selectedParticipantIds + id else selectedParticipantIds - id
                                })
                                Text(friend.optString("name", friend.optString("handle", "Usuário")), color = Color.White)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val participants = org.json.JSONArray().apply { selectedParticipantIds.forEach { put(it) } }
                    scope.launch {
                        runCatching { api.createGroup(token, groupName.trim(), participants) }
                            .onSuccess {
                                showCreateGroup = false
                                groupName = ""
                                selectedParticipantIds = emptySet()
                                reload()
                            }
                            .onFailure { error = it.message ?: "Não foi possível criar o grupo." }
                    }
                }, enabled = groupName.isNotBlank() && selectedParticipantIds.isNotEmpty()) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = { showCreateGroup = false }) { Text("Cancelar") } }
        )
    }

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
                    Text(selectedCommunity?.name ?: "Contatos e grupos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (selectedCommunity == null) "PESSOAS E COMUNIDADES" else "CANAIS DA COMUNIDADE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8C8C98), letterSpacing = 1.sp)
                }
                TextButton(onClick = {
                    if (selectedCommunity == null) showCreateGroup = true else scope.launch { reload() }
                }) { Text(if (selectedCommunity == null) "＋ Grupo" else "Atualizar", color = Color(0xFFA6A0FF)) }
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
                            Text("Contatos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
                        }
                        if (friends.isEmpty()) item {
                            Text("Seus contatos aparecerão aqui quando a API retornar amizades.", color = Color(0xFF8E8E99), modifier = Modifier.padding(vertical = 10.dp))
                        } else items(friends, key = { "contact:${it.optString("id")}" }) { friend ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised)
                                    .clickable {
                                        val friendId = friend.optString("id")
                                        if (friendId.isNotBlank()) scope.launch {
                                            runCatching { api.openDm(token, friendId) }
                                                .onSuccess { dm ->
                                                    val channelId = (dm as? JSONObject)?.let { it.optString("id").ifBlank { it.optString("channel_id") } }.orEmpty()
                                                    if (channelId.isNotBlank()) onOpenChannel(channelId)
                                                    else error = "A API não retornou o identificador da conversa."
                                                }
                                                .onFailure { error = it.message ?: "Não foi possível abrir a conversa." }
                                        }
                                    }.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ServerBadge(friend.optString("name", friend.optString("handle", "?")), Modifier.size(46.dp).clip(CircleShape))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    ContactIdentity(friend)
                                    Text("Toque para conversar", color = Color(0xFF8E8E99), style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(Icons.Filled.ChatBubbleOutline, null, tint = Accent)
                            }
                        }
                        item {
                            Text("Grupos e comunidades", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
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

private fun Any.asUserList(key: String): List<JSONObject> {
    val array = when (this) {
        is org.json.JSONArray -> this
        is JSONObject -> optJSONArray(key) ?: optJSONArray("items") ?: optJSONArray("users")
        else -> null
    } ?: return emptyList()
    return (0 until array.length()).mapNotNull(array::optJSONObject)
}

@Composable
private fun ContactIdentity(profile: JSONObject) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            profile.optString("name", profile.optString("handle", "Usuário")),
            modifier = Modifier.weight(1f, fill = false),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (profile.optBoolean("founder")) Text("Fundador", color = Color(0xFF161324), style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFB7ADFF)).padding(horizontal = 6.dp, vertical = 3.dp))
        if (profile.optBoolean("verified")) Text("Verificado", color = Color(0xFFBFE1FF), style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF163454)).padding(horizontal = 6.dp, vertical = 3.dp))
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
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var conversationFilter by rememberSaveable { mutableStateOf("Todas") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun refreshChannels() {
        loading = true
        runCatching {
            channels = api.channels(token)
            if (!initialChannelId.isNullOrBlank()) selected = channels.firstOrNull { it.id == initialChannelId }
        }.onSuccess { error = null }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
        loading = false
    }
    suspend fun refreshMessages(channel: ChannelItem) {
        runCatching { messages = api.messages(token, channel.id) }
            .onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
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
        Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Conversas", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Suas mensagens e grupos", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94949E))
                }
                TextButton(onClick = { scope.launch { refreshChannels() } }) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Add, "Atualizar conversas", tint = Accent)
                    }
                }
            }
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                placeholder = { Text("Buscar conversas") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                shape = RoundedCornerShape(18.dp),
                leadingIcon = { Icon(Icons.Filled.ChatBubbleOutline, null) }
            )
            LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Todas", "Privadas", "Comunidades")) { filter ->
                    FilterChip(
                        selected = conversationFilter == filter,
                        onClick = { conversationFilter = filter },
                        label = { Text(filter) },
                        shape = RoundedCornerShape(18.dp)
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("RECENTES", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.weight(1f))
                Text("${channels.size}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96))
            }
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            else if (channels.isEmpty()) Text("Suas conversas aparecerão aqui.", color = Color(0xFF8D8D97), modifier = Modifier.padding(top = 20.dp))
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(channels.filter { channel ->
                    channel.name.contains(search, true) && when (conversationFilter) {
                        "Privadas" -> channel.communityId.isBlank()
                        "Comunidades" -> channel.communityId.isNotBlank()
                        else -> true
                    }
                }, key = { it.id }) { channel ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { selected = channel }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(52.dp)
                                .clip(if (channel.communityId.isNotBlank()) RoundedCornerShape(17.dp) else CircleShape)
                                .background(if (channel.communityId.isNotBlank()) Color(0xFF28243D) else Raised),
                            contentAlignment = Alignment.Center
                        ) {
                            if (channel.communityId.isNotBlank()) Icon(Icons.Filled.Groups, null, tint = Color(0xFFB7ADFF))
                            else Text(channel.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(channel.name, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(if (channel.communityId.isNotBlank()) "# ${channel.mood} · servidor" else channel.mood, color = Color(0xFF94949E), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    } else {
        val channel = selected!!
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { selected = null; messages = emptyList() }) { Text("‹") }
                Column(Modifier.weight(1f)) {
                    Text(channel.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    Text(if (channel.communityId.isNotBlank()) "Servidor · ${channel.mood}" else "Conversa privada", color = Color(0xFF8E8E99), style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { scope.launch { refreshMessages(channel) } }) { Text("⌕", color = Color.White, style = MaterialTheme.typography.titleLarge) }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), reverseLayout = false, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(messages, key = { it.id }) { message ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            Text(message.author.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.padding(start = 10.dp, top = 2.dp)) {
                            Text(message.author, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text(message.text.ifBlank { "[conteúdo]" }, color = Color(0xFFE1E1E7), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, "Anexo", tint = Color(0xFFB3B3BD)) }
                OutlinedTextField(value = draft, onValueChange = { draft = it.take(4000) }, placeholder = { Text("Conversar em #${channel.name}") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp), singleLine = false)
                TextButton(onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) scope.launch {
                        runCatching { api.sendMessage(token, channel.id, text) }
                            .onSuccess { draft = ""; refreshMessages(channel); error = null }
                            .onFailure { error = it.message ?: "Falha ao enviar mensagem." }
                    }
                }, enabled = draft.isNotBlank()) { Text("Enviar", color = Accent) }
            }
        }
    }
}
