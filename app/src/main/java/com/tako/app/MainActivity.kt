package com.tako.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.tako.app.data.local.SecureSessionStore
import com.tako.app.data.remote.AuthApi
import com.tako.app.data.remote.AuthUser
import com.tako.app.data.remote.CommunityApi
import com.tako.app.feature.auth.AuthScreen
import com.tako.app.feature.auth.AuthViewModel
import com.tako.app.feature.community.CommunitiesScreen
import com.tako.app.feature.community.ConversationsScreen
import com.tako.app.ui.theme.TakoTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var communityApi: CommunityApi? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authViewModel = ViewModelProvider(
            this,
            AuthViewModel.Factory(AuthApi(BuildConfig.API_BASE_URL), SecureSessionStore(applicationContext), applicationContext)
        )[AuthViewModel::class.java]
        communityApi = CommunityApi(AuthApi(BuildConfig.API_BASE_URL))
        setContent { TakoTheme { TakoApp(authViewModel, communityApi!!) } }
    }

    override fun onDestroy() {
        communityApi?.close()
        super.onDestroy()
    }
}

private data class Destination(val title: String, val icon: ImageVector)

@Composable
private fun TakoApp(authViewModel: AuthViewModel, communityApi: CommunityApi) {
    val authState by authViewModel.state.collectAsState()
    when {
        authState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        authState.user == null -> AuthScreen(
            state = authState,
            onSignIn = authViewModel::signIn,
            onRegister = authViewModel::register,
            onVerify = authViewModel::verifyEmail,
            onResendCode = authViewModel::resendVerification
        )
        else -> SignedInShell(authState.user!!, authState.accessToken!!, communityApi, authViewModel::logout)
    }
}

@Composable
private fun SignedInShell(user: AuthUser, accessToken: String, communityApi: CommunityApi, onLogout: () -> Unit) {
    val context = LocalContext.current
    var showNotificationPrompt by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showNewChat by remember { mutableStateOf(false) }
    var startNewGroup by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !context.getSharedPreferences("tako_preferences", android.content.Context.MODE_PRIVATE).getBoolean("notification_prompted", false)
        ) showNotificationPrompt = true
    }

    val destinations = listOf(
        Destination("Conversas", Icons.Filled.ChatBubbleOutline),
        Destination("Novidades", Icons.Filled.Update),
        Destination("Comunidades", Icons.Filled.Groups),
        Destination("Chamadas", Icons.Filled.Call)
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var pendingChannelId by rememberSaveable { mutableStateOf<String?>(null) }

    if (showNotificationPrompt) {
        AlertDialog(
            onDismissRequest = {
                context.getSharedPreferences("tako_preferences", android.content.Context.MODE_PRIVATE).edit().putBoolean("notification_prompted", true).apply()
                showNotificationPrompt = false
            },
            title = { Text("Ativar notificações?") },
            text = { Text("O TAKO pode avisar sobre mensagens e chamadas. O conteúdo permanece protegido e é sincronizado pela API TAKO.") },
            confirmButton = {
                TextButton(onClick = {
                    context.getSharedPreferences("tako_preferences", android.content.Context.MODE_PRIVATE).edit().putBoolean("notification_prompted", true).apply()
                    showNotificationPrompt = false
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Continuar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    context.getSharedPreferences("tako_preferences", android.content.Context.MODE_PRIVATE).edit().putBoolean("notification_prompted", true).apply()
                    showNotificationPrompt = false
                }) { Text("Agora não") }
            }
        )
    }

    Scaffold(
        containerColor = Color(0xFF080D0B),
        topBar = {
            Column(Modifier.background(Color(0xFF101815))) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("TAKO", color = Color(0xFFE7F1EA), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        if (selected == 4) Text("Perfil", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { selected = if (selected == 4) 0 else 4 }) {
                        if (selected == 4) Icon(Icons.Filled.ArrowBack, contentDescription = "Voltar às conversas", tint = Color(0xFFE5EEE8))
                        else Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF1B3025)), contentAlignment = Alignment.Center) {
                            Text(user.name.firstOrNull()?.uppercase() ?: "T", color = Color(0xFFB9E5C8), fontWeight = FontWeight.Bold)
                        }
                    }
                    Box {
                        androidx.compose.material3.IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Mais opções", tint = Color(0xFFE5EEE8))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(text = { Text("Perfil") }, leadingIcon = { Icon(Icons.Filled.PersonOutline, null) }, onClick = { showMenu = false; selected = 4 })
                            DropdownMenuItem(text = { Text("Novo grupo") }, leadingIcon = { Icon(Icons.Filled.Groups, null) }, onClick = { showMenu = false; startNewGroup = true; showNewChat = true })
                            DropdownMenuItem(text = { Text("Sair da conta") }, onClick = { showMenu = false; onLogout() })
                        }
                    }
                }
                if (selected in 0..3) {
                    TabRow(
                        selectedTabIndex = selected,
                        containerColor = Color(0xFF101815),
                        contentColor = Color(0xFF63D999)
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            Tab(
                                selected = selected == index,
                                onClick = { selected = index },
                                text = { Text(destination.title, maxLines = 1, fontWeight = if (selected == index) FontWeight.SemiBold else FontWeight.Normal) },
                                icon = { Icon(destination.icon, contentDescription = destination.title) }
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (selected == 0) {
                FloatingActionButton(
                    onClick = { startNewGroup = false; showNewChat = true },
                    containerColor = Color(0xFF35C779),
                    contentColor = Color(0xFF082013)
                ) { Icon(Icons.Filled.Add, contentDescription = "Nova conversa") }
            }
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).background(Color(0xFF080D0B))) {
            when (selected) {
                0 -> ConversationsScreen(communityApi, accessToken, pendingChannelId)
                1 -> UpdatesScreen(communityApi, accessToken)
                2 -> CommunitiesScreen(communityApi, accessToken) { channelId ->
                    pendingChannelId = channelId
                    selected = 0
                }
                3 -> CallsScreen(communityApi, accessToken)
                else -> ProfileHome(user, onLogout, communityApi, accessToken)
            }
        }
    }
    if (showNewChat) NewChatDialog(
        api = communityApi,
        token = accessToken,
        startInGroup = startNewGroup,
        onDismiss = { showNewChat = false },
        onOpenConversation = { channelId ->
            pendingChannelId = channelId
            showNewChat = false
            selected = 0
        }
    )
}

private data class ContactItem(val id: String, val name: String, val username: String)

@Composable
private fun NewChatDialog(
    api: CommunityApi,
    token: String,
    startInGroup: Boolean,
    onDismiss: () -> Unit,
    onOpenConversation: (String) -> Unit
) {
    var contacts by remember { mutableStateOf<List<ContactItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var groupMode by remember(startInGroup) { mutableStateOf(startInGroup) }
    var groupName by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(token) {
        runCatching { parseContacts(api.friends(token)) }
            .onSuccess { contacts = it }
            .onFailure { error = it.message ?: "Não foi possível carregar seus contatos." }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (groupMode) "Novo grupo" else "Nova conversa") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (groupMode) OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(48) },
                    label = { Text("Nome do grupo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Buscar contato") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                when {
                    loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                    contacts.isEmpty() -> Text(error ?: "Nenhum contato encontrado. Adicione amigos para iniciar uma conversa.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                        contacts.filter { it.name.contains(query, true) || it.username.contains(query, true) }.forEach { contact ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                    if (groupMode) selectedIds = if (contact.id in selectedIds) selectedIds - contact.id else selectedIds + contact.id
                                    else {
                                        working = true
                                        scope.launch {
                                            runCatching { api.openDm(token, contact.id) }
                                                .onSuccess { result -> channelIdFrom(result)?.let(onOpenConversation) ?: run { error = "A API não retornou o identificador da conversa." } }
                                                .onFailure { error = it.message ?: "Não foi possível abrir a conversa." }
                                            working = false
                                        }
                                    }
                                }.padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF245A3A)), contentAlignment = Alignment.Center) {
                                    Text(contact.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(contact.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                    Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                }
                                if (groupMode) Checkbox(checked = contact.id in selectedIds, onCheckedChange = { checked ->
                                    selectedIds = if (checked) selectedIds + contact.id else selectedIds - contact.id
                                })
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                TextButton(onClick = { groupMode = !groupMode; selectedIds = emptySet(); error = null }) {
                    Text(if (groupMode) "Iniciar conversa individual" else "Criar grupo")
                }
            }
        },
        confirmButton = {
            if (groupMode) TextButton(
                enabled = !working && groupName.isNotBlank() && selectedIds.size >= 2,
                onClick = {
                    working = true
                    scope.launch {
                        runCatching { api.createGroup(token, groupName.trim(), JSONArray(selectedIds.toList())) }
                            .onSuccess { result -> channelIdFrom(result)?.let(onOpenConversation) ?: run { error = "A API não retornou o identificador do grupo." } }
                            .onFailure { error = it.message ?: "Não foi possível criar o grupo." }
                        working = false
                    }
                }
            ) { Text(if (working) "Criando…" else "Criar grupo") }
            else TextButton(onClick = onDismiss) { Text("Fechar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private fun parseContacts(raw: Any): List<ContactItem> {
    val array = when (raw) {
        is JSONArray -> raw
        is JSONObject -> raw.optJSONArray("friends") ?: raw.optJSONArray("items") ?: raw.optJSONArray("results") ?: JSONArray()
        else -> JSONArray()
    }
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val user = item.optJSONObject("user") ?: item
        val id = user.optString("id").ifBlank { user.optString("user_id") }.ifBlank { user.optString("userId") }
        val username = user.optString("username").ifBlank { user.optString("handle") }
        val name = user.optString("name").ifBlank { user.optString("display_name") }.ifBlank { user.optString("displayName") }.ifBlank { username }
        if (id.isBlank()) null else ContactItem(id, name.ifBlank { "Contato" }, username.ifBlank { name })
    }
}

private fun channelIdFrom(raw: Any): String? {
    val obj = when (raw) {
        is JSONObject -> raw
        is JSONArray -> raw.optJSONObject(0)
        else -> null
    } ?: return null
    val nested = obj.optJSONObject("channel") ?: obj.optJSONObject("conversation")
    return sequenceOf(
        obj.optString("channel_id"), obj.optString("channelId"), obj.optString("conversation_id"),
        obj.optString("id"), nested?.optString("id").orEmpty()
    ).firstOrNull { it.isNotBlank() }
}

@Composable
private fun UpdatesScreen(api: CommunityApi, token: String) {
    var notifications by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(token) {
        runCatching {
            val raw = api.notifications(token)
            val array = when (raw) {
                is JSONArray -> raw
                is JSONObject -> raw.optJSONArray("notifications") ?: raw.optJSONArray("items") ?: JSONArray()
                else -> JSONArray()
            }
            notifications = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }.onFailure { error = it.message ?: "Não foi possível carregar as novidades." }
        loading = false
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text("Status", color = Color(0xFFE7F1EA), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Atualizações e notificações da sua conta", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp, bottom = 16.dp))
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
        else if (notifications.isEmpty()) EmptyFeature("Sem novidades", error ?: "Quando houver atualizações, elas aparecerão aqui.", Icons.Filled.Update)
        else Column(Modifier.verticalScroll(rememberScrollState())) {
            notifications.forEach { item ->
                val title = item.optString("title").ifBlank { item.optString("kind").ifBlank { "Notificação" } }
                val body = item.optString("body").ifBlank { item.optString("message") }.ifBlank { item.optString("text") }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF17231C)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Update, null, tint = Color(0xFF63D999))
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(title, color = Color(0xFFE7F1EA), fontWeight = FontWeight.SemiBold)
                        if (body.isNotBlank()) Text(body, color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CallsScreen(api: CommunityApi, token: String) {
    // Exibe os canais disponíveis; as chamadas só são criadas dentro de uma conversa via endpoint de meeting.
    var channels by remember { mutableStateOf<List<com.tako.app.data.remote.ChannelItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var meeting by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(token) {
        runCatching { channels = api.channels(token) }.onFailure { error = it.message ?: "Não foi possível carregar as conversas." }
        loading = false
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text("Chamadas", color = Color(0xFFE7F1EA), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Inicie uma reunião em um canal", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
        else Column(Modifier.verticalScroll(rememberScrollState())) {
            channels.forEach { channel ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(channel.name, color = Color(0xFFE7F1EA), fontWeight = FontWeight.SemiBold)
                        Text(channel.mood, color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            runCatching { api.createMeeting(token, channel.id) }
                                .onSuccess { meeting = it.toString() }
                                .onFailure { error = it.message ?: "Não foi possível iniciar a chamada." }
                        }
                    }) { Icon(Icons.Filled.Call, null); Text(" Iniciar") }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            meeting?.let { Text("Reunião criada: $it", color = Color(0xFF75D79A), modifier = Modifier.padding(top = 12.dp)) }
        }
    }
}

@Composable
private fun ProfileHome(user: AuthUser, onLogout: () -> Unit, api: CommunityApi, token: String) {
    val scope = rememberCoroutineScope()
    var displayName by remember(user.name) { mutableStateOf(user.name) }
    var bio by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var showEdit by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var friends by remember { mutableStateOf<List<ContactItem>>(emptyList()) }
    var devices by remember { mutableStateOf<List<AccountEntry>>(emptyList()) }
    var blockedUsers by remember { mutableStateOf<List<AccountEntry>>(emptyList()) }
    var security by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(token) {
        runCatching { api.friends(token) }.onSuccess { friends = parseContacts(it) }
        runCatching { api.devices(token) }.onSuccess { devices = parseAccountEntries(it, listOf("devices", "sessions", "items")) }
        runCatching { api.blocks(token) }.onSuccess { blockedUsers = parseAccountEntries(it, listOf("blocks", "users", "items")) }
        runCatching { api.security(token) }.onSuccess { security = it as? JSONObject }
        runCatching { api.getJson("/v1/me", token) as? org.json.JSONObject }
            .onSuccess { profile ->
                profile?.let {
                    displayName = it.optString("name", user.name)
                    bio = it.optString("bio")
                    status = it.optString("status")
                }
            }
            .onFailure { notice = it.message }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(Color.Black)) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.verticalGradient(listOf(Color(0xFF193A28), Color(0xFF101815))))) {
            Text("TAKO PROFILE", Modifier.align(Alignment.TopEnd).padding(16.dp), color = Color(0xFFB6B9D7), style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 0.dp)
                    .size(104.dp).border(6.dp, Color.Black, CircleShape).clip(CircleShape).background(Color(0xFF287A4C)),
                contentAlignment = Alignment.Center
            ) {
                Text(displayName.firstOrNull()?.uppercase() ?: "T", color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.align(Alignment.BottomStart).padding(start = 98.dp, bottom = 6.dp).size(23.dp).border(4.dp, Color.Black, CircleShape).clip(CircleShape).background(Color(0xFF43B581)))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Text(displayName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Text("${user.username} · TAKO", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB7B7C0))
            if (user.email.isNotBlank()) Text(user.email, style = MaterialTheme.typography.bodySmall, color = Color(0xFF888894))
            Button(onClick = { showEdit = true }, Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Editar perfil", fontWeight = FontWeight.Bold)
            }
            Card(Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101815))) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PersonOutline, null, tint = Color(0xFF75D79A), modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Sobre", color = Color(0xFFE7F1EA), fontWeight = FontWeight.SemiBold)
                        Text(bio.ifBlank { "Conte um pouco sobre você." }, color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Filled.ArrowForward, contentDescription = null, tint = Color(0xFF9BB3A4), modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Bio", color = Color(0xFFB9B9C2), style = MaterialTheme.typography.labelLarge)
            Text(bio.ifBlank { "Adicione uma bio para contar um pouco sobre você." }, Modifier.padding(top = 6.dp), color = if (bio.isBlank()) Color(0xFF777780) else Color.White)
            if (status.isNotBlank()) {
                Text("Status", Modifier.padding(top = 18.dp), color = Color(0xFFB9B9C2), style = MaterialTheme.typography.labelLarge)
                Text(status, Modifier.padding(top = 5.dp), color = Color.White)
            }
            Text("Amigos · ${friends.size}", Modifier.padding(top = 22.dp, bottom = 8.dp), color = Color(0xFFE7F1EA), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101815))) {
                Column(Modifier.padding(14.dp)) {
                    if (friends.isEmpty()) Text("Sua lista de amigos aparecerá aqui.", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                    else friends.take(8).forEach { friend ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF245A3A)), contentAlignment = Alignment.Center) {
                                Text(friend.name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(friend.name, color = Color(0xFFE7F1EA), fontWeight = FontWeight.SemiBold)
                                Text("@${friend.username}", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Text("Segurança e dispositivos", Modifier.padding(top = 18.dp, bottom = 8.dp), color = Color(0xFFE7F1EA), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101815))) {
                Column(Modifier.padding(14.dp)) {
                    val verified = security?.optBoolean("email_verified")
                    Text("E-mail: ${if (verified == true) "verificado" else "pendente ou não informado pela API"}", color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                    if (devices.isEmpty()) Text("Nenhum dispositivo adicional listado.", Modifier.padding(top = 8.dp), color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                    devices.forEach { device ->
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.title, color = Color(0xFFE7F1EA), fontWeight = FontWeight.SemiBold)
                                if (device.detail.isNotBlank()) Text(device.detail, color = Color(0xFF9BB3A4), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching { api.revokeDevice(token, device.id) }
                                        .onSuccess { devices = devices.filterNot { it.id == device.id }; notice = "Dispositivo revogado." }
                                        .onFailure { notice = it.message ?: "Não foi possível revogar o dispositivo." }
                                }
                            }) { Text("Revogar") }
                        }
                    }
                }
            }
            if (blockedUsers.isNotEmpty()) {
                Text("Contas bloqueadas", Modifier.padding(top = 18.dp, bottom = 8.dp), color = Color(0xFFE7F1EA), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101815))) {
                    Column(Modifier.padding(14.dp)) {
                        blockedUsers.forEach { blocked ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(blocked.title, Modifier.weight(1f), color = Color(0xFFE7F1EA))
                                TextButton(onClick = {
                                    scope.launch {
                                        runCatching { api.unblock(token, blocked.id) }
                                            .onSuccess { blockedUsers = blockedUsers.filterNot { it.id == blocked.id } }
                                            .onFailure { notice = it.message ?: "Não foi possível desbloquear a conta." }
                                    }
                                }) { Text("Desbloquear") }
                            }
                        }
                    }
                }
            }
            notice?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
            TextButton(onClick = onLogout, Modifier.padding(top = 10.dp, bottom = 18.dp)) { Text("Sair da conta", color = Color(0xFFFF8D9B)) }
        }
    }
    if (showEdit) {
        AlertDialog(
            onDismissRequest = { showEdit = false },
            title = { Text("Editar perfil") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(displayName, { displayName = it.take(32) }, label = { Text("Nome") }, singleLine = true)
                    OutlinedTextField(bio, { bio = it.take(500) }, label = { Text("Bio") })
                    OutlinedTextField(status, { status = it.take(120) }, label = { Text("Status") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showEdit = false
                    scope.launch {
                        runCatching { api.updateProfile(token, displayName, bio, status) }
                            .onSuccess { notice = "Perfil atualizado." }
                            .onFailure { notice = it.message ?: "Não foi possível atualizar o perfil." }
                    }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { showEdit = false }) { Text("Cancelar") } }
        )
    }
}

private data class AccountEntry(val id: String, val title: String, val detail: String)

private fun parseAccountEntries(raw: Any, keys: List<String>): List<AccountEntry> {
    val array = when (raw) {
        is JSONArray -> raw
        is JSONObject -> keys.firstNotNullOfOrNull { raw.optJSONArray(it) } ?: JSONArray()
        else -> JSONArray()
    }
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optString("id").ifBlank { item.optString("device_id") }.ifBlank { item.optString("user_id") }
        if (id.isBlank()) null else {
            val title = item.optString("name").ifBlank { item.optString("device_name") }
                .ifBlank { item.optString("username") }.ifBlank { item.optString("platform") }.ifBlank { "Dispositivo" }
            val detail = item.optString("last_active").ifBlank { item.optString("created_at") }.ifBlank { item.optString("detail") }
            AccountEntry(id, title, detail)
        }
    }
}

@Composable
private fun EmptyFeature(title: String, detail: String, icon: ImageVector) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
