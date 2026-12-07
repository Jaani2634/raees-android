plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

android {
    namespace = "com.raees.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.raees.assistant"
        minSdk = 29
        targetSdk = 35
        versionCode = 12
        versionName = "0.3.9"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // v0.1.7: Sherpa-ONNX native libs sirf phone ABIs ke liye.
        // x86/x86_64 emulator ke liye nahi, APK 80 MB halka rehta hai.
        // Emulator test me Piper engine load nahi hoga, fallback system TTS.
        ndk {
            abiFilters.add("arm64-v8a")
            abiFilters.add("armeabi-v7a")
        }
    }

    // v0.1.7: bade bundled files compress nahi hote (pehle se compressed
    // hain ya raw chahiye). Is se build tez aur AssetManager access seedha.
    aaptOptions {
        noCompress("gguf", "onnx", "zip")
    }

    // v0.1.8 fix round 1: libonnxruntime.so duplicate ka hal.
    // Sherpa-onnx 1.13.3 apna libonnxruntime.so (1.24.3) bundle karta hai,
    // aur openWakeWord 0.1.4 transitively onnxruntime-android 1.18.0 lata
    // hai — MergeNativeLibs par dono takra gaye the (Build #158 / #66).
    // Neeche explicit onnxruntime-android 1.24.3 dependency se Gradle
    // transitive 1.18.0 ko upgrade karta hai, taake dono .so copies aik
    // hi version (1.24.3) ki hon; phir pickFirst chahe koi bhi copy
    // jeete, Sherpa (Piper TTS/VAD) aur openWakeWord dono ko 1.24.3
    // milta hai. pickFirst ke baghair build fail hoti hai.
    packaging {
        jniLibs {
            pickFirsts += "lib/arm64-v8a/libonnxruntime.so"
            pickFirsts += "lib/armeabi-v7a/libonnxruntime.so"
            pickFirsts += "lib/x86/libonnxruntime.so"
            pickFirsts += "lib/x86_64/libonnxruntime.so"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // Jetpack Compose Canvas HUD (RaeesComposeCanvas, ComposeHudActivity).
    // Kotlin 1.9.24 ke sath compiler 1.5.14 aur BOM 2024.06.00 match karte hain.
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    // v0.1.7 fix round 2: homepage paged app grid (ViewPager2, swipe
    // pages + transitions). RecyclerView is se transitive aata hai.
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Vosk offline speech recognition (model download hota hai, APK me bundle nahi).
    implementation("com.alphacephei:vosk-android:0.3.47")
    // Offline LLM: llama.cpp Android (Qwen2.5-1.5B Q4 GGUF, model alag se download hota hai).
    implementation("net.ladenthin:llama-android:6.0.0")
    // v0.1.7 Piper offline TTS: Sherpa-ONNX 1.13.3 (Apache 2.0),
    // prebuilt AAR app/libs me hai (Maven Central par nahi milta).
    // License: k2-fsa/sherpa-onnx, Apache 2.0.
    implementation(files("libs/sherpa-onnx-1.13.3.aar"))
    // v0.1.8 fix round 1: onnxruntime-android 1.24.3 EXPLICIT.
    // Sherpa-onnx 1.13.3 Android ke liye onnxruntime 1.24.3 bundle
    // karta hai (changelog #3494; AAR ke .so me VERS_1.24.3 bhi
    // verify hua). openWakeWord 0.1.4 transitively 1.18.0 lata hai.
    // Ye explicit line Gradle ko 1.18.0 se 1.24.3 par upgrade karwati
    // hai, taake sherpa aur onnxruntime-android dono aik hi native
    // version istemal karein. Step 3 ka EmbeddingHelper (MiniLM)
    // bhi isi Java API (ai.onnxruntime) se chalega, is liye ye
    // dependency hatao nahi — sirf version align kiya hai.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.3")
    // On-device memory (Room) aur raat ka summary job (WorkManager).
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    // Step 10 (v0.1.9): SQLCipher (Apache 2.0, Maven Central) — har
    // user ki alag encrypted memory file (PerUserMemory). Key
    // Keystore mein hai, code mein hardcode nahi. abiFilters
    // (arm64-v8a + armeabi-v7a) x86_64 .so ko pehle se filter karte
    // hain, is liye APK check mein zero x86_64 .so rahega.
    implementation("net.zetetic:android-database-sqlcipher:4.5.4")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    // Fingerprint confirmation (BiometricPrompt) sensitive kaam se pehle.
    implementation("androidx.biometric:biometric:1.1.0")
    // v0.1.8 Stage 2: openWakeWord (Apache 2.0, Maven Central) — custom
    // "Raees" wake word, on-device. Model files (raees.onnx +
    // melspectrogram.onnx + embedding_model.onnx) Colab se train hokar
    // aayengi; jab tak nahi, Vosk keyword mode fallback chalta hai.
    // Note: ye lib transitively onnxruntime-android lata hai — version
    // upar explicit 1.24.3 line se align hoti hai (fix round 1).
    implementation("xyz.rementia:openwakeword:0.1.4")
    // v0.1.8 Stage 2: coroutines (Flow collect, wake word engine).
    // Version Room 2.6.1 / WorkManager 2.9.0 ke sath match karta hai.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    // v0.1.8 Stage 2 Step 6: Play Services SMS User Consent API
    // (OTP parhna, bina SMS permission ke). Api real AAR
    // (play-services-auth-api-phone 18.0.2) se javap se verify ki:
    // SmsRetriever.getClient(Activity/Context),
    // startSmsUserConsent(String?), SMS_RETRIEVED_ACTION,
    // EXTRA_STATUS, EXTRA_CONSENT_INTENT, EXTRA_SMS_MESSAGE.
    implementation("com.google.android.gms:play-services-auth-api-phone:18.0.2")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
