package com.raees.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Step 9 (v0.1.9, Full Plan feature 39, calls research 10.4):
 * Call Agent live router.
 *
 * Step 3 mein CallAgent sirf prototype tha: overlay se Approve par
 * shuru hota tha. Step 9 mein live hai: incoming call aaye to ye
 * router faisla karta hai ke Raees jawab de ya nahi.
 *
 * Faisla (is tartib se):
 * 1. Live switch OFF ho to kuch nahi (default OFF, user khud on kare).
 * 2. Caller trusted circle (allowlist) mein na ho to kuch nahi —
 *    overlay bhi nahi dikhta, call aam tareeqe se bajti rehti hai.
 * 3. Allowlist mein ho to overlay dikhta hai (live auto-start ke
 *    sath, 5 second ki mohlat ke baad agent khud jawab deta hai).
 *
 * Caller ko pehli line mein batana lazmi hai ke ye AI assistant bol
 * raha hai (greeting, R.string.call_greeting — CallAgent.start mein
 * bolta hai). Call ki audio/video kabhi save nahi hoti, sirf
 * metadata aur transcript text overlay par dikhta hai.
 *
 * Asal rasta: MainActivity mein CallDetector listener ki
 * onIncomingCall se aata hai. Test rasta: TestHookReceiver
 * cmd=callagent action=incoming bhi yahin aata hai, aur cmd=call
 * state=ringing bhi (listener ke zariye). Dono raste aik hi faisla
 * chalate hain, is liye emulator test asal wiring ko prove karta hai.
 *
 * Limit (imaandari se): ye router tabhi chalta hai jab Raees ka
 * process zinda ho (MainActivity ya VoiceService foreground). Phone
 * restart ke baad process band ho to live answer nahi hoga, jab tak
 * Raees dobara na khule — BootReceiver is ko future step mein
 * dobara shuru karega.
 */
object CallAgentLive {

    private const val TAG = "RaeesCallLive"

    /**
     * Incoming call par faisla karo. Allowlist check Room se hoti
     * hai, is liye background thread par; overlay main thread par
     * khulta hai (CallOverlayService.start ko main thread chahiye).
     */
    fun onIncomingCall(context: Context, number: String, name: String?) {
        val appContext = context.applicationContext
        if (!SettingsStore.isCallAgentLive(appContext)) {
            Log.d(TAG, "live off, overlay nahi")
            return
        }
        Thread {
            val level = try {
                TrustedCircle.levelFor(appContext, name.orEmpty(), number)
            } catch (e: Exception) {
                Log.d(TAG, "allowlist check failed: ${e.message}")
                null
            }
            if (level == null) {
                Log.d(TAG, "live: allowlist mein nahi, overlay nahi")
                return@Thread
            }
            Log.d(TAG, "live: allowlisted level=$level, overlay dikhaya")
            Handler(Looper.getMainLooper()).post {
                val shown = CallOverlayService.start(
                    appContext,
                    name?.takeIf { it.isNotBlank() }
                        ?: CallDetector.lookupContactName(appContext, number)
                        ?: appContext.getString(R.string.call_unknown),
                    number,
                    true
                )
                if (!shown) {
                    Log.d(TAG, "live: overlay permission nahi, agent start nahi hua")
                }
            }
        }.start()
    }
}
