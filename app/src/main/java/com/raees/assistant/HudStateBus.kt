package com.raees.assistant

import android.os.Handler
import android.os.Looper

/**
 * Stage 2: HUD state bus.
 *
 * VoiceService, AgentLoop aur MainActivity ek hi zuban mein HUD ki halat
 * batate hain. Bus hamesha main thread par deliver karta hai, taake
 * ReactorView ko seedha update kiya ja sake. State enum HudState hai
 * (RaeesComposeCanvas.kt mein, Compose HUD ke sath shared); STANDBY
 * aur IDLE dono "intezar" ki halat hain.
 */
object HudStateBus {
    fun interface Listener {
        fun onState(state: HudState)
    }

    private val listeners = mutableSetOf<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var current: HudState = HudState.STANDBY
        private set

    fun addListener(listener: Listener) {
        synchronized(listeners) { listeners.add(listener) }
    }

    fun removeListener(listener: Listener) {
        synchronized(listeners) { listeners.remove(listener) }
    }

    fun publish(state: HudState) {
        if (state == current) return
        current = state
        mainHandler.post {
            val snapshot: List<Listener>
            synchronized(listeners) { snapshot = listeners.toList() }
            for (listener in snapshot) {
                try {
                    listener.onState(state)
                } catch (_: Exception) {
                    // Aik listener ki ghalti dosre ko nahi rokni.
                }
            }
        }
    }
}
