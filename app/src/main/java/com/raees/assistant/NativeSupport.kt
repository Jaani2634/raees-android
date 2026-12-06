package com.raees.assistant

import android.os.Build
import android.util.Log

/**
 * Native libs guard (v0.1.9 Step 1 fix round 6).
 *
 * APK mein native .so sirf arm64-v8a + armeabi-v7a hain (x86_64 zero —
 * run #98 APK verify: 27 .so, 20 arm64 + 7 armeabi-v7a, libvosk.so
 * sirf arm ke liye). x86_64 emulator par ARM libs Houdini translation
 * se load ho kar SIGILL (signal 4, Illegal instruction) se marti hain:
 * run #98 mein Vosk startListening ke 0.3s baad main thread par SIGILL,
 * do dafa wahi rip — signal hai, Java catch (Throwable) is ko kabhi
 * pakar nahi sakta. Is liye native rasta (Vosk / Sherpa / ONNX /
 * llama / openWakeWord) sirf tab chalao jab device ka ABI bundled
 * libs se mile.
 *
 * Asal phone (Junaid ka OPPO A3x 4G, Snapdragon 6s Gen 1, arm64) par
 * SUPPORTED_ABIS mein arm64-v8a hai, wahan sab wese hi chalega —
 * ye guard us raste ko kabhi nahi rokta.
 *
 * Fix round 7 (6 Dec 2026): `.any {}` GALAT tha — Houdini wale
 * x86_64 emulator (sdk_gphone64_x86_64) par SUPPORTED_ABIS mein ARM
 * ABIs bhi listed hain, is liye `.any { arm64-v8a || armeabi-v7a }`
 * emulator par TRUE de deta tha, guard kabhi fire nahi hua aur Vosk
 * ka ARM .so Houdini se load ho kar SIGILL se mara (run #101:
 * `usable=true`, skip log 0 dafa). Ab sirf PRIMARY ABI (list ki
 * pehli entry, yaani asal CPU) check hoti hai: x86_64 emulator par
 * primary ABI `x86_64` hai, is liye guard wahan fire hoga; asal ARM
 * phone par primary ABI `arm64-v8a` hai, wahan rasta wesa hi chalega.
 */
object NativeSupport {

    /**
     * Primary ABI — device ka asal CPU ABI (SUPPORTED_ABIS ki pehli
     * entry). Houdini/ARM-translation wale x86_64 emulator par list
     * mein ARM ABIs bhi hoti hain, lekin pehli entry hamesha asal
     * CPU ki hoti hai, is liye yehi check sahi hai.
     */
    val primaryAbi: String
        get() = Build.SUPPORTED_ABIS.firstOrNull() ?: Build.CPU_ABI

    /** Device par bundled native libs (arm) chal sakti hain ya nahi. */
    val isNativeSupported: Boolean
        get() = primaryAbi == "arm64-v8a" || primaryAbi == "armeabi-v7a"

    /** x86 / x86_64 emulator ya device — native Vosk/Sherpa/ONNX/llama band. */
    val isX86: Boolean
        get() = !isNativeSupported

    init {
        // Startup par poori ABI list log karo, taake agli check mein
        // dikhe ke device kya report karta hai (tag RaeesStartup
        // emulator-test.sh ke crash-check grep mein hai).
        Log.d(
            "RaeesStartup",
            "NativeSupport: SUPPORTED_ABIS=" + Build.SUPPORTED_ABIS.contentToString() +
                " primaryAbi=" + primaryAbi +
                " isNativeSupported=" + isNativeSupported
        )
    }
}
