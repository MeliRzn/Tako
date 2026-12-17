package com.tako.app.feature.community

import android.content.Context
import io.livekit.android.LiveKit
import io.livekit.android.room.Room

/**
 * Owns the LiveKit room for one accepted Tako call.
 * Microphone/camera permissions must be granted by the UI before connect().
 */
class LiveKitCallSession(context: Context) {
    private val appContext = context.applicationContext
    private var room: Room? = null

    suspend fun connect(serverUrl: String, participantToken: String, video: Boolean) {
        disconnect()
        val nextRoom = LiveKit.create(appContext)
        try {
            nextRoom.connect(serverUrl, participantToken)
            nextRoom.localParticipant.setMicrophoneEnabled(true)
            if (video) nextRoom.localParticipant.setCameraEnabled(true)
            room = nextRoom
        } catch (failure: Throwable) {
            runCatching { nextRoom.disconnect() }
            nextRoom.release()
            throw failure
        }
    }

    suspend fun disconnect() {
        val current = room ?: return
        room = null
        current.disconnect()
        current.release()
    }

    fun isConnected(): Boolean = room != null
}
