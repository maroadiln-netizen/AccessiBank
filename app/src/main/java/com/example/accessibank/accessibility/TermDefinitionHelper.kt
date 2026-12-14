package com.example.accessibank.accessibility

import android.app.Activity
import android.view.LayoutInflater
import android.widget.Button
import android.widget.TextView
import com.example.accessibank.R
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * T8 - Inline glossary for banking terms.
 */
object TermDefinitionHelper {

    data class TermDefinition(
        val title: String,
        val description: String
    )

    fun showDefinition(
        activity: Activity,
        definition: TermDefinition,
        voiceFeedback: VoiceFeedbackHelper,
        hapticFeedback: HapticFeedbackHelper
    ) {
        val dialog = BottomSheetDialog(activity)
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_context_help, null)
        view.findViewById<TextView>(R.id.tvHelpTitle).text = definition.title
        view.findViewById<TextView>(R.id.tvHelpBody).text = definition.description
        view.findViewById<Button>(R.id.btnHelpClose).setOnClickListener {
            dialog.dismiss()
        }
        dialog.setContentView(view)
        dialog.setOnShowListener {
            voiceFeedback.speak(definition.description, checkSettings = true)
            hapticFeedback.vibrateButtonPress()
        }
        dialog.show()
    }
}

