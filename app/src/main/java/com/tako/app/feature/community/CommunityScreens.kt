package com.tako.app.feature.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.ChatMessage
import com.tako.app.data.remote.CommunityApi
import com.tako.app.data.remote.CommunityItem
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import org.json.JSONObject

@Composable
fun CommunitiesScreen(api: CommunityApi, token: String) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<CommunityItem>>(emptyList()) }
    var name by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun reload() {
        loading = true
        runCatching { api.communities(token) }.onSuccess { list = it; error = null }
            .onFailure { error = it.message ?: "Não foi possível carregar comunidades." }
        loading = false
    }
    LaunchedEffect(token) { reload() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Suas comunidades", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = name, onValueChange = { name = it.take(48) }, label = { Text("Nome da comunidade") }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = {
                val value = name.trim()
                if (value.isNotEmpty()) scope.launch {
                    runCatching { api.createCommunity(token, value) }
                        .onSuccess { name = ""; reload() }
                        .onFailure { error = it.message ?: "Falha ao criar comunidade." }
                }
            }, enabled = name.isNotBlank()) { Text("Criar") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = invite, onValueChange = { invite = it.take(80) }, label = { Text("Código de convite") }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = {
                val code = invite.trim()
                if (code.isNotEmpty()) scope.launch {
                    runCatching { api.joinCommunity(token, code) }
                        .onSuccess { invite = ""; reload() }
                        .onFailure { error = it.message ?: "Convite inválido." }
                }
            }, enabled = invite.isNotBlank()) { Text("Entrar") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (loading) CircularProgressIndicator()
        else if (list.isEmpty()) Text("Você ainda não participa de comunidades.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { community ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(community.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(community.id, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ConversationsScreen(api: CommunityApi, token: String) {
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf<List<ChannelItem>>(emptyList()) }
    var selected by remember { mutableStateOf<ChannelItem?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var newChannelName by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun refreshChannels() {
        loading = true
        runCatching { api.channels(token) }.onSuccess { channels = it; error = null }
            .onFailure { error = it.message ?: "Não foi possível carregar conversas." }
        loading = false
    }
    suspend fun refreshMessages(channel: ChannelItem) {
        runCatching { api.messages(token, channel.id) }.onSuccess { messages = it }
            .onFailure { error = it.message ?: "Não foi possível carregar mensagens." }
    }
    LaunchedEffect(token) { refreshChannels() }
    LaunchedEffect(token, selected?.id) {
        val activeChannel = selected ?: return@LaunchedEffect
        while (true) {
            runCatching {
                api.liveEvents(token, activeChannel.id).collect { raw ->
                    val type = runCatching { JSONObject(raw).optString("type") }.getOrDefault("")
                    if (type == "message") refreshMessages(activeChannel)
                }
            }
            delay(2_000)
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (selected == null) {
            Text("Conversas e canais", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = newChannelName, onValueChange = { newChannelName = it.take(48) }, label = { Text("Novo canal público") }, modifier = Modifier.weight(1f), singleLine = true)
                Button(onClick = {
                    val channelName = newChannelName.trim()
                    if (channelName.isNotEmpty()) scope.launch {
                        runCatching { api.createChannel(token, channelName, "conversa") }
                            .onSuccess { newChannelName = ""; refreshChannels() }
                            .onFailure { error = it.message ?: "Não foi possível criar canal." }
                    }
                }, enabled = newChannelName.isNotBlank()) { Text("Criar") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (loading) CircularProgressIndicator()
            else if (channels.isEmpty()) Text("Nenhum canal ou conversa disponível na API.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(channels, key = { it.id }) { channel ->
                    Column(Modifier.fillMaxWidth().clickable {
                        selected = channel
                        scope.launch { refreshMessages(channel) }
                    }.padding(vertical = 12.dp)) {
                        Text(channel.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (channel.communityId.isNotEmpty()) "Comunidade · ${channel.mood}" else channel.mood,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            val channel = selected!!
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { selected = null; messages = emptyList(); scope.launch { refreshChannels() } }) { Text("‹ Conversas") }
                Text(channel.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages, key = { it.id }) { message ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(message.author, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(message.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft, onValueChange = { draft = it.take(4000) }, label = { Text("Mensagem") }, modifier = Modifier.weight(1f))
                Button(onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) scope.launch {
                        runCatching { api.sendMessage(token, channel.id, text) }
                            .onSuccess { draft = ""; refreshMessages(channel); error = null }
                            .onFailure { error = it.message ?: "Falha ao enviar mensagem." }
                    }
                }, enabled = draft.isNotBlank()) { Text("Enviar") }
            }
        }
    }
}
