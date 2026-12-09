package com.raees.assistant

/**
 * Vision v0.2.0 Step 1: Vision ke 3 modes (plan Section 4).
 *
 * - DEKHO: live camera se dekhna, scene samajhna.
 * - PARHO: board, bill, book par likha text parhna (OCR).
 * - PEHCHANO: chehre aur cheezein pehchanna (sirf trusted circle
 *   ka naam, baqi sirf insan).
 *
 * Pure logic hai, koi Android API nahi — port test mein seedha
 * check hota hai. Mode VisionActivity mein bhi aur test hook
 * (cmd=vision, action=mode) se bhi badalta hai.
 */
enum class VisionMode(val urduName: String, val description: String) {
    DEKHO(
        "Dekho",
        "Camera se samne wali cheez dekho aur batayo ye kya hai."
    ),
    PARHO(
        "Parho",
        "Board, bill ya book par likha text parh kar sunao."
    ),
    PEHCHANO(
        "Pehchano",
        "Chehre aur cheezein pehchano, naam sirf trusted circle ka."
    );

    companion object {
        /** Aakhri chuna hua mode (VisionActivity aur test hook dono). */
        var current: VisionMode = DEKHO

        /** Naam se mode nikalo (dekho/parho/pehchano, case-insensitive). */
        fun fromName(name: String?): VisionMode {
            return when (name?.trim()?.lowercase()) {
                "parho" -> PARHO
                "pehchano" -> PEHCHANO
                else -> DEKHO
            }
        }

        /** Teeno modes ki Urdu list (screen aur hook ke liye). */
        fun urduNames(): List<String> = values().map { it.urduName }
    }
}
