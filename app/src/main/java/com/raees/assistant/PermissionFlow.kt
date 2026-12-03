package com.raees.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Raees v7 permission flow: professional app ki tarah, har permission
 * se pehle us ka reason Roman Urdu me samjhaya jata hai, phir permission
 * mangi jati hai. Permissions milne ke baad hi un se juda kaam start
 * hota hai. Jo permission na mile, us ka feature band rehta hai aur
 * user ko saaf bataya jata hai ke kyun band hai.
 *
 * Runtime permissions (ek saath mangi jati hain, har ek ka reason pehle):
 * - Mic: voice sunne ke liye. Na mile to voice band, sirf text chat.
 * - Notifications: reminders aur update alerts ke liye. Na mile to koi alert nahi.
 * - Calls (CALL_PHONE): call karne ke liye. Na mile to dialer nahi khulta.
 * - SMS: message parhne/bhejne ke liye, sirf user ke kehne par. Na mile to SMS band.
 * - Storage/Media audio: gaane chalane ke liye. Na mile to music band.
 * - Contacts: caller ka naam bolne ke liye. Na mile to sirf number dikhega.
 * - Calendar: reminders ke liye. Na mile to calendar reminders band.
 * - Camera: intruder photo aur camera copilot ke liye. Na mile to camera band.
 * - Bluetooth: paired device se jodne ke liye. Na mile to Bluetooth band.
 * - Location: WiFi aur Bluetooth scan ke liye zaroori. Na mile to wo features band.
 *
 * Special permissions (system settings se, user khud on karta hai):
 * - Overlay (draw over other apps): floating orb ke liye.
 * - Device admin: screen lock ke liye.
 * - Install unknown apps: auto-update APK install ke liye.
 * - Notification listener: notifications parhne ke liye.
 * - Accessibility: notification shade aur screen actions ke liye.
 * - Battery optimization off: background me sunna jari rakhne ke liye.
 */
object PermissionFlow {

    data class PermissionItem(
        val permission: String,
        val reason: String,
        val featureDisabled: String
    )

    val RUNTIME_PERMISSIONS: List<PermissionItem> = listOf(
        PermissionItem(
            Manifest.permission.RECORD_AUDIO,
            "Microphone aap ki awaz sunne ke liye chahiye.",
            "Voice listening is off. You can still type in chat."
        ),
        PermissionItem(
            Manifest.permission.POST_NOTIFICATIONS,
            "Notifications reminders, alerts aur update ki khabar ke liye chahiye.",
            "No reminders or update alerts will be shown."
        ),
        PermissionItem(
            Manifest.permission.CALL_PHONE,
            "Phone ki permission call karne ke liye chahiye, jab aap kahein.",
            "Calling from Raees is off. You can still dial manually."
        ),
        PermissionItem(
            Manifest.permission.READ_SMS,
            "SMS parhne ki permission aap ke messages parhne ke liye chahiye, jab aap kahein.",
            "Reading SMS is off."
        ),
        PermissionItem(
            Manifest.permission.SEND_SMS,
            "SMS bhejne ki permission sirf tab chahiye jab aap confirm karein.",
            "Sending SMS from Raees is off."
        ),
        PermissionItem(
            Manifest.permission.READ_CONTACTS,
            "Contacts caller ka naam bolne ke liye chahiye, sirf number ki bajaye.",
            "Caller names will not be spoken, only numbers will show."
        ),
        PermissionItem(
            Manifest.permission.READ_CALENDAR,
            "Calendar ki permission event reminders ke liye chahiye.",
            "Calendar reminders are off."
        ),
        PermissionItem(
            Manifest.permission.CAMERA,
            "Camera intruder ki photo aur camera sawalon ke liye chahiye.",
            "Camera features are off."
        ),
        PermissionItem(
            Manifest.permission.BLUETOOTH_CONNECT,
            "Bluetooth aap ke paired devices se jodne ke liye chahiye.",
            "Bluetooth control is off."
        ),
        PermissionItem(
            Manifest.permission.ACCESS_FINE_LOCATION,
            "Location Android par WiFi aur Bluetooth scan ke liye chahiye.",
            "WiFi and Bluetooth auto-connect are off."
        )
    )

    val MEDIA_AUDIO_PERMISSION = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun mediaPermissionItem(): PermissionItem = PermissionItem(
        MEDIA_AUDIO_PERMISSION,
        "Storage ki permission aap ke phone se gaane chalane ke liye chahiye.",
        "Music playback is off."
    )

    fun allRuntimePermissions(): Array<String> {
        val list = RUNTIME_PERMISSIONS.map { it.permission }.toMutableList()
        list.add(MEDIA_AUDIO_PERMISSION)
        return list.toTypedArray()
    }

    fun missingPermissions(context: Context): List<PermissionItem> {
        val all = RUNTIME_PERMISSIONS + mediaPermissionItem()
        return all.filter {
            ContextCompat.checkSelfPermission(context, it.permission) !=
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun disabledFeatures(context: Context): List<String> =
        missingPermissions(context).map { it.featureDisabled }

    fun hasAllRuntime(context: Context): Boolean = missingPermissions(context).isEmpty()

    fun requestRuntime(activity: Activity, requestCode: Int) {
        ActivityCompat.requestPermissions(
            activity, allRuntimePermissions(), requestCode
        )
    }

    // ---- Special permissions, system settings se on hote hain ----

    fun canDrawOverlays(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    fun overlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    fun canInstallUnknownApps(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun installUnknownAppsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    fun batteryOptimizationIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
}
