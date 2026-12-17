package com.tako.app

import android.os.Bundle
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import com.tako.app.feature.community.CommunitiesScreen
import com.tako.app.feature.community.ConversationsScreen
import com.tako.app.feature.community.AdminSettingsScreen
import com.tako.app.feature.auth.AuthScreen
import com.tako.app.feature.auth.AuthViewModel
import com.tako.app.ui.theme.TakoTheme
import org.json.JSONObject
import com.tako.app.ui.components.TakoUserIdentity
import com.tako.app.ui.components.TakoUserProfile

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
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !context.getSharedPreferences("tako_preferences", android.content.Context.MODE_PRIVATE).getBoolean("notification_prompted", false)
        ) showNotificationPrompt = true
    }
    val destinations = listOf(
        Destination("Contatos", Icons.Filled.Groups),
        Destination("Conversas", Icons.Filled.ChatBubbleOutline),
        Destination("Perfil", Icons.Filled.PersonOutline),
        Destination("Mais", Icons.Filled.Settings)
    )
    // Open directly to the inbox; contacts and communities remain one tap away.
    var selected by rememberSaveable { mutableIntStateOf(1) }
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
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                destinations.forEachIndexed { index, destination ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(destination.icon, contentDescription = destination.title) },
                        label = { Text(destination.title) }
                    )
                }
            }
        }
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color(0xFF08080B), RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.tako_mascot),
                        contentDescription = "Mascote do TAKO",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(42.dp)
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
                    0 -> CommunitiesScreen(communityApi, accessToken) { channelId ->
                        pendingChannelId = channelId
                        selected = 1
                    }
                    1 -> ConversationsScreen(communityApi, accessToken, pendingChannelId, user.id) { selected = 0 }
                    2 -> ProfileHome(user, onLogout, communityApi, accessToken)
                    else -> AdminSettingsScreen(communityApi, accessToken)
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
    var displayName by remember(user.name) { mutableStateOf(user.name) }
    var bio by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var pronouns by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var avatarPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var bannerPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var publicProfile by remember(user.id) { mutableStateOf(org.json.JSONObject()) }
    LaunchedEffect(token, user.id) {
        runCatching { api.getJson("/v1/me", token) as? org.json.JSONObject }
            .onSuccess { profile ->
                profile?.let {
                    publicProfile = JSONObject(it.toString())
                    displayName = it.optString("name", user.name)
                    bio = it.optString("bio")
                    status = it.optString("status")
                    pronouns = it.optString("pronouns")
                    website = it.optString("website")
                    val avatarRef = it.optString("avatar")
                    if (avatarRef.isNotBlank()) {
                        runCatching {
                            val bytes = api.downloadProfileImage(token, avatarRef)
                            withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                        }.onSuccess { avatarPreview = it }
                    }
                    val bannerRef = it.optString("banner")
                    if (bannerRef.isNotBlank()) {
                        runCatching {
                            val bytes = api.downloadProfileImage(token, bannerRef)
                            withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                        }.onSuccess { bannerPreview = it }
                    }
                }
            }
            .onFailure { notice = it.message }
    }
    if (showEdit) {
        ProfileEditPage(
            api = api,
            token = token,
            displayName = displayName,
            bio = bio,
            status = status,
            pronouns = pronouns,
            website = website,
            avatarPreview = avatarPreview,
            bannerPreview = bannerPreview,
            onDisplayNameChange = { displayName = it },
            onBioChange = { bio = it },
            onStatusChange = { status = it },
            onPronounsChange = { pronouns = it },
            onWebsiteChange = { website = it },
            onAvatarChange = { avatarPreview = it },
            onBannerChange = { bannerPreview = it },
            onClose = { showEdit = false },
            onSaved = { notice = it; showEdit = false }
        )
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(Color.Black)) {
        Box(Modifier.fillMaxWidth().height(126.dp).background(Brush.verticalGradient(listOf(Color(0xFF262247), Color(0xFF101117))))) {
            bannerPreview?.let { Image(it, contentDescription = "Banner do perfil", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Text("TAKO PROFILE", Modifier.align(Alignment.TopEnd).padding(16.dp), color = Color(0xFFB6B9D7), style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 0.dp)
                    .size(92.dp).border(6.dp, Color.Black, CircleShape).clip(CircleShape).background(Color(0xFF625BEB)),
                contentAlignment = Alignment.Center
            ) {
                if (avatarPreview != null) Image(avatarPreview!!, contentDescription = "Foto do perfil", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                else Text(displayName.firstOrNull()?.uppercase() ?: "T", color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.align(Alignment.BottomStart).padding(start = 98.dp, bottom = 6.dp).size(23.dp).border(4.dp, Color.Black, CircleShape).clip(CircleShape).background(Color(0xFF43B581)))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            val profileIdentity = remember(publicProfile.toString(), user, displayName) {
                TakoUserProfile(
                    id = user.id, name = displayName, username = user.username,
                    founder = user.founder == true, verified = user.verified == true,
                    founderIcon = user.founderIcon, verifiedIcon = user.verifiedIcon,
                    followersCount = user.followersCount, followingCount = user.followingCount,
                    avatar = user.avatar, banner = user.banner, accent = user.accent,
                    status = user.status, pronouns = user.pronouns, website = user.website
                ).mergePartial(publicProfile)
            }
            TakoUserIdentity(profileIdentity, fontSize = 26.sp, badgeSize = 26.dp, color = Color.White, showUsername = true)
            Text(publicProfile.optString("status").ifBlank { "TAKO" }, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB7B7C0))
            if (user.email.isNotBlank()) Text(user.email, style = MaterialTheme.typography.bodySmall, color = Color(0xFF888894))
            Card(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF111114))
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ProfileMetric("Seguidores", user.followersCount?.toString() ?: "—")
                    ProfileMetric("Seguindo", user.followingCount?.toString() ?: "—")
                }
            }
            Button(onClick = { showEdit = true }, Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(14.dp)) {
                Text("✎  Editar perfil", fontWeight = FontWeight.Bold)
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
}

@Composable
private fun ProfileMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, color = Color(0xFF9A9AA4), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ProfileEditPage(
    api: CommunityApi,
    token: String,
    displayName: String,
    bio: String,
    status: String,
    pronouns: String,
    website: String,
    avatarPreview: ImageBitmap?,
    bannerPreview: ImageBitmap?,
    onDisplayNameChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onStatusChange: (String) -> Unit,
    onPronounsChange: (String) -> Unit,
    onWebsiteChange: (String) -> Unit,
    onAvatarChange: (ImageBitmap) -> Unit,
    onBannerChange: (ImageBitmap) -> Unit,
    onClose: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }

    suspend fun uploadImage(kind: String, uri: android.net.Uri) {
        val limit = if (kind == "avatar") 4 * 1024 * 1024 else 8 * 1024 * 1024
        runCatching {
            val (bitmap, bytes) = withContext(Dispatchers.IO) {
                val source = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: error("O arquivo selecionado não é uma imagem válida.")
                val maxPixels = 8_000_000.0
                val scale = minOf(1.0, 4096.0 / maxOf(source.width, source.height), kotlin.math.sqrt(maxPixels / (source.width.toDouble() * source.height)))
                val resized = if (scale < 1.0) Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true) else source
                val output = ByteArrayOutputStream()
                var quality = 90
                do {
                    output.reset()
                    resized.compress(Bitmap.CompressFormat.JPEG, quality, output)
                    quality -= 8
                } while (output.size() > limit && quality >= 50)
                require(output.size() <= limit) { "A imagem ainda excede o limite permitido." }
                resized to output.toByteArray()
            }
            api.uploadProfileImage(token, kind, "image/jpeg", bytes)
            bitmap.asImageBitmap()
        }.onSuccess { preview ->
            if (kind == "avatar") onAvatarChange(preview) else onBannerChange(preview)
            issue = if (kind == "avatar") "Foto de perfil atualizada." else "Banner atualizado."
        }.onFailure { issue = it.message ?: "Não foi possível enviar a imagem. Limite: ${limit / (1024 * 1024)} MiB." }
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { uploadImage("avatar", uri) }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { uploadImage("banner", uri) }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onClose) { Text("‹  Voltar", color = Color.White) }
            Text("Editar perfil", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(enabled = !saving, onClick = {
                scope.launch {
                    saving = true
                    runCatching { api.updateProfile(token, displayName, bio, status, pronouns, website) }
                        .onSuccess { onSaved("Perfil salvo.") }
                        .onFailure { issue = it.message ?: "Não foi possível salvar o perfil." }
                    saving = false
                }
            }) { Text(if (saving) "Salvando…" else "Salvar", color = Color(0xFF716BFF)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Banner", color = Color(0xFFB9B9C2), style = MaterialTheme.typography.labelLarge)
            Box(
                Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF343B77), Color(0xFF111117))))
                    .clickable { bannerPicker.launch("image/*") },
                contentAlignment = Alignment.Center
            ) {
                bannerPreview?.let { Image(it, "Banner do perfil", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Text("＋  Alterar banner", color = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 9.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(82.dp).clip(CircleShape).background(Color(0xFF625BEB)).clickable { avatarPicker.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    if (avatarPreview != null) Image(avatarPreview, "Foto do perfil", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Text(displayName.firstOrNull()?.uppercase() ?: "T", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                }
                Column {
                    Text("Foto de perfil", color = Color.White, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { avatarPicker.launch("image/*") }) { Text("Escolher foto") }
                    Text("PNG/JPEG · até 4 MiB", color = Color(0xFF888894), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedTextField(displayName, onDisplayNameChange, label = { Text("Nome exibido") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(bio, onBioChange, label = { Text("Sobre mim") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(status, onStatusChange, label = { Text("Status") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pronouns, onPronounsChange, label = { Text("Pronomes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(website, onWebsiteChange, label = { Text("Site") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Banner PNG/JPEG · até 8 MiB", color = Color(0xFF888894), style = MaterialTheme.typography.bodySmall)
            issue?.let { Text(it, color = if (it.contains("atualizada") || it.contains("atualizado")) Color(0xFF73D99B) else MaterialTheme.colorScheme.error) }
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
