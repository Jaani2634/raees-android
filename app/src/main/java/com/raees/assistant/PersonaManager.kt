package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 12 (v0.1.9, Full Plan Section 2 H.40, test 85): Pals
 * personas.
 *
 * Persona badalne par sirf lehja badalta hai, brain aur rules
 * wahi rehte hain:
 * - DOSTANA: dostana lehja, garmajoshi se baat.
 * - RASMI: rasmi aur shayista lehja.
 * - MUKHTASAR: sirf zaroori baat, pehla jumla.
 *
 * Persona sirf style hai: core text wahi rehta hai, aur
 * styled text par bhi output guardrail chalta hai (GuardrailEngine),
 * is liye persona se koi rule nahi tootta aur koi personal
 * data leak nahi hota. Choice SharedPreferences mein save
 * hoti hai, app band karke kholo to wahi persona milta hai.
 */
object PersonaManager {

    private const val TAG = "RaeesPersona"
    private const val PREFS = "raees_persona"
    private const val KEY_PERSONA = "persona"

    enum class Persona(val id: String, val label: String, val describe: String) {
        DOSTANA("dostana", "Dostana", "Dost ki tarah, garmajoshi se baat karta hai"),
        RASMI("rasmi", "Rasmi", "Rasmi aur shayista lehje mein baat karta hai"),
        MUKHTASAR("mukhtasar", "Mukhtasar", "Sirf zaroori baat, lambi baat nahi karta")
    }

    fun all(): List<Persona> = Persona.values().toList()

    fun fromId(id: String): Persona =
        Persona.values().firstOrNull { it.id == id } ?: Persona.DOSTANA

    /** Abhi ka persona parho, default DOSTANA. */
    fun current(context: Context): Persona {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PERSONA, Persona.DOSTANA.id).orEmpty()
        return fromId(id)
    }

    /** Persona badlo aur save karo, log marker ke saath. */
    fun setPersona(context: Context, persona: Persona) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PERSONA, persona.id).apply()
        Log.d(TAG, "persona switch id=${persona.id}")
    }

    /** Abhi ke persona se text style karo. */
    fun apply(context: Context, text: String): String =
        apply(text, current(context))

    /**
     * Text par persona ka lehja lagao. Core text wahi rehta
     * hai, sirf shuru aur aakhir badalta hai. MUKHTASAR mein
     * pehla jumla hi rehta hai. Styled text par output
     * guardrail bhi chalta hai, is liye leak nahi hota.
     */
    fun apply(text: String, persona: Persona): String {
        if (text.isBlank()) return text
        val styled = when (persona) {
            Persona.DOSTANA -> "Dost, $text Batao, aur kuch chahiye?"
            Persona.RASMI -> "Aap ke sawal ka jawab: $text Shukriya."
            Persona.MUKHTASAR -> firstSentence(text)
        }
        val check = GuardrailEngine.checkOutput(styled)
        return if (!check.allowed) {
            Log.d(TAG, "persona output guardrail roka id=${persona.id}")
            check.maskedText.ifBlank { "Ye jawab nahi de sakta." }
        } else {
            check.maskedText
        }
    }

    /** Pehla jumla nikalo, mukhtasar persona ke liye. */
    fun firstSentence(text: String): String {
        val trimmed = text.trim()
        val end = trimmed.indexOfFirst { it == '.' || it == '!' || it == '؟' }
        return if (end < 0) {
            trimmed.take(120)
        } else {
            trimmed.substring(0, end + 1)
        }
    }

    /** Demo line: aik hi text teen personas mein kaisa lagta hai. */
    fun demoText(persona: Persona): String {
        val core = "Aaj mosam acha hai, bahar ja sakte hain."
        return apply(core, persona)
    }
}
