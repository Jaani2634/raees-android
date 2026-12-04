package com.raees.assistant

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Screen lock: DevicePolicyManager se screen lock karta hai.
 *
 * Device admin permission user khud deta hai (system ki screen se),
 * app khud ko admin nahi bana sakti. Admin on ho to lockNow() screen
 * foran lock kar deta hai.
 *
 * IMPORTANT: Unlock nahi kar sakta. Android secure lock ko bypass
 * karne nahi deta, koi app PIN/pattern/fingerprint lock ko khud nahi
 * khol sakti. Sirf lock karna mumkin hai.
 *
 * Lock screen par Raees dikhana: MainActivity setShowWhenLocked aur
 * setTurnScreenOn se lock screen par khulti hai, jab proactive ya
 * routine use khole. Ye lock kholna nahi hai, sirf lock screen par
 * dikhna hai.
 */
object ScreenLockHelper {

    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, RaeesDeviceAdminReceiver::class.java)

    fun isAdmin(context: Context): Boolean {
        return try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            dpm.isAdminActive(adminComponent(context))
        } catch (e: Exception) {
            false
        }
    }

    fun enableAdminIntent(context: Context): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Raees ko screen lock karne ke liye device admin chahiye. Unlock kabhi nahi karega."
            )
        }
    }

    fun lock(context: Context, narrator: TaskNarrator) {
        narrator.started("Screen lock kar raha hun")
        // v0.1.7: pehle Accessibility se lock (device admin nahi chahiye),
        // na ho to device admin fallback.
        if (RaeesAccessibilityService.lockScreen()) {
            narrator.finished("Screen lock kar di")
            SecurityManager.log(context, "owner", "screen_lock", "Screen lock ki", true)
            return
        }
        if (!isAdmin(context)) {
            narrator.failed("Device admin on nahi hai, pehle settings se on karein")
            return
        }
        try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            dpm.lockNow()
            narrator.finished("Screen lock kar di")
            SecurityManager.log(context, "owner", "screen_lock", "Screen lock ki", true)
        } catch (e: Exception) {
            narrator.failed("Screen lock nahi ho saka")
        }
    }

    /** Activity ko lock screen par dikhane ke liye. */
    fun showOnLockScreen(activity: android.app.Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(true)
            activity.setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            activity.window.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }
}
