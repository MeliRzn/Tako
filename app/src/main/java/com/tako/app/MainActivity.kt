package com.tako.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.tako.app.data.local.SecureSessionStore
import com.tako.app.data.remote.AuthApi
import com.tako.app.data.remote.CommunityApi
import com.tako.app.feature.auth.AuthScreen
import com.tako.app.feature.auth.AuthViewModel
import com.tako.app.feature.community.ChatDirectoryMode
import com.tako.app.feature.community.ConversationsScreen
import com.tako.app.feature.profile.ProfileScreen
import com.tako.app.ui.theme.TakoColors
import com.tako.app.ui.theme.TakoTheme

class MainActivity : ComponentActivity() {
    private var communityApi: CommunityApi? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authViewModel = ViewModelProvider(
            this,
            AuthViewModel.Factory(
                AuthApi(BuildConfig.API_BASE_URL),
                SecureSessionStore(applicationContext),
                applicationContext
            )
        )[AuthViewModel::class.java]
        communityApi = CommunityApi(AuthApi(BuildConfig.API_BASE_URL))
        val notificationChannel = intent?.data?.getQueryParameter("channel")
        val openCalls = !intent?.data?.getQueryParameter("call").isNullOrBlank()
        setContent {
            TakoTheme {
                TakoApp(
                    authViewModel = authViewModel,
                    communityApi = communityApi!!,
                    notificationChannel = notificationChannel,
                    openCalls = openCalls
                )
            }
        }
    }

    override fun onDestroy() {
        communityApi?.close()
        super.onDestroy()
    }
}

@Composable
private fun TakoApp(
    authViewModel: AuthViewModel,
    communityApi: CommunityApi,
    notificationChannel: String?,
    openCalls: Boolean
) {
    val authState by authViewModel.state.collectAsState()
    when {
        authState.isLoading -> TakoLoadingScreen()
        authState.user == null || authState.accessToken == null -> AuthScreen(
            state = authState,
            onSignIn = authViewModel::signIn,
            onRegister = authViewModel::register,
            onVerify = authViewModel::verifyEmail,
            onResendCode = authViewModel::resendVerification
        )
        else -> SignedInShell(
            user = authState.user!!,
            accessToken = authState.accessToken!!,
            communityApi = communityApi,
            onLogout = authViewModel::logout,
            notificationChannel = notificationChannel,
            openCalls = openCalls
        )
    }
}

@Composable
private fun TakoLoadingScreen() {
    Box(
        Modifier.fillMaxSize().background(TakoColors.Background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                Modifier.size(62.dp).padding(0.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TakoColors.Lavender
                ) {
                    Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.tako_logo),
                            contentDescription = "TAKO",
                            tint = TakoColors.OnLavender,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }
            Text("TAKO", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            CircularProgressIndicator(color = TakoColors.Lavender, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        }
    }
}

private data class Destination(val title: String, val icon: Int)

private val ShellDestinations = listOf(
    Destination("Contatos", R.drawable.tako_contacts),
    Destination("Grupos", R.drawable.tako_groups),
    Destination("Perfil", R.drawable.tako_profile)
)

@Composable
private fun SignedInShell(
    user: com.tako.app.data.remote.AuthUser,
    accessToken: String,
    communityApi: CommunityApi,
    onLogout: () -> Unit,
    notificationChannel: String?,
    openCalls: Boolean
) {
    val context = LocalContext.current
    var showNotificationPrompt by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var conversationOpen by remember { mutableStateOf(false) }
    var pendingChannelId by rememberSaveable { mutableStateOf<String?>(notificationChannel) }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !context.getSharedPreferences("tako_preferences", Context.MODE_PRIVATE).getBoolean("notification_prompted", false)
        ) {
            showNotificationPrompt = true
        }
    }
    LaunchedEffect(notificationChannel) {
        if (!notificationChannel.isNullOrBlank()) {
            selectedTab = 0
            pendingChannelId = notificationChannel
            conversationOpen = false
        }
    }
    LaunchedEffect(openCalls) {
        if (openCalls) selectedTab = 0
    }

    fun markNotificationPrompted() {
        context.getSharedPreferences("tako_preferences", Context.MODE_PRIVATE)
            .edit().putBoolean("notification_prompted", true).apply()
    }

    if (showNotificationPrompt) {
        AlertDialog(
            onDismissRequest = {
                markNotificationPrompted()
                showNotificationPrompt = false
            },
            title = { Text("Fique por dentro") },
            text = { Text("Ative as notificações para não perder mensagens e chamadas. O conteúdo continua protegido.") },
            confirmButton = {
                TextButton(onClick = {
                    markNotificationPrompted()
                    showNotificationPrompt = false
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Ativar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    markNotificationPrompted()
                    showNotificationPrompt = false
                }) { Text("Agora não") }
            }
        )
    }

    val chatMode = if (selectedTab == 1) ChatDirectoryMode.GROUPS else ChatDirectoryMode.CONTACTS
    Scaffold(
        containerColor = TakoColors.Background,
        bottomBar = {
            if (!conversationOpen) {
                NavigationBar(
                    containerColor = TakoColors.Surface,
                    contentColor = TakoColors.TextPrimary,
                    tonalElevation = 0.dp
                ) {
                    ShellDestinations.forEachIndexed { index, destination ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = {
                                selectedTab = index
                                conversationOpen = false
                                pendingChannelId = null
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = TakoColors.Lavender,
                                selectedTextColor = TakoColors.TextPrimary,
                                indicatorColor = TakoColors.LavenderContainer,
                                unselectedIconColor = TakoColors.TextMuted,
                                unselectedTextColor = TakoColors.TextMuted
                            ),
                            icon = {
                                Icon(
                                    painter = painterResource(destination.icon),
                                    contentDescription = destination.title,
                                    modifier = Modifier.size(23.dp)
                                )
                            },
                            label = { Text(destination.title, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            if (selectedTab == 2) {
                ProfileScreen(
                    user = user,
                    api = communityApi,
                    token = accessToken,
                    onLogout = onLogout
                )
            } else {
                ConversationsScreen(
                    api = communityApi,
                    token = accessToken,
                    initialChannelId = pendingChannelId,
                    currentUserId = user.id,
                    mode = chatMode,
                    onConversationOpened = { conversationOpen = it }
                )
            }
        }
    }
}
