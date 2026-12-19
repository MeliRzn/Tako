package com.tako.app.feature.community

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.room.track.LocalVideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Owns the LiveKit room and publishes call controls/video tracks to the Compose UI.
 * The foreground call service is managed by the screen while the call is active.
 */
class LiveKitCallSession(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var eventsJob: Job? = null
    private var previousAudioMode: Int? = null
    private var previousSpeakerphoneState: Boolean? = null
    private var previousCommunicationDevice: AudioDeviceInfo? = null

    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()

    private val _microphoneEnabled = MutableStateFlow(true)
    val microphoneEnabled: StateFlow<Boolean> = _microphoneEnabled.asStateFlow()

    private val _cameraEnabled = MutableStateFlow(false)
    val cameraEnabled: StateFlow<Boolean> = _cameraEnabled.asStateFlow()

    private val _speakerEnabled = MutableStateFlow(false)
    val speakerEnabled: StateFlow<Boolean> = _speakerEnabled.asStateFlow()

    suspend fun connect(serverUrl: String, participantToken: String, video: Boolean) {
        disconnect()
        previousAudioMode = audioManager.mode
        previousSpeakerphoneState = audioManager.isSpeakerphoneOn
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            previousCommunicationDevice = audioManager.communicationDevice
        }
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        setSpeakerEnabled(video)

        val nextRoom = LiveKit.create(appContext)
        room = nextRoom
        eventsJob = scope.launch {
            nextRoom.events.events.collect { event ->
                when (event) {
                    is RoomEvent.TrackSubscribed -> {
                        val track = event.track as? VideoTrack
                        if (track != null && _remoteVideo.value == null) _remoteVideo.value = track
                    }
                    is RoomEvent.TrackUnsubscribed -> {
                        if (_remoteVideo.value === event.track) refreshRemoteVideo(nextRoom)
                    }
                    is RoomEvent.ParticipantDisconnected -> refreshRemoteVideo(nextRoom)
                    is RoomEvent.TrackUnpublished -> refreshRemoteVideo(nextRoom)
                    else -> Unit
                }
            }
        }

        try {
            nextRoom.connect(serverUrl, participantToken)
            _microphoneEnabled.value = nextRoom.localParticipant.setMicrophoneEnabled(true)
            if (video) {
                _cameraEnabled.value = nextRoom.localParticipant.setCameraEnabled(true)
                _localVideo.value = nextRoom.localParticipant
                    .getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
            } else {
                _cameraEnabled.value = false
                _localVideo.value = null
            }
            refreshRemoteVideo(nextRoom)
        } catch (failure: Throwable) {
            eventsJob?.cancel()
            eventsJob = null
            room = null
            runCatching { nextRoom.disconnect() }
            nextRoom.release()
            restoreAudioRoute()
            throw failure
        }
    }

    fun currentRoom(): Room? = room

    suspend fun toggleMicrophone(): Boolean {
        val current = room ?: return false
        val enabled = !_microphoneEnabled.value
        current.localParticipant.setMicrophoneEnabled(enabled)
        _microphoneEnabled.value = enabled
        return enabled
    }

    suspend fun toggleCamera(): Boolean {
        val current = room ?: return false
        val enabled = !_cameraEnabled.value
        current.localParticipant.setCameraEnabled(enabled)
        _cameraEnabled.value = enabled
        _localVideo.value = if (enabled) {
            current.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
        } else null
        return enabled
    }

    fun switchCamera(): Boolean {
        val current = room ?: return false
        if (!_cameraEnabled.value) return false
        val track = current.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
            ?: return false
        track.switchCamera()
        return true
    }

    fun toggleSpeaker(): Boolean {
        setSpeakerEnabled(!_speakerEnabled.value)
        return _speakerEnabled.value
    }

    private fun setSpeakerEnabled(enabled: Boolean) {
        _speakerEnabled.value = enabled
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val wantedType = if (enabled) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            val target = audioManager.availableCommunicationDevices.firstOrNull { it.type == wantedType }
            if (target != null) runCatching { audioManager.setCommunicationDevice(target) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.isSpeakerphoneOn = enabled }
        }
    }

    private fun refreshRemoteVideo(current: Room) {
        _remoteVideo.value = current.remoteParticipants.values
            .asSequence()
            .flatMap { it.trackPublications.values.asSequence() }
            .mapNotNull { it.track as? VideoTrack }
            .firstOrNull()
    }

    suspend fun disconnect() {
        eventsJob?.cancel()
        eventsJob = null
        val current = room
        room = null
        _localVideo.value = null
        _remoteVideo.value = null
        _microphoneEnabled.value = true
        _cameraEnabled.value = false
        if (current != null) {
            try {
                current.disconnect()
                current.release()
            } finally {
                restoreAudioRoute()
            }
        } else {
            restoreAudioRoute()
        }
    }

    private fun restoreAudioRoute() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val previous = previousCommunicationDevice
            if (previous != null && audioManager.availableCommunicationDevices.any { it.id == previous.id }) {
                runCatching { audioManager.setCommunicationDevice(previous) }
            } else {
                runCatching { audioManager.clearCommunicationDevice() }
            }
        } else {
            previousSpeakerphoneState?.let {
                @Suppress("DEPRECATION")
                runCatching { audioManager.isSpeakerphoneOn = it }
            }
        }
        previousAudioMode?.let { runCatching { audioManager.mode = it } }
        previousSpeakerphoneState = null
        previousAudioMode = null
        previousCommunicationDevice = null
        _speakerEnabled.value = false
    }

    fun isConnected(): Boolean = room != null
}
