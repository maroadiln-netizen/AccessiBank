package com.example.accessibank

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * TEMP-DURESS: Mirrors PinSetupActivity but writes to duressPinHash instead.
 */
class DuressPinSetupActivity : BaseActivity() {

    companion object {
        const val EXTRA_NEXT_DESTINATION = "duress_next_destination"
        const val DEST_PIN_ENTRY = "pin_entry"
        const val DEST_MFA = "mfa"
        const val DEST_DASHBOARD = "dashboard"
        const val EXTRA_FORWARD_EMAIL = "duress_forward_email"
    }

    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var pinDot1: View
    private lateinit var pinDot2: View
    private lateinit var pinDot3: View
    private lateinit var pinDot4: View
    private lateinit var etPinInput: EditText
    private lateinit var ivInfo: ImageView
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    private val pinDots by lazy { listOf(pinDot1, pinDot2, pinDot3, pinDot4) }
    private var currentPin = ""
    private var confirmPin = ""
    private var isConfirmMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pin_setup)

        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        pinDot1 = findViewById(R.id.pinDot1)
        pinDot2 = findViewById(R.id.pinDot2)
        pinDot3 = findViewById(R.id.pinDot3)
        pinDot4 = findViewById(R.id.pinDot4)
        etPinInput = findViewById(R.id.etPinInput)
        ivInfo = findViewById(R.id.ivDuressInfo)

        tvTitle.text = "Set your duress PIN"
        tvSubtitle.text = "Choose an alternate PIN you can use under duress"
        voiceFeedback.speak("Set a duress PIN. Use a different four digit code for emergencies.", checkSettings = true)

        ivInfo.visibility = View.VISIBLE
        ivInfo.setOnClickListener { showDuressTooltip() }

        setupNumberPad()
    }

    private fun setupNumberPad() {
        val numberButtons = listOf(
            findViewById<Button>(R.id.btn0),
            findViewById<Button>(R.id.btn1),
            findViewById<Button>(R.id.btn2),
            findViewById<Button>(R.id.btn3),
            findViewById<Button>(R.id.btn4),
            findViewById<Button>(R.id.btn5),
            findViewById<Button>(R.id.btn6),
            findViewById<Button>(R.id.btn7),
            findViewById<Button>(R.id.btn8),
            findViewById<Button>(R.id.btn9)
        )

        numberButtons.forEachIndexed { index, button ->
            button.setOnClickListener {
                val digit = if (index == 0) "0" else index.toString()
                onNumberPressed(digit)
            }
        }

        findViewById<ImageButton>(R.id.btnBackspace)?.setOnClickListener {
            onBackspacePressed()
        }
    }

    private fun onNumberPressed(number: String) {
        if (currentPin.length < 4) {
            currentPin += number
            updatePinDots()

            if (currentPin.length == 4) {
                if (!isConfirmMode) {
                    isConfirmMode = true
                    confirmPin = currentPin
                    currentPin = ""
                    tvSubtitle.text = "Confirm your duress PIN"
                    voiceFeedback.speak("Re enter the duress PIN to confirm.", checkSettings = true)
                    updatePinDots()
                } else {
                    if (currentPin == confirmPin) {
                        saveDuressPin(currentPin)
                    } else {
                        hapticFeedback.vibrateError()
                        Toast.makeText(this, "PINs don't match. Please try again.", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Duress PINs don't match. Please try again", checkSettings = true)
                        resetPinEntry()
                    }
                }
            }
        }
    }

    private fun onBackspacePressed() {
        if (currentPin.isNotEmpty()) {
            currentPin = currentPin.dropLast(1)
            updatePinDots()
        }
    }

    private fun updatePinDots() {
        pinDots.forEachIndexed { index, dot ->
            dot.setBackgroundResource(
                if (index < currentPin.length) R.drawable.pin_dot_filled
                else R.drawable.pin_dot_empty
            )
        }
    }

    private fun resetPinEntry() {
        currentPin = ""
        confirmPin = ""
        isConfirmMode = false
        tvSubtitle.text = "Choose an alternate PIN you can use under duress"
        voiceFeedback.speak("Choose an alternate PIN you can use under duress.", checkSettings = true)
        updatePinDots()
    }

    private fun showDuressTooltip() {
        AlertDialog.Builder(this)
            .setTitle("About the duress PIN")
            .setMessage("Enter this PIN when you are forced to unlock AccessiBank. We will quietly lock your account so no money can be sent or received, but the app will appear normal.")
            .setPositiveButton("Got it") { dialog, _ -> dialog.dismiss() }
            .show()
        voiceFeedback.speak("Duress PIN silently locks your account while appearing normal", checkSettings = true)
    }

    private fun saveDuressPin(pin: String) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString()

        if (userId == null) {
            Toast.makeText(this, "Session expired. Please log in again.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userRepo = FirestoreServiceLocator.userRepository
                val user = userRepo.getUserById(userId)

                if (user != null) {
                    val duressHash = hashPin(pin)
                    val updatedUser = user.copy(duressPinHash = duressHash)
                    userRepo.updateUser(userId, updatedUser)
                    SessionManager(this@DuressPinSetupActivity).setAccountLocked(false)
                    SessionManager(this@DuressPinSetupActivity).setDuressModeActive(false)

                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@DuressPinSetupActivity, "Duress PIN saved", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Duress PIN ready. Remember this silent code.", checkSettings = true)
                        hapticFeedback.vibrateSuccess()
                        navigateNext()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@DuressPinSetupActivity, "User not found", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DuressPinSetupActivity, "Failed to save duress PIN: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to save duress PIN. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                    resetPinEntry()
                }
            }
        }
    }

    private fun navigateNext() {
        val destination = intent.getStringExtra(EXTRA_NEXT_DESTINATION) ?: DEST_PIN_ENTRY
        when (destination) {
            DEST_MFA -> {
                val email = intent.getStringExtra(EXTRA_FORWARD_EMAIL)
                val intent = Intent(this, MfaVerificationActivity::class.java).apply {
                    putExtra("email", email)
                }
                startActivity(intent)
            }
            DEST_DASHBOARD -> {
                startActivity(Intent(this, FirestoreDashboardActivity::class.java))
            }
            else -> {
                startActivity(Intent(this, PinEntryActivity::class.java))
            }
        }
        finish()
    }

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

