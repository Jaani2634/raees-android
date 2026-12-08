package com.raees.assistant

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Step 13 (v0.1.9, merged plan Section 2 H.44, test 89): privacy.
 *
 * Kya phone par hai aur kya server par jata hai, saaf dikhe:
 * - Phone par: voiceprint, per-user memory file, earning log,
 *   checkpoints, routines, adapter file. Ye sab sirf is phone
 *   par rehte hain, server par nahi jate.
 * - Server par: sirf wohi jata hai jis ki ijazat ho (ServerSync,
 *   default off). Ijazat na ho to server par kuch nahi jata.
 * - Data download: user ka apna data aik text file mein export
 *   hota hai (earnings + per-user memory + settings ki list).
 * - Data delete: pehle darkhwast (72 ghante grace), phir delete.
 *   Crypto-shredding ka matlab hai: pehle key khatam (PerUserMemory
 *   logout se passphrase bhul jati hai, SQLCipher file bina key ke
 *   khul nahi sakti), phir files delete. Delete ke baad data
 *   wapas nahi aata, is liye grace period mein cancel ho sakta hai.
 *
 * Log markers: "privacy export done", "privacy delete requested",
 * "privacy delete done shredded", "privacy delete cancelled".
 */
object PrivacyManager {

    private const val TAG = "RaeesPrivacy"
    private const val PREFS = "raees_privacy"
    private const val KEY_DELETE_REQUESTED = "delete_requested_at"

    /** 72 ghante grace, millisecond mein. */
    const val GRACE_MILLIS = 72L * 60L * 60L * 1000L

    /** Phone par kya hai (kabhi server par nahi jata). */
    fun onDeviceItems(context: Context, userId: String): List<String> {
        val items = mutableListOf<String>()
        items.add("Voiceprint (agar banaya ho) - sirf phone par, encrypted")
        items.add("Per-user memory file: " + PerUserMemory.fileNameFor(userId))
        items.add("Earning log: " + EarningLog.fileNameFor(userId))
        items.add("Checkpoints aur routines - sirf phone par")
        items.add("Adapter file: " + UserAdapterManager.adapterFileNameFor(userId))
        val voiceFile = VoiceprintManager.voiceprintFile(context, userId)
        if (voiceFile.exists()) items.add("Voiceprint file maujood hai")
        return items
    }

    /** Server par kya jata hai (sirf ijazat se, default off). */
    fun serverItems(context: Context): List<String> {
        return if (ServerSync.isAllowed(context)) {
            listOf(
                "Sync ijazat ON hai: sirf aap ki rows jati hain (row isolation)",
                "Server: " + (TokenStore.getServer(context).ifBlank { "koi server nahi" })
            )
        } else {
            listOf("Sync ijazat OFF hai: server par kuch nahi jata")
        }
    }

    /** Pure function: grace mein kitne ghante baqi hain. */
    fun graceRemainingHours(requestedAtMillis: Long, nowMillis: Long): Long {
        val left = requestedAtMillis + GRACE_MILLIS - nowMillis
        return if (left <= 0) 0 else left / 3600000L
    }

    /** Delete ki darkhwast karo: 72 ghante grace shuru. */
    fun requestDelete(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_DELETE_REQUESTED, System.currentTimeMillis()).apply()
            Log.d(TAG, "privacy delete requested grace=72h")
            true
        } catch (e: Exception) {
            Log.e(TAG, "privacy delete request nahi hui: ${e.message}")
            false
        }
    }

    /**
     * Backup se delete ki darkhwast wapas lao (Step 14). Sirf tab
     * jab grace abhi baqi ho (72 ghante ke andar) — purani darkhwast
     * (grace khatam) wapas nahi aati, warna delete fori ho jata.
     */
    fun restoreDeleteRequest(context: Context, requestedAtMillis: Long): Boolean {
        return try {
            if (requestedAtMillis <= 0L) return false
            if (graceRemainingHours(requestedAtMillis, System.currentTimeMillis()) <= 0L) {
                Log.d(TAG, "privacy delete restore nahi hua, grace khatam hai")
                return false
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_DELETE_REQUESTED, requestedAtMillis).apply()
            Log.d(TAG, "privacy delete restored graceLeft=${graceLeftHours(context)}h")
            true
        } catch (e: Exception) {
            Log.e(TAG, "privacy delete restore nahi hua: ${e.message}")
            false
        }
    }

    /** Delete ki darkhwast kab ki gayi thi (millis), na ho to null. */
    fun deleteRequestedAt(context: Context): Long? {
        return try {
            val at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_DELETE_REQUESTED, 0L)
            if (at <= 0L) null else at
        } catch (e: Exception) {
            null
        }
    }

    /** Grace khatam hui ya nahi (delete ab ho sakta hai ya nahi). */
    fun graceOver(context: Context): Boolean {
        val at = deleteRequestedAt(context) ?: return false
        return System.currentTimeMillis() >= at + GRACE_MILLIS
    }

    /** Grace mein kitne ghante baqi hain (darkhwast na ho to -1). */
    fun graceLeftHours(context: Context): Long {
        val at = deleteRequestedAt(context) ?: return -1
        return graceRemainingHours(at, System.currentTimeMillis())
    }

    /** Delete ki darkhwast cancel karo (grace period mein). */
    fun cancelDelete(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_DELETE_REQUESTED).apply()
            Log.d(TAG, "privacy delete cancelled")
            true
        } catch (e: Exception) {
            Log.e(TAG, "privacy delete cancel nahi hua: ${e.message}")
            false
        }
    }

    /**
     * User ka apna data export karo: earnings + per-user memory +
     * settings ki list, aik text file mein. File ka rasta do,
     * na ho to null.
     */
    fun downloadData(context: Context, userId: String): File? {
        return try {
            val out = File(context.filesDir, "raees-data-export_$userId.txt")
            val sb = StringBuilder()
            sb.append("Raees data export - user: ").append(userId).append("\n")
            sb.append("--- Earning log ---\n")
            val all = EarningLog.entries(context, userId)
            if (all.isEmpty()) {
                sb.append("Koi earning record nahi hai.\n")
            } else {
                for (entry in all) {
                    sb.append(entry.day).append("|").append(entry.amountPaise)
                        .append("|").append(entry.source)
                        .append("|").append(entry.note).append("\n")
                }
            }
            sb.append("--- Per-user memory ---\n")
            val memories = PerUserMemory.listKind(context, userId, "short") +
                PerUserMemory.listKind(context, userId, "long")
            if (memories.isEmpty()) {
                sb.append("Koi memory record nahi hai.\n")
            } else {
                for (row in memories) {
                    sb.append(row.kind).append("|").append(row.memKey)
                        .append("|").append(row.value).append("\n")
                }
            }
            sb.append("--- Settings ---\n")
            sb.append("Sync ijazat: ").append(ServerSync.isAllowed(context)).append("\n")
            sb.append("Persona: ").append(PersonaManager.current(context).id).append("\n")
            sb.append("Community routines: ").append(CommunityRoutines.isEnabled(context)).append("\n")
            out.writeText(sb.toString())
            Log.d(TAG, "privacy export done path=${out.name}")
            out
        } catch (e: Exception) {
            Log.e(TAG, "privacy export nahi hua: ${e.message}")
            null
        }
    }

    /**
     * Asal delete: sirf tab jab darkhwast ho aur grace khatam ho.
     * Pehle key khatam (crypto-shredding: PerUserMemory logout se
     * passphrase bhul jati hai), phir files delete. Wapas nahi aata.
     */
    fun deleteNow(context: Context, userId: String): Boolean {
        if (!graceOver(context)) {
            Log.d(TAG, "privacy delete nahi hua, grace baqi hai")
            return false
        }
        return try {
            PerUserMemory.logout(context, userId)
            VoiceprintManager.delete(context, userId)
            UserAdapterManager.deleteAdapter(context, userId)
            EarningLog.earningFile(context, userId).delete()
            PerUserMemory.dbFile(context, userId).delete()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_DELETE_REQUESTED).apply()
            Log.d(TAG, "privacy delete done shredded=true")
            true
        } catch (e: Exception) {
            Log.e(TAG, "privacy delete nahi hua: ${e.message}")
            false
        }
    }
}
