package com.raees.assistant

import android.os.Build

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
 */
object NativeSupport {

    /** Device par bundled native libs (arm) chal sakti hain ya nahi. */
    val isNativeSupported: Boolean
        get() = Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" }

    /** x86 / x86_64 emulator ya device — native Vosk/Sherpa/ONNX/llama band. */
    val isX86: Boolean
        get() = !isNativeSupported
}
