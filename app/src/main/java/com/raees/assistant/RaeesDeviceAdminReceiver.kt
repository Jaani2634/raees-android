package com.raees.assistant

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Device admin receiver: sirf screen lock ke liye.
 * Koi data wipe nahi karta, koi password set nahi karta, sirf lockNow()
 * ke liye admin chahiye hota hai. User kabhi bhi Settings se admin
 * hata sakta hai.
 */
class RaeesDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        SecurityManager.log(context, "owner", "device_admin", "Device admin on hua", true)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        SecurityManager.log(context, "owner", "device_admin", "Device admin off hua", true)
    }

    /**
     * Device lock par ghalat password/PIN: intruder capture try hota hai.
     * Background se camera kabhi kabhi system block kar deta hai, tab
     * sirf record aur notification banta hai, photo nahi. Ye limit
     * README me saaf likhi hai.
     */
    override fun onPasswordFailed(context: Context, intent: Intent) {
        super.onPasswordFailed(context, intent)
        SecurityManager.log(context, "stranger", "device_lock_fail", "Ghalat device PIN/password", false)
        IntruderEngine.onFailedAttempt(context, "device_lock")
    }
}
