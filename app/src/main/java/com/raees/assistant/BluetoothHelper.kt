package com.raees.assistant

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Bluetooth: pehle se paired speaker ya device se connect.
 *
 * Naya pair karna user khud karta hai (Bluetooth settings se), Raees
 * pairing nahi karta. Connect best-effort hai: Android ka public API
 * A2DP connect nahi deta, is liye pehle setActiveDevice try hota hai
 * (API 30+), phir hidden connect method reflection se try hota hai.
 * Kuch phones par system khud connect kar deta hai, kuch par nahi.
 * Is liye Raees hamesha saaf batata hai ke connect hua ya nahi, aur
 * Bluetooth settings kholne ka rasta bhi deta hai.
 *
 * Android 12+ par BLUETOOTH_CONNECT runtime permission chahiye.
 */
object BluetoothHelper {

    fun hasBluetoothPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun pairedDevices(context: Context): List<BluetoothDevice> {
        if (!hasBluetoothPermission(context)) return emptyList()
        return try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = manager?.adapter
            adapter?.bondedDevices?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun listPaired(context: Context, narrator: TaskNarrator) {
        narrator.started("Paired Bluetooth devices dekh raha hun")
        val devices = pairedDevices(context)
        if (devices.isEmpty()) {
            narrator.finished("Koi paired Bluetooth device nahi mila, ya permission nahi hai")
            return
        }
        val names = devices.mapNotNull { it.name ?: it.address }.joinToString(", ")
        narrator.finished("Paired devices: $names")
    }

    fun connectToPaired(context: Context, name: String, narrator: TaskNarrator) {
        val target = name.trim()
        if (target.isBlank()) {
            listPaired(context, narrator)
            return
        }
        narrator.started("Bluetooth se connect kar raha hun: $target")
        val devices = pairedDevices(context)
        val device = devices.firstOrNull {
            (it.name ?: "").lowercase().contains(target.lowercase())
        }
        if (device == null) {
            narrator.failed("$target naam ka paired device nahi mila, pehle pair karein")
            return
        }
        narrator.progress("Device mil gaya, audio connect kar raha hun")
        connectA2dp(context, device, narrator)
    }

    private fun connectA2dp(context: Context, device: BluetoothDevice, narrator: TaskNarrator) {
        try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = manager?.adapter
            if (adapter == null) {
                narrator.failed("Is phone me Bluetooth nahi hai")
                return
            }
            val listener = object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                    val a2dp = proxy as? android.bluetooth.BluetoothA2dp
                    var done = false
                    if (a2dp != null) {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                try {
                                    // setActiveDevice API 29-30 me public tha, API 31+
                                    // me public API se hata diya gaya, is liye
                                    // reflection se call karte hain (connect ki tarah).
                                    val setActive = a2dp.javaClass.getMethod(
                                        "setActiveDevice", BluetoothDevice::class.java
                                    )
                                    done = setActive.invoke(a2dp, device) as? Boolean ?: false
                                } catch (e: Exception) {
                                }
                            }
                        } catch (e: Exception) {
                        }
                        if (!done) {
                            try {
                                val connect = a2dp.javaClass.getMethod("connect", BluetoothDevice::class.java)
                                done = connect.invoke(a2dp, device) as? Boolean ?: false
                            } catch (e: Exception) {
                            }
                        }
                    }
                    if (done) {
                        narrator.finished("Bluetooth connect ho gaya: ${device.name ?: device.address}")
                    } else {
                        narrator.failed("Bluetooth connect nahi ho saka, Bluetooth settings se connect karein")
                    }
                    try {
                        adapter.closeProfileProxy(BluetoothProfile.A2DP, proxy)
                    } catch (e: Exception) {
                    }
                }

                override fun onServiceDisconnected(profile: Int) {}
            }
            val ok = adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)
            if (!ok) {
                narrator.failed("Bluetooth service nahi mil saki")
            }
        } catch (e: Exception) {
            narrator.failed("Bluetooth connect nahi ho saka")
        }
    }
}
