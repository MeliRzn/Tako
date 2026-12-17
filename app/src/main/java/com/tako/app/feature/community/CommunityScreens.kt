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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import com.tako.app.data.remote.AuthApiException
import com.tako.app.ui.components.TakoUserIdentity
import com.tako.app.ui.components.TakoUserProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private val Panel = Color(0xFF09090C)
private val Raised = Color(0xFF15151A)
private val Edge = Color(0xFF24242B)
private val Accent = Color(0xFF716BFF)
private const val MANAGE_SERVERS = "__manage_servers__"

@Composable
fun CommunitiesScreen(api: CommunityApi, token: String, onOpenChannel: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var friends by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var incomingFriends by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var friendQuery by rememberSaveable { mutableStateOf("") }
    var showFriendSearch by rememberSaveable { mutableStateOf(false) }
    var selectedCommunityId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var showServerMenu by remember { mutableStateOf(false) }
    var showCreateChannel by remember { mutableStateOf(false) }
    var newChannelName by rememberSaveable { mutableStateOf("") }
    var privateChannel by rememberSaveable { mutableStateOf(false) }
    var newChannelMood by rememberSaveable { mutableStateOf("geral") }
    var newChannelCategory by rememberSaveable { mutableStateOf("") }
    var memberSearch by rememberSaveable { mutableStateOf("") }
    var serverMembers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var allowedUserIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var allowedRoleNames by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedChannelType by rememberSaveable { mutableStateOf("text") }
    var editingChannel by remember { mutableStateOf<ChannelItem?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        runCatching {
            communities = api.communities(token)
            if (selectedCommunityId.isBlank() || selectedCommunityId == MANAGE_SERVERS) channels = emptyList()
            runCatching { api.friends(token) }.onSuccess { relations ->
                friends = relations.asFriendList("friends")
                incomingFriends = relations.asFriendList("incoming")
            }.onFailure { friends = emptyList(); incomingFriends = emptyList() }
            if (selectedCommunityId.isNotBlank() && selectedCommunityId != MANAGE_SERVERS && communities.none { it.id == selectedCommunityId }) {
                selectedCommunityId = ""
            }
        }.onFailure { error = it.message ?: "Não foi possível carregar os servidores." }
        loading = false
    }
    LaunchedEffect(token) {
        selectedCommunityId = ""
        channels = emptyList()
        friends = emptyList()
        incomingFriends = emptyList()
        showCreateChannel = false
        editingChannel = null
        privateChannel = false
        allowedUserIds = emptySet()
        allowedRoleNames = emptySet()
        reload()
    }
    LaunchedEffect(token, selectedCommunityId) {
        if (selectedCommunityId.isNotBlank() && selectedCommunityId != MANAGE_SERVERS) {
            var firstLoad = true
            while (true) {
                if (firstLoad) loading = true
                runCatching { api.communityChannels(token, selectedCommunityId) }
                    .onSuccess { channels = it; error = null }
                    .onFailure {
                        if ((it as? AuthApiException)?.statusCode == 403 || (it as? AuthApiException)?.statusCode == 404) channels = emptyList()
                        error = it.message ?: "Não foi possível carregar os canais deste servidor."
                    }
                loading = false
                firstLoad = false
                delay(15_000)
            }
        } else channels = emptyList()
    }
    fun selectCommunity(id: String) {
        if (id != selectedCommunityId) channels = emptyList()
        selectedCommunityId = id
    }
    val selectedCommunity = communities.firstOrNull { it.id == selectedCommunityId }
    LaunchedEffect(showCreateChannel, selectedCommunityId, token) {
        if (showCreateChannel && selectedCommunityId.isNotBlank()) {
            serverMembers = runCatching { api.communityMembers(token, selectedCommunityId) }.getOrDefault(emptyList())
        }
    }
    val communityChannels = channels.filter { it.communityId == selectedCommunityId }
    editingChannel?.let { channel ->
        ChannelAccessEditDialog(api, token, selectedCommunityId, channel, selectedCommunity?.roleNames.orEmpty(),
            onClose = { editingChannel = null },
            onSaved = { scope.launch { runCatching { api.communityChannels(token, selectedCommunityId) }.onSuccess { channels = it }.onFailure { error = it.message } } })
    }

    if (showCreateChannel && selectedCommunity != null) {
        AlertDialog(
            onDismissRequest = { showCreateChannel = false },
            title = { Text("Criar canal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newChannelName,
                        onValueChange = { newChannelName = it.take(48) },
                        label = { Text("Nome do canal") },
                        placeholder = { Text("novo-canal") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = newChannelMood, onValueChange = { newChannelMood = it.take(20) }, label = { Text("Descrição curta (mood)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newChannelCategory, onValueChange = { newChannelCategory = it.take(64) }, label = { Text("Categoria (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Tipo de canal", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    ChannelTypeOption("text", "Texto", "Chat por mensagens", Icons.Filled.Tag, true, selectedChannelType == "text") { selectedChannelType = "text" }
                    ChannelTypeOption("voice", "Voz", "Conversa de voz em tempo real", Icons.Filled.VolumeUp, true, selectedChannelType == "voice") { selectedChannelType = "voice" }
                    ChannelTypeOption("forum", "Fórum", "Tópicos e discussões", Icons.Filled.Forum, true, selectedChannelType == "forum") { selectedChannelType = "forum" }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Canal privado")
                            Text("Sem permissões extras, só proprietário e administradores terão acesso.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF92929D))
                        }
                        Switch(checked = privateChannel, onCheckedChange = { privateChannel = it; allowedUserIds = emptySet(); allowedRoleNames = emptySet() })
                    }
                    if (privateChannel) {
                        Text("Cargos autorizados", style = MaterialTheme.typography.titleSmall)
                        selectedCommunity.roleNames.forEach { role ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = role in allowedRoleNames, onCheckedChange = { checked -> allowedRoleNames = if (checked) allowedRoleNames + role else allowedRoleNames - role })
                                Text(role)
                            }
                        }
                        Text("Membros autorizados", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(memberSearch, { memberSearch = it }, label = { Text("Buscar membros") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Column(Modifier.height(150.dp)) {
                            serverMembers.filter { memberSearch.isBlank() || it.optString("name").contains(memberSearch, true) || it.optString("handle").contains(memberSearch, true) }
                                .forEach { member ->
                                    val userId = member.optString("id")
                                    if (userId.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = userId in allowedUserIds, onCheckedChange = { checked -> allowedUserIds = if (checked) allowedUserIds + userId else allowedUserIds - userId })
                                        Text(member.optString("name", member.optString("handle", "Membro")), modifier = Modifier.weight(1f))
                                        TextButton(onClick = { allowedUserIds = if (userId in allowedUserIds) allowedUserIds - userId else allowedUserIds + userId }) { Text(if (userId in allowedUserIds) "Remover" else "Adicionar") }
                                    }
                                }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newChannelName.trim().isNotEmpty(),
                    onClick = {
                        val channelName = newChannelName.trim()
                        scope.launch {
                            runCatching {
                                api.createChannel(
                                    token = token,
                                    name = channelName,
                                    mood = newChannelMood.trim().ifBlank { "geral" },
                                    communityId = selectedCommunity.id,
                                    category = newChannelCategory.trim().ifBlank { null },
                                    type = selectedChannelType,
                                    isPrivate = privateChannel,
                                    allowedUsers = allowedUserIds.toList(),
                                    allowedRoles = allowedRoleNames.toList()
                                )
                            }.onSuccess {
                                newChannelName = ""
                                privateChannel = false
                                showCreateChannel = false
                                error = null
                                reload()
                            }.onFailure { error = it.message ?: "Não foi possível criar o canal." }
                        }
                    }
                ) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = { showCreateChannel = false }) { Text("Cancelar") } }
        )
    }

    Row(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier.width(72.dp).fillMaxSize().background(Color(0xFF050506)).padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (selectedCommunityId.isBlank()) Accent else Raised)
                    .border(1.dp, if (selectedCommunityId.isBlank()) Accent else Edge, RoundedCornerShape(16.dp))
                    .clickable { selectCommunity("") },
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
                            .clickable { selectCommunity(item.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(item.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                item {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(Raised).clickable { selectCommunity(MANAGE_SERVERS) },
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(selectedCommunity?.name ?: when (selectedCommunityId) { "" -> "Amigos"; MANAGE_SERVERS -> "Servidores"; else -> "Servidores" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (selectedCommunity != null) {
                            Box {
                                IconButton(onClick = { showServerMenu = true }) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Opções do servidor", tint = Color.White)
                                }
                                DropdownMenu(expanded = showServerMenu, onDismissRequest = { showServerMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Criar canal") },
                                        leadingIcon = { Icon(Icons.Filled.Add, null) },
                                        onClick = { showServerMenu = false; newChannelName = ""; showCreateChannel = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Atualizar canais") },
                                        onClick = { showServerMenu = false; scope.launch { reload() } }
                                    )
                                }
                            }
                        }
                    }
                    Text(when (selectedCommunityId) { "" -> "CONTATOS E MENSAGENS"; MANAGE_SERVERS -> "CRIAR OU ENTRAR"; else -> "CANAIS DO SERVIDOR" }, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8C8C98), letterSpacing = 1.sp)
                }
                TextButton(onClick = { scope.launch { reload() } }) { Text("Atualizar", color = Color(0xFFA6A0FF)) }
            }
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (selectedCommunity != null) {
                        if (communityChannels.isEmpty()) item {
                            Text("Este servidor ainda não tem canais.", color = Color(0xFF8E8E99), modifier = Modifier.padding(vertical = 10.dp))
                        }
                        communityChannels.groupBy { it.category.ifBlank { "CANAIS DE TEXTO" } }.forEach { (category, sectionChannels) ->
                            item(key = "category:$category") { SectionLabel(category) }
                            items(sectionChannels, key = { it.id }) { channel ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenChannel(channel.id) }
                                        .padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (channel.isPrivate) Icon(Icons.Filled.Lock, "Canal privado", tint = Color(0xFF858591), modifier = Modifier.size(16.dp))
                                    Icon(when (channel.type) { "voice" -> Icons.Filled.VolumeUp; "forum" -> Icons.Filled.Forum; else -> Icons.Filled.Tag }, null, tint = Color(0xFF858591), modifier = Modifier.size(20.dp))
                                    Text(channel.name, Modifier.padding(start = 10.dp).weight(1f), color = Color(0xFFD5D5DD), style = MaterialTheme.typography.bodyLarge)
                                    Text(channel.mood, color = Color(0xFF777780), style = MaterialTheme.typography.labelSmall)
                                    TextButton(onClick = { editingChannel = channel }) { Text("⋮", color = Color(0xFF858591)) }
                                }
                            }
                        }
                    } else if (selectedCommunityId.isBlank()) {
                        item {
                            Text("Amigos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 12.dp))
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showFriendSearch = !showFriendSearch; searchResults = emptyList() }, modifier = Modifier.weight(1f)) {
                                    Text(if (showFriendSearch) "Fechar busca" else "＋ Adicionar amigo")
                                }
                                TextButton(onClick = { scope.launch { reload() } }) { Text("Atualizar") }
                            }
                        }
                        if (showFriendSearch) item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = friendQuery,
                                    onValueChange = { friendQuery = it.take(24) },
                                    label = { Text("Buscar por usuário") },
                                    placeholder = { Text("mínimo 3 caracteres") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { scope.launch {
                                        runCatching { api.searchUsers(token, friendQuery.trim()) }
                                            .onSuccess { searchResults = it; error = null }
                                            .onFailure { error = it.message ?: "Não foi possível buscar usuários." }
                                    } },
                                    enabled = friendQuery.trim().length >= 3,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Buscar pessoas") }
                            }
                        }
                        if (incomingFriends.isNotEmpty()) {
                            item { SectionLabel("SOLICITAÇÕES RECEBIDAS") }
                            items(incomingFriends, key = { "incoming:${it.optString("id")}" }) { friend ->
                                FriendRow(friend, actionLabel = "Aceitar") {
                                    val id = friend.optString("id")
                                    scope.launch {
                                        runCatching { api.requestFriend(token, id) }
                                            .onSuccess { error = null; reload() }
                                            .onFailure { error = it.message ?: "Não foi possível aceitar a solicitação." }
                                    }
                                }
                            }
                        }
                        if (searchResults.isNotEmpty()) {
                            item { SectionLabel("RESULTADOS") }
                            items(searchResults, key = { "search:${it.optString("id")}" }) { person ->
                                FriendRow(person, actionLabel = "Adicionar") {
                                    val id = person.optString("id")
                                    scope.launch {
                                        runCatching { api.requestFriend(token, id) }
                                            .onSuccess { error = null; searchResults = emptyList(); showFriendSearch = false; reload() }
                                            .onFailure { error = it.message ?: "Não foi possível enviar a solicitação." }
                                    }
                                }
                            }
                        }
                        item { SectionLabel("SEUS AMIGOS") }
                        if (friends.isEmpty()) item {
                            Text("Seus amigos aparecerão aqui.", color = Color(0xFF8E8E99), modifier = Modifier.padding(vertical = 16.dp))
                        } else items(friends, key = { it.optString("id") }) { friend ->
                            val id = friend.optString("id")
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised)
                                    .clickable {
                                        if (id.isNotBlank()) scope.launch {
                                            runCatching { api.openDm(token, id) }
                                                .onSuccess { dm ->
                                                    val channelId = (dm as? JSONObject)?.let {
                                                        it.optString("id").ifBlank { it.optString("channel") }
                                                    }.orEmpty()
                                                    if (channelId.isNotBlank()) onOpenChannel(channelId)
                                                    else error = "A API não retornou o canal da conversa."
                                                }
                                                .onFailure { error = it.message ?: "Não foi possível abrir a conversa." }
                                        }
                                    }.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ServerBadge(friend.optString("name", friend.optString("handle", "?")), Modifier.size(44.dp))
                                Column(Modifier.padding(start = 12.dp)) {
                                    TakoUserIdentity(TakoUserProfile.fromJson(friend), fontSize = 16.sp, badgeSize = 17.dp, color = Color.White)
                                    Text("Abrir conversa", color = Color(0xFF8E8E99), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    } else {
                        item {
                            Text("Seus servidores", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 12.dp))
                        }
                        items(communities, key = { it.id }) { item ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised)
                                    .clickable { selectCommunity(item.id) }.padding(14.dp),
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
                                    .onSuccess { created ->
                                        val newCommunityId = (created as? JSONObject)?.optString("id").orEmpty()
                                        name = ""
                                        if (newCommunityId.isBlank()) {
                                            error = "O servidor foi criado, mas a API não retornou seu identificador."
                                        } else {
                                            selectCommunity(newCommunityId)
                                        }
                                        reload()
                                    }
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

private fun Any.asFriendList(key: String): List<JSONObject> {
    val array = when (this) {
        is org.json.JSONArray -> this
        is JSONObject -> optJSONArray(key) ?: if (key == "friends") optJSONArray("items") ?: optJSONArray("users") else null
        else -> null
    } ?: return emptyList()
    return (0 until array.length()).mapNotNull(array::optJSONObject)
}

@Composable
private fun FriendRow(friend: JSONObject, actionLabel: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ServerBadge(friend.optString("name", friend.optString("handle", "?")), Modifier.size(42.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            TakoUserIdentity(TakoUserProfile.fromJson(friend), fontSize = 16.sp, badgeSize = 17.dp, color = Color.White)
            Text("@${friend.optString("handle")}", color = Color(0xFF8E8E99), style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onAction) { Text(actionLabel, color = Accent) }
    }
}

@Composable
private fun ChannelTypeOption(
    value: String,
    title: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onSelect).padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (enabled) Color(0xFFB8B8C2) else Color(0xFF666670), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, color = if (enabled) Color.White else Color(0xFF9999A3))
            Text(description, color = Color(0xFF858591), style = MaterialTheme.typography.bodySmall)
        }
        RadioButton(selected = selected, onClick = onSelect, enabled = enabled)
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
fun ConversationsScreen(
    api: CommunityApi,
    token: String,
    initialChannelId: String? = null,
    currentUserId: String = "",
    onOpenFriends: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var friends by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var conversations by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun refreshChannels() {
        loading = true
        runCatching {
            conversations = api.conversations(token)
            channels = conversations.mapNotNull { row ->
                val ch = row.optJSONObject("channel") ?: return@mapNotNull null
                val peers = ch.optJSONArray("participants")?.let { values -> (0 until values.length()).map { values.optString(it) } } ?: emptyList()
                ChannelItem(ch.optString("id"), ch.optString("name"), ch.optString("mood"), ch.optString("community"), ch.optString("category"), peers, ch.optString("type", "text"))
            }
            friends = runCatching { api.friends(token).asFriendList("friends") }.getOrDefault(emptyList())
            if (!initialChannelId.isNullOrBlank()) {
                selected = channels.firstOrNull { it.id == initialChannelId }
                    ?: runCatching { api.channelDetails(token, initialChannelId) }.getOrNull()
            }
        }.onSuccess { error = null }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
        loading = false
    }
    suspend fun refreshMessages(channel: ChannelItem) {
        runCatching { api.messages(token, channel.id) }
            .onSuccess { messages = it }
            .onFailure { failure ->
                val status = (failure as? AuthApiException)?.statusCode
                if (status == 403 || status == 404) {
                    messages = emptyList()
                    selected = null
                    runCatching { refreshChannels() }
                }
                error = failure.message ?: "Não foi possível carregar mensagens."
            }
    }
    suspend fun openFriendDm(userId: String) {
        runCatching { api.openDm(token, userId) }
            .onSuccess { opened ->
                val id = (opened as? JSONObject)?.optString("id").orEmpty()
                refreshChannels()
                selected = channels.firstOrNull { it.id == id }
                if (selected == null) error = "A conversa foi criada, mas não apareceu na lista da API."
            }
            .onFailure { error = it.message ?: "Não foi possível iniciar a conversa." }
    }
    LaunchedEffect(token) {
        channels = emptyList(); conversations = emptyList(); messages = emptyList(); selected = null
        refreshChannels()
    }
    LaunchedEffect(token, initialChannelId) { if (!initialChannelId.isNullOrBlank()) refreshChannels() }
    fun conversationChannel(row: JSONObject): JSONObject = row.optJSONObject("channel") ?: JSONObject()
    fun directMessageTitle(row: JSONObject): String {
        val channel = conversationChannel(row)
        val channelName = channel.optString("name")
        if ((channel.optJSONArray("participants")?.length() ?: 0) > 2) return channelName.ifBlank { "Grupo" }
        val members = row.optJSONArray("members")
        val otherMember = members?.let { list ->
            (0 until list.length()).mapNotNull(list::optJSONObject).firstOrNull { it.optString("id") != currentUserId }
        }
        val peerId = otherMember?.optString("id")
            ?: channel.optJSONArray("participants")?.let { peers ->
                (0 until peers.length()).map { peers.optString(it) }.firstOrNull { it != currentUserId }
            }
        val peer = otherMember ?: friends.firstOrNull { it.optString("id") == peerId }
        return peer?.optString("name")?.takeIf(String::isNotBlank)
            ?: peer?.optString("handle")?.takeIf(String::isNotBlank)
            ?: channelName.takeIf { it.isNotBlank() && it != "DM" }
            ?: "Conversa"
    }
    fun conversationPreview(row: JSONObject): String {
        val last = row.optJSONObject("last_message") ?: return "Inicie uma conversa"
        val text = last.optString("text").ifBlank { "[conteúdo]" }
        val author = last.optJSONObject("author")?.optString("name").orEmpty()
        return if (author.isBlank()) text else "$author: $text"
    }

    LaunchedEffect(token, selected?.id) {
        val active = selected ?: return@LaunchedEffect
        refreshMessages(active)
        while (selected?.id == active.id) {
            val access = runCatching { api.channelDetails(token, active.id) }
            val status = (access.exceptionOrNull() as? AuthApiException)?.statusCode
            if (status == 403 || status == 404) {
                messages = emptyList()
                selected = null
                error = "Seu acesso a esta conversa foi removido."
                break
            }
            runCatching {
                withTimeoutOrNull(10_000) {
                    api.liveEvents(token, active.id).collect { raw ->
                    val type = runCatching { JSONObject(raw).optString("type") }.getOrDefault("")
                    if (type == "message") refreshMessages(active)
                    }
                }
            }
            delay(2_000)
        }
    }

    if (selected == null) {
        Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Mensagens", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = onOpenFriends) { Text("＋", style = MaterialTheme.typography.headlineMedium, color = Accent) }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar conversas") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                leadingIcon = { Icon(Icons.Filled.ChatBubbleOutline, null) }
            )
            LazyRow(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Column(Modifier.width(64.dp).clickable(onClick = onOpenFriends), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Add, "Adicionar amigo", tint = Color.White)
                            }
                            Text("Adicionar", color = Color(0xFFB8B8C2), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    items(friends, key = { "dm-friend:${it.optString("id")}" }) { friend ->
                        Column(
                            Modifier.width(64.dp).clickable { scope.launch { openFriendDm(friend.optString("id")) } },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                                Text(friend.optString("name", friend.optString("handle", "? ")).firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            TakoUserIdentity(TakoUserProfile.fromJson(friend), fontSize = 11.sp, badgeSize = 12.dp, color = Color(0xFFB8B8C2))
                        }
                    }
            }
            Spacer(Modifier.height(10.dp))
            Text("MENSAGENS DIRETAS", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            else if (conversations.isEmpty()) Text("Suas conversas privadas aparecerão aqui. Canais de servidores ficam na aba Comunidades.", color = Color(0xFF8D8D97), modifier = Modifier.padding(top = 20.dp))
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(conversations.filter { directMessageTitle(it).contains(search, true) }, key = { conversationChannel(it).optString("id") }) { row ->
                    val channelId = conversationChannel(row).optString("id")
                    val channel = channels.firstOrNull { it.id == channelId }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { if (channel != null) selected = channel }
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(52.dp).clip(CircleShape).background(Raised), contentAlignment = Alignment.Center) {
                            Text(directMessageTitle(row).firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            val members = row.optJSONArray("members")
                            val peerProfile = members?.let { list -> (0 until list.length()).mapNotNull(list::optJSONObject).firstOrNull { it.optString("id") != currentUserId } }
                            val participantCount = conversationChannel(row).optJSONArray("participants")?.length() ?: 0
                            if (participantCount <= 2 && peerProfile != null) TakoUserIdentity(TakoUserProfile.fromJson(peerProfile), modifier = Modifier.fillMaxWidth(), fontSize = 16.sp, badgeSize = 18.dp, color = Color.White)
                            else Text(directMessageTitle(row), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text((if (participantCount > 2) "Grupo privado · " else "Mensagem direta · ") + conversationPreview(row), color = Color(0xFF94949E), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        val unread = row.optInt("unread")
                        if (unread > 0) Box(Modifier.clip(CircleShape).background(Accent).padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(unread.coerceAtMost(99).toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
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
                    val dmRow = conversations.firstOrNull { conversationChannel(it).optString("id") == channel.id }
                    val peer = dmRow?.optJSONArray("members")?.let { list -> (0 until list.length()).mapNotNull(list::optJSONObject).firstOrNull { it.optString("id") != currentUserId } }
                    if (channel.isDirectMessage && peer != null) TakoUserIdentity(TakoUserProfile.fromJson(peer), fontSize = 18.sp, badgeSize = 20.dp, color = Color.White)
                    else Text(channel.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    Text(if (channel.communityId.isNotBlank()) "Servidor · ${channel.mood}" else if ((channel.participants.size) > 2) "Grupo privado" else "Conversa privada", color = Color(0xFF8E8E99), style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { scope.launch { refreshMessages(channel) } }) { Text("⌕", color = Color.White, style = MaterialTheme.typography.titleLarge) }
            }
            if (channel.type == "voice" && !channel.isDirectMessage) {
                LiveKitRoomPanel(api, token, channel.id) { error = it }
            } else {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), reverseLayout = false, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(messages, key = { it.id }) { message ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            Text(message.author.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.padding(start = 10.dp, top = 2.dp)) {
                            TakoUserIdentity(
                                TakoUserProfile.fromJson(message.authorProfile).mergePartial(JSONObject().put("name", message.author)),
                                modifier = Modifier.fillMaxWidth(), fontSize = 15.sp, badgeSize = 16.dp, color = Color.White
                            )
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
}
