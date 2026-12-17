package com.tako.app.feature.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tako.app.data.remote.ChannelItem
import com.tako.app.data.remote.CommunityApi
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun ChannelAccessEditDialog(api: CommunityApi, token: String, communityId: String, channel: ChannelItem, roleNames: List<String>, onClose: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember(channel.id) { mutableStateOf(channel.name) }
    var mood by remember(channel.id) { mutableStateOf(channel.mood) }
    var category by remember(channel.id) { mutableStateOf(channel.category) }
    var privateAccess by remember(channel.id) { mutableStateOf(channel.isPrivate) }
    var allowedUsers by remember(channel.id) { mutableStateOf(channel.allowedUsers.toSet()) }
    var allowedRoles by remember(channel.id) { mutableStateOf(channel.allowedRoles.toSet()) }
    var members by remember(channel.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmPublic by remember { mutableStateOf(false) }
    LaunchedEffect(token, communityId) { members = runCatching { api.communityMembers(token, communityId) }.getOrDefault(emptyList()) }

    fun save(makePublic: Boolean = false) {
        scope.launch {
            busy = true
            val payload = JSONObject().put("name", name.trim()).put("mood", mood.trim()).put("category", category.trim())
            if (makePublic || !privateAccess) payload.put("private", false)
            else payload.put("private", true).put("allowed_users", JSONArray(allowedUsers.toList())).put("allowed_roles", JSONArray(allowedRoles.toList()))
            runCatching { api.patchChannel(token, channel.id, payload) }
                .onSuccess { error = null; onSaved(); onClose() }
                .onFailure { error = it.message ?: "Não foi possível salvar o canal." }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Editar canal e acesso") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(48) }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mood, { mood = it.take(20) }, label = { Text("Mood") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(category, { category = it.take(64) }, label = { Text("Categoria") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Privado", modifier = Modifier.weight(1f))
                    Switch(checked = privateAccess, onCheckedChange = { next -> if (!next && privateAccess) confirmPublic = true else privateAccess = next })
                }
                if (privateAccess) {
                    Text("Acesso por cargo")
                    roleNames.forEach { role -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(allowedRoles.contains(role), { checked -> allowedRoles = if (checked) allowedRoles + role else allowedRoles - role })
                        Text(role)
                    } }
                    Text("Acesso por membro")
                    OutlinedTextField(query, { query = it }, label = { Text("Buscar membro") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Column(Modifier.height(140.dp)) {
                        members.filter { query.isBlank() || it.optString("name").contains(query, true) || it.optString("handle").contains(query, true) }.forEach { member ->
                            val id = member.optString("id")
                            if (id.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(allowedUsers.contains(id), { checked -> allowedUsers = if (checked) allowedUsers + id else allowedUsers - id })
                                Text(member.optString("name", member.optString("handle", id)), modifier = Modifier.weight(1f))
                                TextButton(onClick = { allowedUsers = if (id in allowedUsers) allowedUsers - id else allowedUsers + id }) { Text(if (id in allowedUsers) "Remover" else "Adicionar") }
                            }
                        }
                    }
                }
                error?.let { Text(it) }
            }
        },
        confirmButton = { Button(onClick = { save() }, enabled = !busy && name.isNotBlank() && mood.isNotBlank()) { Text(if (busy) "Salvando…" else "Salvar") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } }
    )
    if (confirmPublic) AlertDialog(
        onDismissRequest = { confirmPublic = false },
        title = { Text("Tornar canal público?") },
        text = { Text("Todos os membros do servidor passarão a ter acesso. As listas de pessoas e cargos autorizados serão removidas.") },
        confirmButton = { Button(onClick = { confirmPublic = false; privateAccess = false; allowedUsers = emptySet(); allowedRoles = emptySet(); save(makePublic = true) }) { Text("Tornar público") } },
        dismissButton = { TextButton(onClick = { confirmPublic = false }) { Text("Manter privado") } }
    )
}
