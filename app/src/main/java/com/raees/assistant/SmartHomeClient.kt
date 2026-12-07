package com.raees.assistant

import android.content.Context
import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * Step 10 (v0.1.9, merged plan Section 2 G.28, test 74): smart
 * home control pattern, Home Assistant API.
 *
 * Pattern hi banega, poora smart home nahi:
 * - Home Assistant server ho to us se jor kar light, fan ya
 *   switch on/off kare (REST API: /api/states aur
 *   /api/services/homeassistant/turn_on ya turn_off).
 * - Local network par kaam kare, server ka URL aur token
 *   SettingsStore mein hain (user khud dalega).
 * - Server na ho to Raees saaf kahe ke smart home connect nahi
 *   hai, koi device invent nahi karega.
 * - Emulator test ke liye test mode hai: asal server ke baghair
 *   do fake devices (aik light, aik switch) on/off hote hain,
 *   taake pattern check ho sake.
 *
 * Had (sach): local server aksar http hota hai, manifest mein
 * cleartext band hai, is liye asal http server ke liye https ya
 * cleartext config chahiye hogi. Ye Step 14 polish ka faisla hai,
 * yahan chhupaya nahi ja raha.
 */
object SmartHomeClient {

    private const val TAG = "RaeesSmartHome"

    /** Aik smart home device: Home Assistant entity. */
    data class Device(val entityId: String, val name: String, val state: String)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private var testMode = false
    private val testStates = mutableMapOf<String, String>()

    /** Test mode on/off: emulator mein asal server ke baghair check. */
    fun setTestMode(on: Boolean, devices: List<Device> = emptyList()) {
        testMode = on
        testStates.clear()
        for (d in devices) testStates[d.entityId] = d.state
        Log.d(TAG, "smarthome test mode=$on devices=${testStates.size}")
    }

    /** Server configure hai ya nahi (URL khaali to nahi). */
    fun isConfigured(context: Context): Boolean =
        SettingsStore.getHaUrl(context).isNotBlank()

    /** Screen par dikhane wala status: server hai ya nahi. */
    fun statusText(context: Context): String {
        val url = SettingsStore.getHaUrl(context)
        return if (url.isBlank()) {
            Log.d(TAG, "smarthome no server")
            "Smart home connect nahi hai"
        } else {
            "Smart home server: $url"
        }
    }

    private fun baseUrl(context: Context): String? {
        val url = SettingsStore.getHaUrl(context).trim().trimEnd('/')
        return url.ifBlank { null }
    }

    /** Saare devices lao (state ke saath). */
    fun listDevices(context: Context, cb: (Result<List<Device>>) -> Unit) {
        if (testMode) {
            val list = testStates.map { (id, state) ->
                Device(id, id.substringAfter(".", id), state)
            }
            Log.d(TAG, "smarthome devices=${list.size} (test mode)")
            cb(Result.success(list))
            return
        }
        val base = baseUrl(context)
        if (base == null) {
            Log.d(TAG, "smarthome no server")
            cb(Result.success(emptyList()))
            return
        }
        val req = Request.Builder()
            .url("$base/api/states")
            .header("Authorization", "Bearer ${SettingsStore.getHaToken(context)}")
            .get()
            .build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "smarthome list nahi hui: ${e.message}")
                cb(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("HTTP ${it.code}")))
                        return
                    }
                    val body = it.body?.string().orEmpty()
                    val out = mutableListOf<Device>()
                    try {
                        val arr = JSONArray(body)
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val id = o.optString("entity_id")
                            if (id.isBlank()) continue
                            val name = o.optJSONObject("attributes")
                                ?.optString("friendly_name").orEmpty()
                                .ifBlank { id.substringAfter(".", id) }
                            out.add(Device(id, name, o.optString("state")))
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "smarthome parse nahi hua: ${e.message}")
                    }
                    Log.d(TAG, "smarthome devices=${out.size}")
                    cb(Result.success(out))
                }
            }
        })
    }

    /** Device on karo. */
    fun turnOn(context: Context, entityId: String, cb: (Result<Boolean>) -> Unit) =
        callService(context, entityId, "turn_on", cb)

    /** Device off karo. */
    fun turnOff(context: Context, entityId: String, cb: (Result<Boolean>) -> Unit) =
        callService(context, entityId, "turn_off", cb)

    private fun callService(
        context: Context,
        entityId: String,
        service: String,
        cb: (Result<Boolean>) -> Unit
    ) {
        if (testMode) {
            if (!testStates.containsKey(entityId)) {
                cb(Result.failure(IOException("Device nahi mila: $entityId")))
                return
            }
            testStates[entityId] = if (service == "turn_on") "on" else "off"
            Log.d(TAG, "smarthome mock $service $entityId")
            cb(Result.success(true))
            return
        }
        val base = baseUrl(context)
        if (base == null) {
            Log.d(TAG, "smarthome no server")
            cb(Result.failure(IOException("Smart home connect nahi hai")))
            return
        }
        val json = JSONObject().apply { put("entity_id", entityId) }.toString()
        val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url("$base/api/services/homeassistant/$service")
            .header("Authorization", "Bearer ${SettingsStore.getHaToken(context)}")
            .post(body)
            .build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "smarthome $service nahi hua: ${e.message}")
                cb(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val ok = it.isSuccessful
                    Log.d(TAG, "smarthome $service $entityId ok=$ok")
                    cb(Result.success(ok))
                }
            }
        })
    }
}
