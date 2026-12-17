package com.tako.app.feature.community

import android.Manifest
import android.graphics.Bitmap
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tako.app.BuildConfig
import coil.compose.AsyncImage
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Panel = Color(0xFF09090C)
private val Raised = Color(0xFF15151A)
private val Edge = Color(0xFF24242B)
private val Accent = Color(0xFF716BFF)

@Composable
fun CommunitiesScreen(api: CommunityApi, token: String, initialCommunityId: String? = null, onOpenChannel: (String, String) -> Unit = { _, _ -> }) {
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
            runCatching { friends = api.friends(token).asUserList("friends") }
                .onFailure { friends = emptyList() }
            if (selectedCommunityId.isNotBlank() && communities.none { it.id == selectedCommunityId }) {
                selectedCommunityId = ""
            }
        }.onFailure { error = it.message ?: "Não foi possível carregar os servidores." }
        loading = false
    }
    LaunchedEffect(token, initialCommunityId) {
        if (!initialCommunityId.isNullOrBlank()) selectedCommunityId = initialCommunityId
        reload()
    }
    LaunchedEffect(token, selectedCommunityId) {
        channels = emptyList()
        if (selectedCommunityId.isNotBlank()) {
            runCatching { api.communityChannels(token, selectedCommunityId) }
                .onSuccess { channels = it }
                .onFailure { error = it.message ?: "Não foi possível carregar os canais desta comunidade." }
        }
    }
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
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenChannel(channel.id, selectedCommunityId) }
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
                                                    if (channelId.isNotBlank()) onOpenChannel(channelId, "")
                                                    else error = "A API não retornou o identificador da conversa."
                                                }
                                                .onFailure { error = it.message ?: "Não foi possível abrir a conversa." }
                                        }
                                    }.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(friend, Modifier.size(46.dp))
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

private fun String.toChatTime(): String = runCatching {
    val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }
    val instant = parser.parse(this) ?: error("timestamp inválido")
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(instant)
}.getOrDefault("")

private fun Any.asUserList(key: String): List<JSONObject> {
    val array = when (this) {
        is org.json.JSONArray -> this
        is JSONObject -> optJSONArray(key) ?: optJSONArray("items") ?: optJSONArray("users")
        else -> null
    } ?: return emptyList()
    return (0 until array.length()).mapNotNull(array::optJSONObject)
}

private fun resolveBadgeUrl(reference: String?, fallback: String? = null): String? {
    val value = reference?.trim()?.takeIf(String::isNotBlank) ?: fallback ?: return null
    if (value.startsWith("https://", true)) {
        return runCatching {
            val uri = java.net.URI(value)
            value.takeIf { uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null }
        }.getOrNull()
    }
    if (!value.startsWith("/") || value.startsWith("//") || value.split('/').any { it == ".." }) return null
    return BuildConfig.API_BASE_URL.trimEnd('/') + value
}

@Composable
private fun ContactAvatar(profile: JSONObject, modifier: Modifier = Modifier) {
    val imageUrl = resolveBadgeUrl(profile.optString("avatar"))
    Box(modifier.clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
        if (imageUrl != null) AsyncImage(model = imageUrl, contentDescription = "Foto de ${profile.optString("name", "contato")}", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Text(profile.optString("name", profile.optString("handle", "? ")).firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
    }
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
        if (profile.optBoolean("founder")) AsyncImage(
            model = resolveBadgeUrl(profile.optString("founder_icon"), "/v1/badges/founder.png"),
            contentDescription = "Certificado de fundador",
            modifier = Modifier.size(18.dp)
        )
        if (profile.optBoolean("verified")) AsyncImage(
            model = resolveBadgeUrl(profile.optString("verified_icon"), "/v1/badges/verified.png"),
            contentDescription = "Conta verificada",
            modifier = Modifier.size(18.dp)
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
fun ConversationsScreen(
    api: CommunityApi,
    token: String,
    initialChannelId: String? = null,
    initialCommunityId: String? = null,
    currentUserId: String = "",
    onOpenCommunity: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var friends by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var communities by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun refreshChannels() {
        loading = true
        runCatching {
            // Inbox is sourced from conversations only; server channels load in CommunitiesScreen when entered.
            channels = api.conversations(token, currentUserId).filter { it.communityId.isBlank() }
            if (!initialChannelId.isNullOrBlank()) {
                selected = channels.firstOrNull { it.id == initialChannelId }
                if (selected == null && !initialCommunityId.isNullOrBlank()) {
                    selected = api.communityChannels(token, initialCommunityId).firstOrNull { it.id == initialChannelId }
                }
            }
        }.onSuccess { error = null }.onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
        loading = false
    }
    suspend fun refreshMessages(channel: ChannelItem) {
        runCatching { messages = api.messages(token, channel.id) }
            .onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
    }
    LaunchedEffect(token, initialChannelId, initialCommunityId) {
        refreshChannels()
        runCatching { friends = api.friends(token).asUserList("friends") }
            .onFailure { friends = emptyList() }
        runCatching { communities = api.communities(token) }
            .onFailure { communities = emptyList() }
    }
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
            Text("CONTATOS", Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            if (friends.isEmpty()) {
                Text("Seus amigos aparecerão aqui.", color = Color(0xFF8D8D97), style = MaterialTheme.typography.bodySmall)
            } else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(friends, key = { "inbox-friend:${it.optString("id")}" }) { friend ->
                    Column(Modifier.width(64.dp).clickable {
                        val friendId = friend.optString("id")
                        if (friendId.isNotBlank()) scope.launch {
                            runCatching { api.openDm(token, friendId) }
                                .onSuccess { response ->
                                    val channelId = (response as? JSONObject)?.let { it.optString("id").ifBlank { it.optString("channel_id") }.ifBlank { it.optString("channel") } }.orEmpty()
                                    refreshChannels()
                                    selected = channels.firstOrNull { it.id == channelId }
                                    if (selected == null) error = "A API não retornou a conversa privada."
                                }
                                .onFailure { error = it.message ?: "Não foi possível abrir a conversa." }
                        }
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        ContactAvatar(friend, Modifier.size(52.dp))
                        Text(friend.optString("name", friend.optString("handle", "Pessoa")), color = Color(0xFFB8B8C2), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (communities.isNotEmpty()) {
                Text("GRUPOS", Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(communities, key = { "inbox-community:${it.id}" }) { community ->
                        Column(Modifier.width(64.dp).clickable { onOpenCommunity(community.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            ServerBadge(community.name, Modifier.size(50.dp))
                            Text(community.name, color = Color(0xFFB8B8C2), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("CONVERSAS RECENTES", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96), fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.weight(1f))
                Text("${channels.size}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B8B96))
            }
            if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
            else if (channels.isEmpty()) Text("Suas conversas aparecerão aqui.", color = Color(0xFF8D8D97), modifier = Modifier.padding(top = 20.dp))
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(channels.filter { it.name.contains(search, true) && it.communityId.isBlank() }, key = { it.id }) { channel ->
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
        val context = LocalContext.current
        var replyTarget by remember(channel.id) { mutableStateOf<ChatMessage?>(null) }
        var recording by remember(channel.id) { mutableStateOf(false) }
        var recorder by remember(channel.id) { mutableStateOf<MediaRecorder?>(null) }
        var recordingFile by remember(channel.id) { mutableStateOf<java.io.File?>(null) }
        var liveRoom by remember(channel.id) { mutableStateOf<Room?>(null) }
        var callStarting by remember(channel.id) { mutableStateOf(false) }
        var callVideo by remember(channel.id) { mutableStateOf(false) }
        var requestVideo by remember(channel.id) { mutableStateOf(false) }

        val callPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true
            val cameraGranted = !requestVideo || grants[Manifest.permission.CAMERA] == true
            if (!micGranted || !cameraGranted) {
                error = "Permita microfone${if (requestVideo) " e câmera" else ""} para entrar na chamada."
            } else scope.launch {
                callStarting = true
                runCatching {
                    val meeting = api.createMeeting(token, channel.id) as? JSONObject
                        ?: throw IllegalStateException("A API não retornou os dados temporários da chamada.")
                    val url = meeting.optString("url")
                    val participantToken = meeting.optString("token")
                    require(url.startsWith("wss://") && participantToken.isNotBlank()) { "A API não retornou uma URL segura e um token válido para a chamada." }
                    val room = LiveKit.create(context.applicationContext)
                    room.connect(url, participantToken)
                    room.localParticipant.setMicrophoneEnabled(true)
                    if (requestVideo) room.localParticipant.setCameraEnabled(true)
                    liveRoom = room
                    callVideo = requestVideo
                    error = null
                }.onFailure { error = it.message ?: "Não foi possível conectar à chamada." }
                callStarting = false
            }
        }

        fun startCall(video: Boolean) {
            requestVideo = video
            val permissions = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA) else arrayOf(Manifest.permission.RECORD_AUDIO)
            callPermissionLauncher.launch(permissions)
        }
        fun endCall() {
            val room = liveRoom ?: return
            scope.launch { runCatching { room.disconnect() }; liveRoom = null; callVideo = false }
        }
        DisposableEffect(channel.id, liveRoom) {
            onDispose {
                liveRoom?.let { activeRoom -> scope.launch { runCatching { activeRoom.disconnect() } } }
                recorder?.let { activeRecorder -> runCatching { activeRecorder.stop() }; runCatching { activeRecorder.release() } }
            }
        }

        suspend fun uploadAttachment(bytes: ByteArray) {
            runCatching { api.uploadFile(token, channel.id, bytes) }
                .onSuccess { refreshMessages(channel); error = null }
                .onFailure { error = it.message ?: "Não foi possível enviar este arquivo." }
        }
        fun beginAudioCapture() {
            runCatching {
                val target = java.io.File(context.cacheDir, "tako-audio-${System.currentTimeMillis()}.m4a")
                val activeRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
                activeRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                activeRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                activeRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                activeRecorder.setOutputFile(target.absolutePath)
                activeRecorder.prepare()
                activeRecorder.start()
                recorder = activeRecorder
                recordingFile = target
                recording = true
                error = null
            }.onFailure { error = it.message ?: "Não foi possível iniciar a gravação." }
        }
        fun endAudioCapture() {
            val currentRecorder = recorder ?: return
            val target = recordingFile
            runCatching { currentRecorder.stop() }
                .onFailure { error = "A gravação foi curta demais; tente novamente." }
            runCatching { currentRecorder.reset(); currentRecorder.release() }
            recorder = null
            recording = false
            if (target != null && target.exists() && target.length() > 0L) {
                scope.launch {
                    val bytes = withContext(Dispatchers.IO) { target.readBytes() }
                    uploadAttachment(bytes)
                    target.delete()
                }
            }
        }
        val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) beginAudioCapture() else error = "Permita o acesso ao microfone para gravar áudio."
        }
        val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Não foi possível ler o arquivo escolhido.")
                    }
                    uploadAttachment(bytes)
                }.onFailure { error = it.message ?: "Falha ao ler o arquivo." }
            }
        }
        val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
            if (bitmap != null) scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    java.io.ByteArrayOutputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                        out.toByteArray()
                    }
                }
                uploadAttachment(bytes)
            }
        }
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = null; messages = emptyList() }) { Icon(Icons.Filled.ArrowBack, "Voltar", tint = Color.White) }
                Box(Modifier.size(42.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                    Text(channel.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(channel.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(if (channel.communityId.isNotBlank()) "${channel.mood} · servidor" else "Conversa privada", color = Color(0xFF8E8E99), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { if (liveRoom == null && !callStarting) startCall(false) }) {
                    Icon(Icons.Filled.Call, "Iniciar chamada de voz", tint = Color.White)
                }
                IconButton(onClick = { if (liveRoom == null && !callStarting) startCall(true) }) {
                    Icon(Icons.Filled.Videocam, "Iniciar chamada de vídeo", tint = Color.White)
                }
                IconButton(onClick = { scope.launch { refreshMessages(channel) } }) {
                    Icon(Icons.Filled.MoreVert, "Mais opções", tint = Color.White)
                }
            }
            if (callStarting) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
            liveRoom?.let {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF201D35))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (callVideo) "Chamada de vídeo conectada" else "Chamada de voz conectada", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Áudio e mensagens nesta conversa", color = Color(0xFFB7B2C7), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { endCall() }) { Text("Encerrar", color = Color(0xFFFF9DA7)) }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            if (channel.unreadCount > 0) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text("Mensagem não lida: ${channel.unreadCount}", modifier = Modifier.clip(CircleShape).background(Color(0xFF171B22)).padding(horizontal = 16.dp, vertical = 9.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), reverseLayout = false, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages, key = { it.id }) { message ->
                    val sentByMe = currentUserId.isNotBlank() && message.authorId == currentUserId
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (sentByMe) Arrangement.End else Arrangement.Start) {
                        Column(
                            Modifier.widthIn(max = 320.dp).clip(
                                RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (sentByMe) 18.dp else 5.dp, bottomEnd = if (sentByMe) 5.dp else 18.dp)
                            ).background(if (sentByMe) Color(0xFF302A55) else Color(0xFF1B2027))
                                .clickable { replyTarget = message }.padding(horizontal = 13.dp, vertical = 9.dp)
                        ) {
                            if (!sentByMe) Text(message.author, color = Color(0xFFB8AEFF), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (!message.replyText.isNullOrBlank()) {
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(8.dp)) {
                                    Text(message.replyAuthor ?: "Resposta", color = Color(0xFFCEC8FF), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(message.replyText, color = Color(0xFFC4C2CC), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            Text(message.text.ifBlank { "[conteúdo]" }, color = Color(0xFFF1F0F6), style = MaterialTheme.typography.bodyLarge)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                message.createdAt?.let { timestamp ->
                                    val formatted = timestamp.toChatTime()
                                    if (formatted.isNotBlank()) Text(formatted, color = Color(0xFFB6B2C2), style = MaterialTheme.typography.labelSmall)
                                }
                                if (sentByMe && message.read == true) Text("  ✓✓", color = Color(0xFF9BCBFF), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            replyTarget?.let { quoted ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Raised).padding(10.dp)) {
                        Text("Respondendo a ${quoted.author}", color = Color(0xFFB8AEFF), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text(quoted.text, color = Color(0xFFB8B8C2), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { replyTarget = null }) { Icon(Icons.Filled.Stop, "Cancelar resposta", tint = Color(0xFFB8B8C2)) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(Raised).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { draft = (draft + "🙂").take(4000) }) { Icon(Icons.Filled.SentimentSatisfied, "Emoji", tint = Color(0xFFB3B3BD)) }
                    TextField(
                        value = draft,
                        onValueChange = { draft = it.take(4000) },
                        placeholder = { Text(if (recording) "Gravando áudio…" else "Mensagem") },
                        modifier = Modifier.weight(1f),
                        maxLines = 4,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                    IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }) { Icon(Icons.Filled.AttachFile, "Anexar arquivo", tint = Color(0xFFB3B3BD)) }
                    IconButton(onClick = { cameraPicker.launch(null) }) { Icon(Icons.Filled.CameraAlt, "Tirar foto", tint = Color(0xFFB3B3BD)) }
                }
                if (draft.isBlank()) {
                    IconButton(
                        onClick = {
                            if (recording) endAudioCapture() else audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.size(54.dp).clip(CircleShape).background(if (recording) Color(0xFFB94455) else Color(0xFFB7ADFF))
                    ) {
                        Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, if (recording) "Parar gravação" else "Gravar áudio", tint = Color(0xFF151321))
                    }
                } else IconButton(onClick = {
                    val content = draft.trim()
                    if (content.isNotEmpty()) scope.launch {
                        val quoted = replyTarget?.let { "> ${it.author}: ${it.text}\n\n" }.orEmpty()
                        runCatching { api.sendMessage(token, channel.id, quoted + content) }
                            .onSuccess { draft = ""; replyTarget = null; refreshMessages(channel); error = null }
                            .onFailure { error = it.message ?: "Falha ao enviar mensagem." }
                    }
                }, modifier = Modifier.size(50.dp).clip(CircleShape).background(Accent)) {
                    Icon(Icons.Filled.Send, "Enviar mensagem", tint = Color.White)
                }
            }
        }
    }
}
