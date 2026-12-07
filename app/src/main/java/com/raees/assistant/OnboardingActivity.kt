package com.raees.assistant

import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Raees v7 onboarding: first-run setup after install.
 *
 * Step 1: speech language (Urdu, English, Spanish, Punjabi, Saraiki).
 *   App UI stays English, speech uses this language.
 * Step 2: male/female voice + assistant name (optional).
 *   Only the assistant name changes. "By Junaid Nazeer" is locked and
 *   always stays the same, it is shown on this screen and never editable.
 * Step 3: permissions, each with its reason in Roman Urdu. Work starts only
 *   after permissions are given. A denied permission only turns off its
 *   own feature, and the status text says clearly which feature is off.
 *
 * Finish saves everything and opens MainActivity. Onboarding can be
 * reopened from Settings any time.
 */
class OnboardingActivity : AppCompatActivity() {

    companion object {
        const val REQUEST_PERMISSIONS = 7001
    }

    private lateinit var langGroup: RadioGroup
    private lateinit var genderGroup: RadioGroup
    private lateinit var nameInput: EditText
    private lateinit var permStatus: TextView
    private lateinit var errorText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        setContentView(R.layout.activity_onboarding)

        try {
            setupOnboarding()
        } catch (e: Exception) {
            // Setup ka ek hissa phata to app na mare: seedha main screen par jao.
            Toast.makeText(this, "Setup me masla aaya, seedha main screen khol raha hoon.", Toast.LENGTH_LONG).show()
            SettingsStore.setOnboarded(this, true)
            finish()
        }
    }

    private fun setupOnboarding() {
        // Locked branding, shown exactly as it is, never editable.
        findViewById<TextView>(R.id.onboardingBrand).text = Branding.brandText(this)

        langGroup = findViewById(R.id.langGroup)
        genderGroup = findViewById(R.id.genderGroup)
        nameInput = findViewById(R.id.nameInput)
        permStatus = findViewById(R.id.permStatus)
        errorText = findViewById(R.id.onboardingError)

        // Defaults: speech Urdu (Junaid's spoken language), voice auto.
        findViewById<android.widget.RadioButton>(R.id.langUr).isChecked = true
        findViewById<android.widget.RadioButton>(R.id.genderAuto).isChecked = true
        nameInput.setText(SettingsStore.getAssistantName(this))
        refreshPermissionStatus()

        findViewById<Button>(R.id.btnPermissions).setOnClickListener {
            showPermissionReasonsThenRequest()
        }
        findViewById<Button>(R.id.btnFinish).setOnClickListener {
            finishSetup()
        }
    }

    private fun selectedSpeechLang(): String {
        return when (langGroup.checkedRadioButtonId) {
            R.id.langEn -> "en"
            R.id.langEs -> "es"
            R.id.langPa -> "pa"
            R.id.langSkr -> "skr"
            else -> "ur"
        }
    }

    private fun selectedGender(): String {
        return when (genderGroup.checkedRadioButtonId) {
            R.id.genderMale -> "male"
            R.id.genderFemale -> "female"
            else -> "auto"
        }
    }

    private fun showPermissionReasonsThenRequest() {
        val reasons = StringBuilder()
        for (item in PermissionFlow.RUNTIME_PERMISSIONS + PermissionFlow.mediaPermissionItem()) {
            reasons.append("• ${item.reason}\n")
        }
        reasons.append("\nOverlay, device admin aur install permission system settings mein alag se mangi jati hain, sirf jab aap wo feature istemal karein.")
        // Dialog ka background dark karo: theme DayNight hai aur light mode
        // mein plain dialog safed background par halka text dikhata tha,
        // jo parha nahi jata tha. Dark background par halka text aur cyan
        // buttons saaf dikhte hain.
        val dialog = DialogHelper.builder(this)
            .setTitle("Raees ko ye permissions kyun chahiye")
            .setMessage(reasons.toString())
            .setPositiveButton("Aage barhein") { _, _ ->
                PermissionFlow.requestRuntime(this, REQUEST_PERMISSIONS)
            }
            .setNegativeButton("Abhi rehne dein", null)
            .show()
        DialogHelper.darkWindow(dialog)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSIONS) return
        refreshPermissionStatus()
        val denied = PermissionFlow.missingPermissions(this)
        if (denied.isEmpty()) {
            Toast.makeText(this, "All permissions granted. Raees is ready.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(
                this,
                "${denied.size} permission(s) denied. Those features stay off until you allow them.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun refreshPermissionStatus() {
        val disabled = PermissionFlow.disabledFeatures(this)
        permStatus.text = if (disabled.isEmpty()) {
            "All permissions granted. Every feature is on."
        } else {
            "Currently off:\n" + disabled.joinToString("\n") { "• $it" } +
                "\n\nTap 'Allow permissions' to turn them on."
        }
    }

    private fun finishSetup() {
        val name = nameInput.text.toString().trim()
        val guest = findViewById<CheckBox>(R.id.guestCheck).isChecked
        // Guest mode: naam zaroori nahi, naam wali ghalti bhi nahi.
        if (!guest && name.isNotEmpty() && !SettingsStore.setAssistantName(this, name)) {
            errorText.text = "Name must be English letters only, 1 to 20 characters, and cannot contain 'Junaid'. The byline comes from config and changes only in a future update."
            return
        }
        SettingsStore.setSpeechLang(this, selectedSpeechLang())
        SettingsStore.setVoiceGender(this, selectedGender())
        val server = findViewById<EditText>(R.id.serverInput).text.toString().trim()
        if (server.isNotEmpty()) {
            TokenStore.saveServer(this, server)
        }
        // Step 6 (v0.1.9): Q3-Q5 jawab + guest mode save karo, 6 starter
        // routines banao. Background thread par, finish ke baad bhi chalega.
        val answers = OnboardingFlow.Answers(
            name = name,
            lang = selectedSpeechLang(),
            work = findViewById<EditText>(R.id.workInput).text.toString().trim(),
            morningTime = findViewById<EditText>(R.id.morningInput).text.toString().trim(),
            favouriteApps = findViewById<EditText>(R.id.appsInput).text.toString().trim(),
            guest = guest
        )
        OnboardingFlow.applyAnswers(this, answers) { made ->
            Log.d("RaeesOnboard", "finish setup done routines=$made guest=$guest")
        }
        SettingsStore.setOnboarded(this, true)
        // Sync speech choice to the server voice settings next time the
        // dashboard talks to the server; the phone uses it immediately.
        finish()
    }
}
