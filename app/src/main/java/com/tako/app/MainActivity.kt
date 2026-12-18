package com.tako.app

import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import android.os.Build
import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModelProvider
import com.tako.app.data.local.SecureSessionStore
import com.tako.app.data.remote.AuthApi
import com.tako.app.data.remote.AuthUser
import com.tako.app.data.remote.CommunityApi
import com.tako.app.feature.community.ConversationsScreen
import com.tako.app.feature.auth.AuthScreen
import com.tako.app.feature.auth.AuthViewModel
import com.tako.app.ui.theme.TakoTheme

class MainActivity : ComponentActivity() {
    private var communityApi: CommunityApi? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authViewModel = ViewModelProvider(
            this,
            AuthViewModel.Factory(AuthApi(BuildConfig.API_BASE_URL), SecureSessionStore(applicationContext), applicationContext)
        )[AuthViewModel::class.java]
        communityApi = CommunityApi(AuthApi(BuildConfig.API_BASE_URL))
        val notificationChannel = intent?.data?.getQueryParameter("channel")
        val openCalls = !intent?.data?.getQueryParameter("call").isNullOrBlank()
        setContent { TakoTheme { TakoApp(authViewModel, communityApi!!, notificationChannel, openCalls) } }
    }

    override fun onDestroy() {
        communityApi?.close()
        super.onDestroy()
    }
}

private data class Destination(val title: String, val icon: ImageVector)

@Composable
private fun TakoApp(authViewModel: AuthViewModel, communityApi: CommunityApi, notificationChannel: String?, openCalls: Boolean) {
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
        else -> SignedInShell(authState.user!!, authState.accessToken!!, communityApi, authViewModel::logout, notificationChannel, openCalls)
    }
}

@Composable
private fun SignedInShell(user: AuthUser, accessToken: String, communityApi: CommunityApi, onLogout: () -> Unit, notificationChannel: String?, openCalls: Boolean) {
    val context = LocalContext.current
    var showNotificationPrompt by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !context.getSharedPreferences("tako_preferences", android.content.Context.MODE_PRIVATE).getBoolean("notification_prompted", false)
        ) showNotificationPrompt = true
    }
    val destinations = listOf(
        Destination("Conversas", Icons.Filled.ChatBubbleOutline),
        Destination("Perfil", Icons.Filled.PersonOutline),
        Destination("Ajustes", Icons.Filled.Settings)
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var conversationOpen by rememberSaveable { mutableStateOf(false) }
    var pendingChannelId by rememberSaveable { mutableStateOf<String?>(notificationChannel) }
    LaunchedEffect(openCalls, notificationChannel) {
        if (openCalls || !notificationChannel.isNullOrBlank()) selected = 0
    }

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
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!(selected == 0 && conversationOpen)) NavigationBar(
                containerColor = Color(0xFF211F2B),
                contentColor = Color(0xFFE9E3FF),
                tonalElevation = 8.dp
            ) {
                destinations.forEachIndexed { index, destination ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index; conversationOpen = false },
                        colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF29243A),
                            selectedTextColor = Color(0xFFD8CEFF),
                            indicatorColor = Color(0xFFB8AEFF),
                            unselectedIconColor = Color(0xFFB8B1C8),
                            unselectedTextColor = Color(0xFFB8B1C8)
                        ),
                        icon = { Icon(destination.icon, contentDescription = destination.title) },
                        label = { Text(destination.title) }
                    )
                }
            }
        }
    ) { insets ->
        if (selected == 0) {
            Box(Modifier.fillMaxSize().padding(insets)) {
                ConversationsScreen(communityApi, accessToken, pendingChannelId, user.id) { opened -> conversationOpen = opened }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(insets).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color(0xFF08080B), RoundedCornerShape(16.dp))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.tako_mascot),
                            contentDescription = "Mascote do TAKO",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("TAKO", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        Text(destinations[selected].title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box(Modifier.weight(1f)) {
                    when (selected) {
                        1 -> ProfileHome(user, onLogout, communityApi, accessToken)
                        else -> EmptyFeature("Ajustes", "Preferências da sua conta.", Icons.Filled.Settings)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunitiesHome() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(bottom = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(76.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            }
            Text("Nenhuma comunidade ainda", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                "Suas comunidades aparecerão aqui.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ProfileHome(user: AuthUser, onLogout: () -> Unit, api: CommunityApi, token: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var displayName by remember(user.name) { mutableStateOf(user.name) }
    var bio by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var avatarImage by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var bannerImage by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var verified by remember { mutableStateOf(false) }
    var founder by remember { mutableStateOf(false) }
    var verifiedBadge by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var founderBadge by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Não foi possível ler a imagem.")
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Formato de imagem não reconhecido.")
                val converted = ByteArrayOutputStream().use { stream ->
                    decoded.compress(Bitmap.CompressFormat.JPEG, 90, stream)
                    stream.toByteArray()
                }
                api.uploadProfileImage(token, "avatar", converted, "image/jpeg")
                decoded.asImageBitmap()
            }.onSuccess { avatarImage = it; notice = "Foto de perfil atualizada." }
                .onFailure { notice = it.message ?: "Falha ao atualizar a foto." }
        }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Não foi possível ler a imagem.")
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Formato de imagem não reconhecido.")
                val converted = ByteArrayOutputStream().use { stream ->
                    decoded.compress(Bitmap.CompressFormat.JPEG, 90, stream)
                    stream.toByteArray()
                }
                api.uploadProfileImage(token, "banner", converted, "image/jpeg")
                decoded.asImageBitmap()
            }.onSuccess { bannerImage = it; notice = "Banner atualizado." }
                .onFailure { notice = it.message ?: "Falha ao atualizar o banner." }
        }
    }
    LaunchedEffect(token, user.id) {
        runCatching { api.userImage(token, user.id, "avatar") }
            .onSuccess { bytes -> avatarImage = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        runCatching { api.userImage(token, user.id, "banner") }
            .onSuccess { bytes -> bannerImage = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }
    LaunchedEffect(token) {
        runCatching { api.getJson("/v1/me", token) as? org.json.JSONObject }
            .onSuccess { profile ->
                profile?.let {
                    displayName = it.optString("name", user.name)
                    bio = it.optString("bio")
                    status = it.optString("status")
                    verified = it.optBoolean("verified", false)
                    founder = it.optBoolean("founder", false)
                }
            }
            .onFailure { notice = it.message }
        verifiedBadge = if (verified) runCatching {
            val bytes = api.badgeImage(token, "verified")
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() else null
        founderBadge = if (founder) runCatching {
            val bytes = api.badgeImage(token, "founder")
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() else null
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(Color.Black)) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.verticalGradient(listOf(Color(0xFF20264C), Color(0xFF101117))))) {
            bannerImage?.let { Image(bitmap = it, contentDescription = "Banner do perfil", modifier = Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Crop) }
            Text("TAKO PROFILE", Modifier.align(Alignment.TopEnd).padding(16.dp), color = Color(0xFFB6B9D7), style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 0.dp)
                    .size(104.dp).border(6.dp, Color.Black, CircleShape).clip(CircleShape).background(Color(0xFF625BEB)),
                contentAlignment = Alignment.Center
            ) {
                if (avatarImage != null) Image(bitmap = avatarImage!!, contentDescription = "Foto de perfil", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                else Text(displayName.firstOrNull()?.uppercase() ?: "T", color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.align(Alignment.BottomStart).padding(start = 98.dp, bottom = 6.dp).size(23.dp).border(4.dp, Color.Black, CircleShape).clip(CircleShape).background(Color(0xFF43B581)))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(displayName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                if (verified) {
                    if (verifiedBadge != null) Image(bitmap = verifiedBadge!!, contentDescription = "Selo verificado", modifier = Modifier.size(22.dp))
                    else Text("✓", color = Color(0xFF61A8FF), fontWeight = FontWeight.ExtraBold)
                }
                if (founder) {
                    if (founderBadge != null) Image(bitmap = founderBadge!!, contentDescription = "Selo fundador", modifier = Modifier.size(22.dp))
                    else Text("✦", color = Color(0xFFFFD36A), fontWeight = FontWeight.ExtraBold)
                }
            }
            Text("${user.username} · TAKO", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB7B7C0))
            if (user.email.isNotBlank()) Text(user.email, style = MaterialTheme.typography.bodySmall, color = Color(0xFF888894))
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("🎮", "🌙", "💬", "🟣").forEach { mark ->
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF17171C)).padding(horizontal = 12.dp, vertical = 7.dp)) { Text(mark) }
                }
            }
            Button(onClick = { showEdit = true }, Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(14.dp)) {
                Text("✎  Editar perfil", fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { avatarPicker.launch("image/*") }, modifier = Modifier.weight(1f)) { Text("Alterar foto") }
                TextButton(onClick = { bannerPicker.launch("image/*") }, modifier = Modifier.weight(1f)) { Text("Alterar banner") }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp).border(width = 0.dp, color = Color.Transparent), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Principal", "Atividade", "Sobre").forEachIndexed { index, title ->
                    Column(Modifier.weight(1f).clickable { tab = index }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(title, color = if (tab == index) Color(0xFF9B94FF) else Color(0xFF94949E), fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(9.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (tab == index) Color(0xFF716BFF) else Color.Transparent))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF111114))) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Groups, null, tint = Color(0xFFB5B2FF), modifier = Modifier.size(26.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(if (tab == 0) "Seu espaço no TAKO" else if (tab == 1) "Atividade recente" else "Sobre mim", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (tab == 0) "Encontre seus servidores e conversas." else if (tab == 1) "Suas conversas aparecem conforme você participa." else "Perfil pessoal e preferências da conta." , color = Color(0xFF9A9AA4), style = MaterialTheme.typography.bodySmall)
                    }
                    Text("›", color = Color(0xFFB0B0BA), style = MaterialTheme.typography.headlineSmall)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Bio", color = Color(0xFFB9B9C2), style = MaterialTheme.typography.labelLarge)
            Text(bio.ifBlank { "Adicione uma bio para contar um pouco sobre você." }, Modifier.padding(top = 6.dp), color = if (bio.isBlank()) Color(0xFF777780) else Color.White)
            if (status.isNotBlank()) {
                Text("Status", Modifier.padding(top = 18.dp), color = Color(0xFFB9B9C2), style = MaterialTheme.typography.labelLarge)
                Text(status, Modifier.padding(top = 5.dp), color = Color.White)
            }
            Card(Modifier.fillMaxWidth().padding(top = 22.dp), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF111114))) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Amigos", Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("TAKO", color = Color(0xFF9C97FF), fontWeight = FontWeight.Bold)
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
