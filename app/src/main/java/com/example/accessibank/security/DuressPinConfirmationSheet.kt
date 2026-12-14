package com.example.accessibank.security

import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.accessibank.R
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.security.MessageDigest

/**
 * TEMP-DURESS: Lightweight PIN challenge that reuses the keypad assets so we can gate transfers.
 */
class DuressPinConfirmationSheet(
    private val parentView: View,
    private val voiceFeedback: VoiceFeedbackHelper,
    private val hapticFeedback: HapticFeedbackHelper,
    private val primaryPinHash: String,
    private val duressPinHash: String?,
    private val onResult: (Result) -> Unit
) : BottomSheetDialog(parentView.context, com.google.android.material.R.style.ThemeOverlay_MaterialComponents_BottomSheetDialog) {

    enum class Result {
        PRIMARY,
        DURESS,
        CANCELLED
    }

    private var currentPin = ""
    private val pinDots = mutableListOf<View>()
    private val tvError: TextView

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_pin_challenge, null)
        setContentView(view)
        setCancelable(false)

        val btnClose = view.findViewById<ImageView>(R.id.btnClose)
        tvError = view.findViewById(R.id.tvErrorMessage)
        pinDots.add(view.findViewById(R.id.pinDot1))
        pinDots.add(view.findViewById(R.id.pinDot2))
        pinDots.add(view.findViewById(R.id.pinDot3))
        pinDots.add(view.findViewById(R.id.pinDot4))

        val numberButtons = listOf(
            view.findViewById<Button>(R.id.btn0),
            view.findViewById<Button>(R.id.btn1),
            view.findViewById<Button>(R.id.btn2),
            view.findViewById<Button>(R.id.btn3),
            view.findViewById<Button>(R.id.btn4),
            view.findViewById<Button>(R.id.btn5),
            view.findViewById<Button>(R.id.btn6),
            view.findViewById<Button>(R.id.btn7),
            view.findViewById<Button>(R.id.btn8),
            view.findViewById<Button>(R.id.btn9)
        )

        numberButtons.forEachIndexed { index, button ->
            button?.setOnClickListener {
                val digit = if (index == 0) "0" else index.toString()
                handleDigit(digit)
            }
        }

        view.findViewById<ImageButton>(R.id.btnBackspace)?.setOnClickListener {
            if (currentPin.isNotEmpty()) {
                currentPin = currentPin.dropLast(1)
                updatePinDots()
            }
        }

        btnClose?.setOnClickListener {
            voiceFeedback.speak("PIN confirmation cancelled.", checkSettings = true)
            dismiss()
            onResult(Result.CANCELLED)
        }
    }

    override fun show() {
        super.show()
        voiceFeedback.speak("Confirm your PIN to continue.", checkSettings = true)
    }

    private fun handleDigit(digit: String) {
        if (currentPin.length >= 4) return
        currentPin += digit
        updatePinDots()

        if (currentPin.length == 4) {
            verifyPin(currentPin)
        }
    }

    private fun updatePinDots() {
        pinDots.forEachIndexed { index, view ->
            val drawable = if (index < currentPin.length) R.drawable.pin_dot_filled else R.drawable.pin_dot_empty
            view.background = ContextCompat.getDrawable(parentView.context, drawable)
        }
        tvError.visibility = View.GONE
    }

    private fun verifyPin(pin: String) {
        val hashed = hash(pin)
        when {
            hashed == primaryPinHash -> {
                hapticFeedback.vibrateSuccess()
                voiceFeedback.speak("PIN verified", checkSettings = true)
                dismiss()
                onResult(Result.PRIMARY)
            }
            duressPinHash?.isNotEmpty() == true && hashed == duressPinHash -> {
                hapticFeedback.vibrateNotification()
                voiceFeedback.speak("PIN verified", checkSettings = true)
                dismiss()
                onResult(Result.DURESS)
            }
            else -> {
                currentPin = ""
                updatePinDots()
                tvError.text = "Incorrect PIN. Try again."
                tvError.visibility = View.VISIBLE
                hapticFeedback.vibrateError()
                voiceFeedback.speak("Incorrect PIN. Try again.", checkSettings = true)
            }
        }
    }

    private fun hash(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

