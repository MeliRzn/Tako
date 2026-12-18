package com.tako.app.feature.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tako.app.R
import com.tako.app.data.remote.AuthUser
import com.tako.app.data.remote.CommunityApi
import com.tako.app.ui.theme.TakoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

@Composable
fun ProfileScreen(
    user: AuthUser,
    api: CommunityApi,
    token: String,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var displayName by remember(user.name) { mutableStateOf(user.name) }
    var bio by remember(user.id) { mutableStateOf("") }
    var status by remember(user.id) { mutableStateOf("") }
    var avatarImage by remember(user.id) { mutableStateOf<ImageBitmap?>(null) }
    var bannerImage by remember(user.id) { mutableStateOf<ImageBitmap?>(null) }
    var verified by remember(user.id) { mutableStateOf(false) }
    var founder by remember(user.id) { mutableStateOf(false) }
    var verifiedBadge by remember(user.id) { mutableStateOf<ImageBitmap?>(null) }
    var founderBadge by remember(user.id) { mutableStateOf<ImageBitmap?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    suspend fun readImage(uri: android.net.Uri): Pair<ByteArray, ImageBitmap> = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Não foi possível ler a imagem.")
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalArgumentException("Formato de imagem não reconhecido.")
        val converted = ByteArrayOutputStream().use { stream ->
            if (!decoded.compress(Bitmap.CompressFormat.JPEG, 88, stream)) {
                throw IllegalArgumentException("Não foi possível preparar a imagem.")
            }
            stream.toByteArray()
        }
        converted to decoded.asImageBitmap()
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val (bytes, bitmap) = readImage(uri)
                api.uploadProfileImage(token, "avatar", bytes, "image/jpeg")
                avatarImage = bitmap
                notice = "Foto de perfil atualizada."
                errorMessage = null
            }.onFailure { errorMessage = it.userMessage() }
        }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val (bytes, bitmap) = readImage(uri)
                api.uploadProfileImage(token, "banner", bytes, "image/jpeg")
                bannerImage = bitmap
                notice = "Capa atualizada."
                errorMessage = null
            }.onFailure { errorMessage = it.userMessage() }
        }
    }

    suspend fun loadBadge(kind: String): ImageBitmap? = runCatching {
        val bytes = api.badgeImage(token, kind)
        withContext(Dispatchers.IO) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }.getOrNull()

    LaunchedEffect(token, user.id) {
        var profileVerified = false
        var profileFounder = false
        runCatching { api.getJson("/v1/me", token) as? JSONObject }
            .onSuccess { profile ->
                profile?.let {
                    displayName = it.optString("name", user.name)
                    bio = it.optString("bio")
                    status = it.optString("status")
                    profileVerified = it.optBoolean("verified", it.optBoolean("email_verified", false))
                    profileFounder = it.optBoolean("founder", false)
                    verified = profileVerified
                    founder = profileFounder
                }
            }
        verifiedBadge = if (profileVerified) loadBadge("verified") else null
        founderBadge = if (profileFounder) loadBadge("founder") else null
        runCatching {
            val bytes = api.userImage(token, user.id, "avatar")
            avatarImage = withContext(Dispatchers.IO) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
        runCatching {
            val bytes = api.userImage(token, user.id, "banner")
            bannerImage = withContext(Dispatchers.IO) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    }

    val currentAvatar = avatarImage
    val currentBanner = bannerImage

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(TakoColors.BackgroundDeep, TakoColors.Background)))
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(174.dp)
                .clip(RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp))
                .background(Brush.linearGradient(listOf(TakoColors.LavenderContainer, TakoColors.PeachContainer, TakoColors.Surface)))
        ) {
            currentBanner?.let {
                Image(
                    bitmap = it,
                    contentDescription = "Capa do perfil",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, TakoColors.BackgroundDeep.copy(alpha = 0.72f)))))
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(TakoColors.Lavender),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.tako_logo),
                        contentDescription = null,
                        tint = TakoColors.OnLavender,
                        modifier = Modifier.size(25.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text("TAKO", color = TakoColors.TextPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { bannerPicker.launch("image/*") }) {
                    Text("Editar capa", color = TakoColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(92.dp).clip(CircleShape).background(TakoColors.Lavender)
                        .border(4.dp, TakoColors.Background, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (currentAvatar != null) {
                        Image(
                            bitmap = currentAvatar,
                            contentDescription = "Foto de perfil",
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text(
                            initials(displayName),
                            color = TakoColors.OnLavender,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            displayName,
                            color = TakoColors.TextPrimary,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (verified) {
                            Spacer(Modifier.width(6.dp))
                            if (verifiedBadge != null) {
                                Image(
                                    bitmap = verifiedBadge!!,
                                    contentDescription = "Selo de conta verificada",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(23.dp)
                                )
                            } else {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Conta verificada",
                                    tint = TakoColors.Blue,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    Text("@${user.username}", color = TakoColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    if (founder) {
                        Row(
                            Modifier.padding(top = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (founderBadge != null) {
                                Image(
                                    bitmap = founderBadge!!,
                                    contentDescription = "Selo de fundador",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(17.dp)
                                )
                            } else {
                                Text("✦", color = TakoColors.Peach, style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "FUNDADOR",
                                color = TakoColors.Peach,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { showEdit = true },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TakoColors.Lavender, contentColor = TakoColors.OnLavender)
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Editar perfil", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { avatarPicker.launch("image/*") },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TakoColors.TextPrimary)
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Foto")
                }
            }

            notice?.let { message ->
                ProfileMessage(message, success = true, modifier = Modifier.padding(top = 16.dp))
            }
            errorMessage?.let { message ->
                ProfileMessage(message, success = false, modifier = Modifier.padding(top = 16.dp))
            }

            ProfileSection(title = "SOBRE VOCÊ", modifier = Modifier.padding(top = 24.dp)) {
                Text(
                    bio.ifBlank { "Conte um pouco sobre você para seus contatos." },
                    color = if (bio.isBlank()) TakoColors.TextMuted else TakoColors.TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(status, color = TakoColors.Mint, style = MaterialTheme.typography.bodyMedium)
                }
            }

            ProfileSection(title = "CONTA", modifier = Modifier.padding(top = 14.dp)) {
                ProfileDetail("E-mail", user.email.ifBlank { "Não informado" })
                ProfileDetail("Nome de usuário", "@${user.username}")
                ProfileDetail("Verificação", if (verified) "Conta verificada" else "Confirme seu e-mail")
            }

            TextButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 28.dp)
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null, tint = TakoColors.Error, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sair da conta", color = TakoColors.Error, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showEdit) {
        AlertDialog(
            onDismissRequest = { if (!saving) showEdit = false },
            title = { Text("Editar perfil") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it.take(32) },
                        label = { Text("Nome") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it.take(500) },
                        label = { Text("Bio") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = status,
                        onValueChange = { status = it.take(120) },
                        label = { Text("Status") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!saving) {
                            saving = true
                            showEdit = false
                            scope.launch {
                                runCatching { api.updateProfile(token, displayName.trim(), bio.trim(), status.trim()) }
                                    .onSuccess {
                                        notice = "Perfil atualizado."
                                        errorMessage = null
                                    }
                                    .onFailure { errorMessage = it.userMessage() }
                                saving = false
                            }
                        }
                    },
                    enabled = !saving && displayName.isNotBlank()
                ) {
                    if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Salvar")
                }
            },
            dismissButton = { TextButton(onClick = { showEdit = false }, enabled = !saving) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun ProfileSection(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(TakoColors.Surface)
            .border(1.dp, TakoColors.OutlineSoft, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = TakoColors.Lavender, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun ProfileDetail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TakoColors.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(112.dp))
        Text(value, color = TakoColors.TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

@Composable
private fun ProfileMessage(message: String, success: Boolean, modifier: Modifier = Modifier) {
    Text(
        message,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (success) TakoColors.MintContainer else TakoColors.ErrorContainer)
            .padding(13.dp),
        color = if (success) TakoColors.Mint else TakoColors.Error,
        style = MaterialTheme.typography.bodySmall
    )
}

private fun initials(name: String): String = name.trim().split(Regex("\\s+"))
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercase() }
    .ifBlank { "?" }

private fun Throwable.userMessage(): String = message
    ?.takeIf { it.isNotBlank() }
    ?: "Não foi possível concluir. Tente novamente."
