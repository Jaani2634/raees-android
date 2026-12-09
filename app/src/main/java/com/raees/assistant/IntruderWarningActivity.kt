package com.raees.assistant

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/**
 * Repeat intruder warning: full screen, lock screen par bhi dikhta hai.
 * Kehta hai ke live photo aur screenshot save ho rahi hai. Owner PIN
 * se app khol sakta hai, warning band karne se lock nahi khulta.
 */
class IntruderWarningActivity : AppCompatActivity() {

    private var tts: TextToSpeech? = null

    // Aik awaaz lock ka generation token: naya speak aaye to ye
    // warning TTS band ho, aur activity band ho to lock chhute.
    private var voiceGen = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        setContentView(R.layout.activity_intruder_warning)
        findViewById<TextView>(R.id.warningTitle).text = getString(R.string.intruder_warning_title)
        findViewById<TextView>(R.id.warningText).text = getString(R.string.intruder_warning_text)
        findViewById<TextView>(R.id.warningSub).text = getString(R.string.intruder_warning_sub)
        findViewById<Button>(R.id.warningOk).setOnClickListener { finish() }
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // Aik awaaz lock: is se pehle bol rahi koi awaaz band ho.
                voiceGen = VoiceManager.acquire("intruder-warning") {
                    try { tts?.stop() } catch (e: Exception) { }
                }
                if (!VoiceManager.isCurrent(voiceGen)) return@TextToSpeech
                val ttsEngine = tts ?: return@TextToSpeech
                val urdu = ttsEngine.setLanguage(Locale("ur", "PK"))
                if (urdu == TextToSpeech.LANG_MISSING_DATA || urdu == TextToSpeech.LANG_NOT_SUPPORTED) {
                    ttsEngine.language = Locale.ENGLISH
                }
                ttsEngine.speak(
                    getString(R.string.intruder_warning_text),
                    TextToSpeech.QUEUE_FLUSH, null, "intruder_warning"
                )
            }
        }
    }

    override fun onDestroy() {
        VoiceManager.release(voiceGen)
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }
}
