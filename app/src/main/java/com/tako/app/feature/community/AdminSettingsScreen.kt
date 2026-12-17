package com.tako.app.feature.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tako.app.data.remote.CommunityApi
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun AdminSettingsScreen(api: CommunityApi, token: String) {
    val scope = rememberCoroutineScope()
    var isAdmin by remember(token) { mutableStateOf(false) }
    var loading by remember(token) { mutableStateOf(true) }
    var stats by remember(token) { mutableStateOf<JSONObject?>(null) }
    var reports by remember(token) { mutableStateOf<JSONObject?>(null) }
    var error by remember(token) { mutableStateOf<String?>(null) }

    suspend fun refreshAdmin() {
        loading = true
        runCatching { api.security(token) as? JSONObject ?: JSONObject() }
            .onSuccess { security ->
                isAdmin = security.optBoolean("admin", false)
                if (isAdmin) {
                    stats = api.adminStats(token) as? JSONObject
                    reports = api.adminReports(token) as? JSONObject
                } else {
                    stats = null
                    reports = null
                }
                error = null
            }
            .onFailure { error = it.message ?: "Não foi possível consultar as permissões da conta." }
        loading = false
    }
    LaunchedEffect(token) { refreshAdmin() }

    Column(Modifier.fillMaxSize().background(Color.Black).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Configurações", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
        if (loading) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!loading && !isAdmin && error == null) {
            Text("Preferências da conta e do aplicativo.", color = Color(0xFFB8B8C2))
            Text("A seção de Administração do Tako só aparece quando a API confirma a permissão global.", color = Color(0xFF858591))
        }
        if (isAdmin) {
            Text("Administração do Tako", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Permissão global confirmada pelo endpoint /v1/security. Isso não concede acesso a mensagens privadas.", color = Color(0xFF9B9BA5), style = MaterialTheme.typography.bodySmall)
            Button(onClick = { scope.launch { refreshAdmin() } }) { Text("Atualizar painel") }
            stats?.let { values ->
                Text("Estatísticas da plataforma", style = MaterialTheme.typography.titleMedium, color = Color.White)
                values.keys().asSequence().toList().sorted().forEach { key ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF15151A))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(key.replace('_', ' '), color = Color(0xFFD8D8E0))
                            Text(values.opt(key).toString(), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text("Central de denúncias", style = MaterialTheme.typography.titleMedium, color = Color.White)
            val items = reports?.keys()?.asSequence()?.toList()?.sorted().orEmpty()
            if (items.isEmpty() && !loading) Text("Nenhuma denúncia pendente.", color = Color(0xFF92929D))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it }) { id ->
                    val record = reports?.optJSONObject(id) ?: JSONObject()
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF15151A))) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Denúncia · $id", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Autor: ${record.optString("actor", "—")} · Alvo: ${record.optString("target", "—")}", color = Color(0xFFD0D0D8))
                            Text("Ação: ${record.optString("action", "—")} · ${record.optString("at", "")}", color = Color(0xFF9696A0), style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { scope.launch {
                                runCatching { api.resolveAdminReport(token, id) }
                                    .onSuccess { refreshAdmin() }
                                    .onFailure { error = it.message ?: "Não foi possível resolver a denúncia." }
                            } }) { Text("Resolver denúncia") }
                        }
                    }
                }
            }
        }
    }
}
