package com.tako.app.feature.community

import android.content.Context
import android.media.AudioManager
import io.livekit.android.LiveKit
import io.livekit.android.room.Room

/**
 * Owns the LiveKit room for one accepted Tako call.
 * Microphone/camera permissions must be granted by the UI before connect().
 */
class LiveKitCallSession(context: Context) {
    private val appContext = context.applicationContext
    private var room: Room? = null
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode: Int? = null
    private var previousSpeakerphoneState: Boolean? = null

    suspend fun connect(serverUrl: String, participantToken: String, video: Boolean) {
        disconnect()
        previousAudioMode = audioManager.mode
        previousSpeakerphoneState = audioManager.isSpeakerphoneOn
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioManager.isSpeakerphoneOn = true
        val nextRoom = LiveKit.create(appContext)
        try {
            nextRoom.connect(serverUrl, participantToken)
            nextRoom.localParticipant.setMicrophoneEnabled(true)
            if (video) nextRoom.localParticipant.setCameraEnabled(true)
            room = nextRoom
        } catch (failure: Throwable) {
            runCatching { nextRoom.disconnect() }
            nextRoom.release()
            restoreAudioRoute()
            throw failure
        }
    }

    suspend fun disconnect() {
        val current = room ?: return
        room = null
        try {
            current.disconnect()
            current.release()
        } finally {
            restoreAudioRoute()
        }
    }

    private fun restoreAudioRoute() {
        previousSpeakerphoneState?.let { runCatching { audioManager.isSpeakerphoneOn = it } }
        previousAudioMode?.let { runCatching { audioManager.mode = it } }
        previousSpeakerphoneState = null
        previousAudioMode = null
    }

    fun isConnected(): Boolean = room != null
}
