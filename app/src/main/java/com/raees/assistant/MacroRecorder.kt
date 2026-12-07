package com.raees.assistant

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Step 10 (v0.1.9, merged plan Section 2 G.27, test 73): macro
 * recorder — repeat hone wale kaam aik dafa record karo, phir aik
 * command par dobara chalao.
 *
 * Steps DB mein `macros` table mein JSON mein rehte hain (plan
 * Section 3.4, DB 8). Har step aik kaam hai: app kholo, alarm
 * lagao, call ya SMS. Koi naya step khud nahi judta, sirf wohi
 * chalte hain jo record hue the.
 *
 * Safety: macro chalane se pehle saare steps check hote hain. Koi
 * bhi risky step (call, SMS, message) ho aur user ne approve na
 * kiya ho to macro ruk jata hai, kuch nahi chalta. Approve ke
 * baad bhi call sirf dialer kholti hai aur SMS sirf composer,
 * khud kuch nahi jata.
 */
object MacroRecorder {

    private const val TAG = "RaeesMacro"

    /** Aik macro step: kind open, alarm, call ya sms. */
    data class MacroStep(val kind: String, val target: String, val text: String = "")

    /** Record shuru karo: nayi macro banti hai, steps khaali hain. */
    fun startRecording(context: Context, name: String): Long {
        val clean = name.trim().ifBlank { "Macro" }
        return try {
            val id = RaeesDatabase.get(context).macroDao().insert(
                MacroEntity(
                    name = clean,
                    stepsJson = "[]",
                    created = System.currentTimeMillis(),
                    lastUsed = 0L
                )
            )
            SettingsStore.setMacroRecordingId(context, id)
            Log.d(TAG, "macro record shuru id=$id name=$clean")
            id
        } catch (e: Exception) {
            Log.e(TAG, "macro record shuru nahi hua: ${e.message}")
            -1L
        }
    }

    /** Abhi record ho rahi macro ki id, na ho to -1. */
    fun recordingId(context: Context): Long =
        SettingsStore.getMacroRecordingId(context)

    /** Record hoti macro mein aik step joro. */
    fun addStep(context: Context, kind: String, target: String, text: String = ""): Boolean {
        val id = recordingId(context)
        if (id <= 0) return false
        return try {
            val dao = RaeesDatabase.get(context).macroDao()
            val macro = dao.byId(id) ?: return false
            val steps = parseSteps(macro.stepsJson).toMutableList()
            steps.add(MacroStep(kind, target, text))
            dao.update(macro.copy(stepsJson = stepsToJson(steps)))
            Log.d(TAG, "macro step joda id=$id kind=$kind target=$target")
            true
        } catch (e: Exception) {
            Log.e(TAG, "macro step nahi juda: ${e.message}")
            false
        }
    }

    /** Record band karo: macro save ho gayi, ab chalai ja sakti hai. */
    fun stopRecording(context: Context): Long {
        val id = recordingId(context)
        SettingsStore.setMacroRecordingId(context, -1L)
        if (id > 0) Log.d(TAG, "macro saved id=$id")
        return id
    }

    /** Saari macros lao (nayi pehle). */
    fun list(context: Context): List<MacroEntity> {
        return try {
            RaeesDatabase.get(context).macroDao().all()
        } catch (e: Exception) {
            Log.e(TAG, "macro list nahi mili: ${e.message}")
            emptyList()
        }
    }

    /** Macro delete karo. */
    fun delete(context: Context, id: Long): Boolean {
        return try {
            RaeesDatabase.get(context).macroDao().deleteById(id)
            if (recordingId(context) == id) {
                SettingsStore.setMacroRecordingId(context, -1L)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "macro delete nahi hui: ${e.message}")
            false
        }
    }

    /** Macro chalao: steps aik ke baad aik chalte hain. */
    fun run(context: Context, macroId: Long, approvedRisky: Boolean = false): String {
        return try {
            val dao = RaeesDatabase.get(context).macroDao()
            val macro = dao.byId(macroId) ?: return "Macro nahi mili"
            val steps = parseSteps(macro.stepsJson)
            if (steps.isEmpty()) return "Macro khaali hai, koi step nahi hai"
            val actions = steps.map { stepToAction(it) }
            val hasRisky = actions.any { RoutineLevel3.classify(it) == RoutineLevel3.Risk.RISKY }
            if (hasRisky && !approvedRisky) {
                Log.d(TAG, "macro ruka risky step id=$macroId")
                return "Macro ruki hai: is mein risky step hai, pehle approve karo"
            }
            var ran = 0
            for (action in actions) {
                if (RoutineLevel3.execute(context, action)) ran++
            }
            dao.update(macro.copy(lastUsed = System.currentTimeMillis()))
            LearningLog.logSignal(
                context, "macro_run", macro.name,
                "Macro chali: $ran/${actions.size} steps hue", "Macro chalayi"
            )
            Log.d(TAG, "macro run done id=$macroId steps=$ran/${actions.size}")
            "Macro chal gayi: $ran/${actions.size} steps hue"
        } catch (e: Exception) {
            Log.e(TAG, "macro run nahi hui: ${e.message}")
            "Macro nahi chal saki"
        }
    }

    /** Step se action string banao (RoutineLevel3 ki zubaan). */
    fun stepToAction(step: MacroStep): String {
        return when (step.kind) {
            "open" -> "open:${step.target}"
            "alarm" -> "alarm:${step.target}"
            "mode" -> "mode:${step.target}"
            "call" -> "call:${step.target}"
            "sms" -> "sms:${step.target}:${step.text}"
            "message" -> "message:${step.target}:${step.text}"
            else -> "unknown:${step.target}"
        }
    }

    /** Steps JSON se list banao (ghalat JSON ho to khaali list). */
    fun parseSteps(json: String): List<MacroStep> {
        return try {
            if (json.isBlank()) return emptyList()
            val arr = JSONArray(json)
            val out = mutableListOf<MacroStep>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    MacroStep(
                        kind = o.optString("kind"),
                        target = o.optString("target"),
                        text = o.optString("text")
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Steps list se JSON banao. */
    fun stepsToJson(steps: List<MacroStep>): String {
        val arr = JSONArray()
        for (s in steps) {
            arr.put(
                JSONObject().apply {
                    put("kind", s.kind)
                    put("target", s.target)
                    put("text", s.text)
                }
            )
        }
        return arr.toString()
    }
}
