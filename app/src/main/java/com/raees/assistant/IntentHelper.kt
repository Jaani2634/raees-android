package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Intent ko crash se bach kar chalao (Step 7 fix round 1, v0.1.9).
 *
 * Run #138 mein Raees pehli dafa khud crash hui: OfflineCommands
 * setAlarm ne bina guard ke ACTION_SET_ALARM par startActivity chalaya,
 * is emulator image par us ka koi handler nahi mila to
 * ActivityNotFoundException aayi aur app mar gayi (items 116 aur 123
 * FAIL). Is liye voice command path ki har startActivity yahin se
 * hoti hai: pehle resolveActivity check, phir try/catch. Handler na
 * mile ya exception aaye to false milta hai, crash kabhi nahi hota,
 * aur caller saaf Urdu jawab de sakta hai.
 */
object IntentHelper {
    private const val TAG = "RaeesIntent"

    fun safeStart(context: Context, intent: Intent): Boolean {
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                Log.d(TAG, "no handler for ${intent.action}")
                return false
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "startActivity failed: ${intent.action}", e)
            false
        }
    }
}
