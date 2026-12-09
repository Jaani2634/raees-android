package com.raees.assistant

import android.util.Log

/**
 * Aik awaaz lock (Realtime Phase 1 extension, 9 Dec 2026).
 *
 * Masla: Piper, Neural aur system TTS ke alag alag AudioTrack /
 * TextToSpeech instance the — naya speak() purana band kiye
 * baghair shuru ho jata tha, is liye 2-3 awazein aik sath aati
 * thin. Saboot:
 * - PiperTtsEngine.speak() har dafa naya Thread aur naya
 *   AudioTrack banata tha; stop() sirf aakhri track band karta
 *   tha (audioTrack field overwrite), pehla track bajta rehta tha.
 * - NeuralTtsEngine.speak() ka bhi apna alag track tha, is liye
 *   Piper aur Neural aik sath baj sakte the.
 * - Piper.prepare() race: doosra speak() jab preparing=true
 *   dekhta to fori onError deta, caller system TTS par chala
 *   jata jabke pehla Piper abhi generate kar raha tha — Piper
 *   + system TTS aik sath.
 * - MainActivity.speakWithEmotion() ke shuru mein koi stop nahi
 *   tha, aur MorningBriefingService ki do onStartCommand calls
 *   (alert + briefing) do Piper thread aik sath chala deti thin.
 *
 * Hal: bolne ka har rasta (PiperTtsEngine, NeuralTtsEngine,
 * MorningBriefingService system fallback, VisionOcr system
 * fallback, IntruderWarningActivity) speak se pehle yahi lock
 * leta hai. Lock lene par purane owner ka stop callback chalta
 * hai (purani awaaz cancel), aur har speak ko aik generation
 * token milta hai — purani generation ka audio beech mein bhi
 * ruk jata hai (playback loop har chunk par token check karta
 * hai). Queue nahi hai: naya bolna purane ko cancel karta hai,
 * taake jawab hamesha taaza ho.
 *
 * MainActivity.speakWithEmotion / StreamingSpeaker ka interface
 * wesa hi hai — lock engine level par hai, is liye un ko chhere
 * baghair har rasta lock se guzarta hai. MainActivity ka system
 * TTS (speakSystem) bhi lock mein hai ("main-system" generation).
 */
object VoiceManager {
    private const val TAG = "RaeesVoiceLock"

    private val lock = Any()

    @Volatile
    private var owner: String? = null

    private var generation = 0L

    private var stopPrevious: (() -> Unit)? = null

    /**
     * Lock lo: purani awaaz band karo, naya generation token do.
     * onStop purani awaaz band karne ka tareeqa hai (Piper.stop,
     * Neural.stop, ya system TTS stop). onStop lock ke bahar
     * chalta hai, taake deadlock na ho.
     */
    fun acquire(ownerName: String, onStop: (() -> Unit)? = null): Long {
        val previous: (() -> Unit)?
        val gen: Long
        synchronized(lock) {
            previous = stopPrevious
            stopPrevious = onStop
            owner = ownerName
            generation += 1
            gen = generation
        }
        try {
            previous?.invoke()
        } catch (e: Exception) {
            Log.e(TAG, "acquire: purani awaaz band karte waqt ghalti: ${e.message}")
        }
        Log.d(TAG, "acquire owner=$ownerName gen=$gen")
        return gen
    }

    /** Ye generation abhi bhi bolne wali hai ya purani ho gayi? */
    fun isCurrent(gen: Long): Boolean {
        if (gen == 0L) return false
        synchronized(lock) { return gen == generation }
    }

    /** Abhi kaun bol raha hai (log ke liye). */
    fun currentOwner(): String? = owner

    /**
     * Lock chhoro — sirf tab jab yehi generation abhi current ho.
     * Purani generation ka release naye owner ka lock nahi chherega.
     */
    fun release(gen: Long) {
        synchronized(lock) {
            if (gen == generation) {
                owner = null
                stopPrevious = null
            }
        }
    }

    /** Jo bhi bol raha ho, band karo (stop button / session end). */
    fun stopAll() {
        val previous: (() -> Unit)?
        synchronized(lock) {
            previous = stopPrevious
            owner = null
            stopPrevious = null
            generation += 1
        }
        try {
            previous?.invoke()
        } catch (e: Exception) {
            Log.e(TAG, "stopAll failed: ${e.message}")
        }
    }
}
