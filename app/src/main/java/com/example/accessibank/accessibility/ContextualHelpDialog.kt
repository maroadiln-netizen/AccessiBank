package com.example.accessibank.accessibility

import android.app.Activity
import android.app.AlertDialog
import android.view.LayoutInflater
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import com.example.accessibank.R

/**
 * T7 - Context-sensitive help dialog.
 */
object ContextualHelpDialog { // T7/T8 shared helper

    fun show(
        activity: Activity,
        title: String,
        body: String,
        voiceFeedback: VoiceFeedbackHelper,
        hapticFeedback: HapticFeedbackHelper
    ) {
        val inflater = LayoutInflater.from(activity)
        val dialogView = inflater.inflate(R.layout.dialog_context_help, null)

        dialogView.findViewById<TextView>(R.id.tvHelpTitle).text = title
        dialogView.findViewById<TextView>(R.id.tvHelpBody).text = body

        val dialog = AlertDialog.Builder(activity)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        dialogView.findViewById<ImageView>(R.id.imgHelpIcon)?.setImageResource(R.drawable.ic_help)

        dialogView.findViewById<Button>(R.id.btnHelpClose).setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnShowListener {
            voiceFeedback.speak(body, checkSettings = true)
            hapticFeedback.vibrateSuccess()
        }

        dialog.show()
    }
}

