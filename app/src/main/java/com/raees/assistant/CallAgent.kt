package com.raees.assistant

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Call Agent prototype (Step 3, v0.1.9, Full Plan feature 39, calls
 * research section 8 aur 10.3).
 *
 * Prototype hai, live feature nahi: test mode mein call ka loop
 * chalata hai — mic se sunna (Vosk STT), brain se jawab
 * (OfflineBrain), TTS se bolna (Piper). Half-duplex hai: bolte waqt
 * STT band rehta hai, jawab khatam ho to sunna dobara shuru hota hai.
 *
 * Pehli line mein caller ko batana lazmi hai ke ye AI assistant bol
 * raha hai (greeting, R.string.call_greeting). Sirf wohi calls pick
 * hoti hain jin ke liye user ne kaha ho (allowlist, Step 9 mein
 * live hoga) — Step 3 mein sirf prototype, overlay se Approve par
 * shuru hota hai.
 *
 * Takeover (calls research section 9.5): user "Main bolta hun" dabaye
 * to Raees fori khamosh ho jaye — mic band, TTS band, sunna band,
 * speakerphone band, call poori tarah user ki ho jaye. Takeover ke
 * baad Raees khud wapas nahi aata.
 *
 * Safety: aik call mein zyada se zyada 10 exchanges, phir loop ruk
 * jata hai. Vosk x86 emulator par nahi chalta (NativeSupport guard):
 * wahan sunna band rehta hai, lekin test hook se caller ki line
 * simulate ho sakti hai (simulateCallerText), brain aur TTS ka rasta
 * wahi chalta hai.
 */
object CallAgent {

    enum class State {
        IDLE, LISTENING, THINKING, SPEAKING, TAKEOVER
    }

    private const val TAG = "RaeesCallAgent"
    private const val MAX_EXCHANGES = 10

    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var voskHelper: VoskHelper? = null
    private var state: State = State.IDLE
    private var exchanges: Int = 0
    private var errorCount: Int = 0

    @Volatile
    var isActive: Boolean = false
        private set

    fun currentState(): State = state

    /**
     * Prototype loop shuru karo (overlay se Approve par). Pehle
     * accessibility se answer button tap karne ki koshish hoti hai
     * (na mile to user khud uthaye), phir speakerphone on aur greeting.
     */
    fun start(context: Context, callerName: String, callerNumber: String) {
        if (isActive) {
            Log.d(TAG, "already active, ignoring start")
            return
        }
        appContext = context.applicationContext
        isActive = true
        exchanges = 0
        errorCount = 0
        state = State.IDLE
        val audio = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager = audio
        try {
            audio?.mode = AudioManager.MODE_IN_COMMUNICATION
            audio?.isSpeakerphoneOn = true
        } catch (e: Exception) {
            Log.e(TAG, "speakerphone on failed: ${e.message}")
        }
        Log.d(TAG, "call agent start, speakerphone on")
        val answered = RaeesAccessibilityService.tapAnswerButton()
        Log.d(TAG, "answer button tap=$answered")
        val greeting = appContext?.getString(R.string.call_greeting).orEmpty()
        if (greeting.isNotBlank()) {
            speakReply(greeting)
        } else {
            listenOnce()
        }
    }

    /** Poora loop band karo: mic band, TTS band, speakerphone band. */
    fun stop() {
        isActive = false
        try {
            voskHelper?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "stopListening failed: ${e.message}")
        }
        try {
            PiperTtsEngine.stop()
        } catch (e: Exception) {
            Log.e(TAG, "TTS stop failed: ${e.message}")
        }
        speakerphoneOff()
        state = State.IDLE
        Log.d(TAG, "stopped")
    }

    /**
     * Takeover: user khud bolna chahta hai. Raees fori khamosh:
     * mic band, TTS band, sunna band, speakerphone band (phone kaan
     * par le lo). Is ke baad Raees khud wapas nahi aata.
     */
    fun takeover() {
        isActive = false
        try {
            voskHelper?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "takeover stopListening failed: ${e.message}")
        }
        try {
            PiperTtsEngine.stop()
        } catch (e: Exception) {
            Log.e(TAG, "takeover TTS stop failed: ${e.message}")
        }
        speakerphoneOff()
        state = State.TAKEOVER
        val msg = appContext?.getString(R.string.call_overlay_takeover)
            ?: "Aap bol rahe hain"
        CallOverlayService.setStatus(msg)
        Log.d(TAG, "takeover, Raees khamosh (mic band, TTS band, speakerphone band)")
    }

    /**
     * Test hook (sirf debug build, TestHookReceiver cmd=callagent
     * action=text): caller ki line simulate karo, asal loop jesa hi
     * brain aur TTS chale. Emulator par Vosk nahi chalta, is liye ye
     * rasta item 52 ke test ke liye hai.
     */
    fun simulateCallerText(text: String) {
        if (!isActive) {
            Log.d(TAG, "simulate text jab agent active nahi, ignore")
            return
        }
        onCallerSaid(text)
    }

    private fun speakerphoneOff() {
        try {
            audioManager?.isSpeakerphoneOn = false
            audioManager?.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
            Log.e(TAG, "speakerphone off failed: ${e.message}")
        }
        audioManager = null
    }

    private fun listenOnce() {
        val ctx = appContext ?: return
        if (!isActive || state == State.TAKEOVER) return
        val helper = VoskHelper(ctx)
        voskHelper = helper
        if (!helper.isVoskUsable()) {
            Log.d(TAG, "Vosk usable nahi, sunna band (test mode mein text se baat karein)")
            CallOverlayService.setStatus("Mic nahi chal raha, test mode")
            return
        }
        state = State.LISTENING
        CallOverlayService.setStatus(ctx.getString(R.string.call_overlay_listening))
        try {
            helper.startListening(false, object : VoskHelper.Listener {
                override fun onPartial(text: String, level: Float) {
                    // Partial transcript overlay par spam karta hai, ignore.
                }

                override fun onFinal(text: String) {
                    if (text.isNotBlank()) {
                        errorCount = 0
                        onCallerSaid(text)
                    }
                }

                override fun onError(message: String) {
                    Log.d(TAG, "Vosk error: $message")
                    errorCount++
                    if (isActive && errorCount < 3) {
                        mainHandler.postDelayed({ listenOnce() }, 2000L)
                    }
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "startListening failed: ${e.message}")
        }
    }

    private fun onCallerSaid(text: String) {
        if (!isActive) return
        exchanges++
        Log.d(TAG, "caller line mili (chars=${text.length})")
        CallOverlayService.addTranscript("Caller: $text")
        Thread {
            try {
                state = State.THINKING
                val ctx = appContext ?: return@Thread
                val reply = LiteBrain.reply(ctx, text, emptyList())
                Log.d(TAG, "reply: $reply")
                CallOverlayService.addTranscript("Raees: $reply")
                mainHandler.post { speakReply(reply) }
            } catch (e: Exception) {
                Log.e(TAG, "brain reply failed: ${e.message}")
                mainHandler.post { if (isActive) listenOnce() }
            }
        }.start()
    }

    /**
     * Half-duplex: bolne se pehle sunna band karo, jawab khatam ho to
     * sunna dobara shuru karo. TTS na chale (x86 emulator) to bhi
     * loop atakna nahi chahiye: onError par sunna dobara shuru hota hai.
     */
    private fun speakReply(text: String) {
        val ctx = appContext ?: return
        if (!isActive) return
        if (text.isBlank()) {
            listenOnce()
            return
        }
        state = State.SPEAKING
        try {
            voskHelper?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "speak stopListening failed: ${e.message}")
        }
        CallOverlayService.setStatus(ctx.getString(R.string.call_overlay_speaking))
        // Friday Piper voice nahi hai (Qwen3 clone, English only):
        // live call Urdu me hoti hai, is liye Friday chuni ho to
        // gender ke hisab se Fasih/Aegis par normalize karo, warna
        // Piper prepare("friday") fail hota aur caller kuch na sunta.
        // Baaki choices (Fasih/Aegis/system) wese hi guzarti hain.
        val choice = PiperTtsEngine.getVoiceChoice(ctx)
        val voice = if (choice == PiperTtsEngine.VOICE_FRIDAY) {
            if (SettingsStore.getVoiceGender(ctx) == "female") {
                PiperTtsEngine.VOICE_AEGIS
            } else {
                PiperTtsEngine.VOICE_FASIH
            }
        } else {
            choice
        }
        PiperTtsEngine.speak(
            ctx,
            text,
            voice,
            onAmplitude = {},
            onStart = {},
            onDone = {
                Log.d(TAG, "TTS done")
                if (isActive && exchanges < MAX_EXCHANGES) {
                    listenOnce()
                } else {
                    stop()
                }
            },
            onError = {
                Log.d(TAG, "TTS error, sunna dobara")
                if (isActive) listenOnce()
            }
        )
    }
}
