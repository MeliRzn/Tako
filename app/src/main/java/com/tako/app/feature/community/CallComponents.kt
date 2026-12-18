package com.tako.app.feature.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tako.app.ui.theme.TakoColors
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack

@Composable
fun CallScreenOverlay(
    contactName: String,
    kind: String,
    incoming: Boolean,
    outgoing: Boolean,
    connected: Boolean,
    room: Room?,
    localVideo: VideoTrack?,
    remoteVideo: VideoTrack?,
    microphoneEnabled: Boolean,
    cameraEnabled: Boolean,
    speakerEnabled: Boolean,
    errorMessage: String? = null,
    onToggleMicrophone: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCancel: () -> Unit,
    onHangup: () -> Unit
) {
    val videoCall = kind == "video"
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        TakoColors.BackgroundDeep,
                        TakoColors.Surface,
                        TakoColors.LavenderContainer.copy(alpha = 0.42f)
                    )
                )
            )
        ) {
            if (connected && videoCall && room != null) {
                if (remoteVideo != null) {
                    CallVideoSurface(room, remoteVideo, Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(TakoColors.Surface), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(112.dp).clip(CircleShape).background(TakoColors.Lavender), contentAlignment = Alignment.Center) {
                                Text(contactName.firstOrNull()?.uppercase() ?: "T", color = TakoColors.OnLavender, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
                            }
                            Text("Aguardando vídeo da outra pessoa…", color = TakoColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (localVideo != null) {
                    CallVideoSurface(
                        room,
                        localVideo,
                        Modifier.align(Alignment.TopEnd).padding(top = 54.dp, end = 16.dp)
                            .size(width = 112.dp, height = 158.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                        mirror = true
                    )
                }
                Text(
                    contactName,
                    Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 26.dp)
                        .clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        Modifier.size(148.dp).clip(CircleShape)
                            .background(TakoColors.Lavender.copy(alpha = 0.12f))
                            .border(1.dp, TakoColors.Lavender.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(112.dp).clip(CircleShape).background(
                                Brush.linearGradient(listOf(TakoColors.Lavender, TakoColors.Pink))
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                contactName.firstOrNull()?.uppercase() ?: "T",
                                color = TakoColors.OnLavender,
                                style = MaterialTheme.typography.displayLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        contactName,
                        color = TakoColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(TakoColors.SurfaceRaised)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            when {
                                connected -> if (videoCall) "Videochamada conectada" else "Chamada de voz conectada"
                                incoming -> if (videoCall) "Videochamada recebida" else "Chamada de voz recebida"
                                outgoing -> if (videoCall) "Chamando por vídeo…" else "Chamando…"
                                else -> "Conectando…"
                            },
                            color = if (connected) TakoColors.Mint else TakoColors.TextSecondary,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (videoCall && connected && localVideo != null && room != null) {
                        CallVideoSurface(
                            room,
                            localVideo,
                            Modifier.width(180.dp).height(240.dp).clip(RoundedCornerShape(18.dp)),
                            mirror = true
                        )
                    }
                }
            }

            errorMessage?.let {
                Text(
                    it,
                    Modifier.align(Alignment.TopCenter).padding(horizontal = 24.dp, vertical = 22.dp)
                        .clip(RoundedCornerShape(14.dp)).background(TakoColors.ErrorContainer).padding(12.dp),
                    color = TakoColors.Error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }

            if (connected) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(TakoColors.Surface)
                        .border(
                            1.dp,
                            TakoColors.OutlineSoft,
                            RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                        )
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        if (videoCall) "Videochamada" else "Chamada de voz",
                        color = TakoColors.TextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlButton(
                            icon = if (microphoneEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                            label = "Microfone",
                            active = microphoneEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleMicrophone
                        )
                        CallControlButton(
                            icon = if (speakerEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeDown,
                            label = "Viva-voz",
                            active = speakerEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleSpeaker
                        )
                        if (videoCall) {
                            CallControlButton(
                                icon = if (cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                label = "Câmera",
                                active = cameraEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = onToggleCamera
                            )
                            if (cameraEnabled) {
                                CallControlButton(
                                    icon = Icons.Filled.Cameraswitch,
                                    label = "Virar",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = onSwitchCamera
                                )
                            }
                        }
                        CallControlButton(
                            icon = Icons.Filled.CallEnd,
                            label = "Encerrar",
                            active = true,
                            danger = true,
                            modifier = Modifier.weight(1f),
                            onClick = onHangup
                        )
                    }
                }
            } else if (incoming) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 54.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onDecline,
                        modifier = Modifier.width(140.dp).height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TakoColors.Error, contentColor = TakoColors.OnError)
                    ) { Text("Recusar", fontWeight = FontWeight.SemiBold) }
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.width(140.dp).height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TakoColors.Mint, contentColor = TakoColors.OnMint)
                    ) { Text("Atender", fontWeight = FontWeight.SemiBold) }
                }
            } else {
                Button(
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 54.dp).height(52.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TakoColors.Error, contentColor = TakoColors.OnError)
                ) { Text("Cancelar chamada", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    danger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(54.dp).clip(CircleShape)
                .background(if (danger) TakoColors.Error else if (active) TakoColors.LavenderContainer else TakoColors.SurfaceRaised)
                .border(
                    1.dp,
                    if (active || danger) Color.Transparent else TakoColors.OutlineSoft,
                    CircleShape
                )
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (danger) TakoColors.OnError else if (active) TakoColors.Lavender else TakoColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            label,
            Modifier.fillMaxWidth(),
            color = if (danger) TakoColors.Error else TakoColors.TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CallVideoSurface(room: Room, track: VideoTrack, modifier: Modifier = Modifier, mirror: Boolean = false) {
    var attachedTrack by remember { mutableStateOf<VideoTrack?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            TextureViewRenderer(viewContext).apply {
                room.initVideoRenderer(this)
                setScalingType(livekit.org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setMirror(mirror)
            }
        },
        update = { renderer ->
            if (attachedTrack !== track) {
                attachedTrack?.removeRenderer(renderer)
                track.addRenderer(renderer)
                attachedTrack = track
            }
        },
        onRelease = { renderer ->
            attachedTrack?.removeRenderer(renderer)
            attachedTrack = null
            renderer.release()
        }
    )
}
