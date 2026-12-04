package com.raees.assistant

import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Stage 2 (v0.1.8) Approval interrupt: risky kaam se pehle ruko, confirm
 * karo. Plan feature 10 (LangGraph approval interrupt jesa).
 *
 * Flow: pehle sensitive confirm (fingerprint, na ho to PIN, dono na hon
 * to seedha decision dialog), phir decision dialog: Approve, Edit ya
 * Reject. Approve par hi kaam hota hai, Reject par kuch nahi hota.
 *
 * Biometric data kabhi app ke paas nahi aata, match Android system ke
 * andar hota hai (BiometricAuth). PIN SHA-256 hash + salt se check hota
 * hai (SecurityManager).
 */
object ApprovalManager {

    data class Request(
        val title: String,
        val summary: String,
        /** Edit karne laiq text ho to Edit button dikhta hai. */
        val editableText: String? = null,
        val requiresBiometric: Boolean = true,
        val onApprove: (String) -> Unit,
        val onReject: () -> Unit = {}
    )

    /** Approval mango. Har rasta (approve/edit/reject) aik dafa chalta hai. */
    fun request(activity: FragmentActivity, request: Request) {
        if (request.requiresBiometric && BiometricAuth.canUseBiometrics(activity)) {
            BiometricAuth.authenticate(
                activity,
                request.title,
                onSuccess = {
                    SecurityManager.markVerified(activity)
                    showDecisionDialog(activity, request)
                },
                onFallbackPin = { showPinDialog(activity, request) },
                onFailed = { msg ->
                    Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                    request.onReject()
                }
            )
        } else if (request.requiresBiometric && SecurityManager.hasPin(activity)) {
            showPinDialog(activity, request)
        } else {
            showDecisionDialog(activity, request)
        }
    }

    private fun showPinDialog(activity: FragmentActivity, request: Request) {
        if (!SecurityManager.hasPin(activity)) {
            Toast.makeText(
                activity,
                "PIN set nahi hai, pehle settings se PIN set karein",
                Toast.LENGTH_LONG
            ).show()
            showDecisionDialog(activity, request)
            return
        }
        val pinInput = EditText(activity).apply {
            hint = "PIN likhein"
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(ContextCompat.getColor(activity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(activity, R.color.jarvis_text_dim))
        }
        DialogHelper.builder(activity)
            .setTitle("PIN se confirm karein")
            .setView(pinInput)
            .setPositiveButton("Confirm karein") { _, _ ->
                if (SecurityManager.checkPin(activity, pinInput.text.toString())) {
                    SecurityManager.markVerified(activity)
                    showDecisionDialog(activity, request)
                } else {
                    Toast.makeText(activity, "Ghalat PIN", Toast.LENGTH_SHORT).show()
                    request.onReject()
                }
            }
            .setNegativeButton("Radd karein") { _, _ -> request.onReject() }
            .show()
    }

    private fun showDecisionDialog(activity: FragmentActivity, request: Request) {
        val builder = DialogHelper.builder(activity)
            .setTitle(request.title)
            .setMessage(request.summary)
            .setPositiveButton("Approve") { _, _ ->
                request.onApprove(request.editableText.orEmpty())
            }
            .setNegativeButton("Reject") { _, _ -> request.onReject() }
        if (request.editableText != null) {
            builder.setNeutralButton("Edit") { _, _ -> showEditDialog(activity, request) }
        }
        builder.show()
    }

    private fun showEditDialog(activity: FragmentActivity, request: Request) {
        val input = EditText(activity).apply {
            setText(request.editableText)
            hint = "Badal kar likhein"
            setTextColor(ContextCompat.getColor(activity, R.color.jarvis_text))
            setHintTextColor(ContextCompat.getColor(activity, R.color.jarvis_text_dim))
        }
        DialogHelper.builder(activity)
            .setTitle("Edit karein")
            .setView(input)
            .setPositiveButton("Approve") { _, _ ->
                request.onApprove(input.text.toString())
            }
            .setNegativeButton("Radd karein") { _, _ -> request.onReject() }
            .show()
    }
}
