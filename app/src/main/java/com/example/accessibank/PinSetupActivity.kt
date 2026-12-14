package com.example.accessibank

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

class PinSetupActivity : BaseActivity() {

    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var pinDot1: View
    private lateinit var pinDot2: View
    private lateinit var pinDot3: View
    private lateinit var pinDot4: View
    private lateinit var etPinInput: EditText
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    
    private val pinDots by lazy { listOf(pinDot1, pinDot2, pinDot3, pinDot4) }
    private var currentPin = ""
    private var confirmPin = ""
    private var isConfirmMode = false
    private var isExistingUser = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pin_setup)

        // Check if this is an existing user setting up PIN
        isExistingUser = intent.getBooleanExtra("isExistingUser", false)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        // Initialize views
        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        pinDot1 = findViewById(R.id.pinDot1)
        pinDot2 = findViewById(R.id.pinDot2)
        pinDot3 = findViewById(R.id.pinDot3)
        pinDot4 = findViewById(R.id.pinDot4)
        etPinInput = findViewById(R.id.etPinInput)
        findViewById<ImageView>(R.id.ivDuressInfo)?.visibility = View.GONE // TEMP-DURESS: hide tooltip outside duress flow

        // Set up number pad
        setupNumberPad()
        
        // Update UI based on whether this is an existing user
        if (isExistingUser) {
            tvTitle.text = "Security Update"
            tvSubtitle.text = "Please set a 4-digit PIN to secure your account"
        }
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
                onNumberPressed(if (index == 0) "0" else index.toString())
            }
        }

        findViewById<ImageButton>(R.id.btnBackspace).setOnClickListener {
            onBackspacePressed()
        }
    }

    private fun onNumberPressed(number: String) {
        if (currentPin.length < 4) {
            currentPin += number
            updatePinDots()
            
            if (currentPin.length == 4) {
                // PIN complete
                if (!isConfirmMode) {
                    // First PIN entry - ask for confirmation
                    isConfirmMode = true
                    confirmPin = currentPin
                    currentPin = ""
                    tvTitle.text = "Confirm Your PIN"
                    tvSubtitle.text = "Please enter your PIN again"
                    updatePinDots()
                } else {
                    // Confirmation entry - check if they match
                    if (currentPin == confirmPin) {
                        // PINs match - save it
                        savePinToFirestore(currentPin)
                    } else {
                        // PINs don't match - reset
                        Toast.makeText(this, "PINs don't match. Please try again.", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("PINs don't match. Please try again", checkSettings = true)
                        hapticFeedback.vibrateError()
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
        tvTitle.text = "Set Your PIN"
        tvSubtitle.text = "Create a 4-digit PIN to secure your account"
        updatePinDots()
    }

    private fun savePinToFirestore(pin: String) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString()

        if (userId == null) {
            Toast.makeText(this, "Session error. Please log in again.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userRepo = FirestoreServiceLocator.userRepository
                val user = userRepo.getUserById(userId)

                if (user != null) {
                    // Hash the PIN before storing
                    val pinHash = hashPin(pin)
                    val updatedUser = user.copy(pinHash = pinHash)
                    userRepo.updateUser(userId, updatedUser)

                    withContext(Dispatchers.Main) {
                        session.setPinAuthenticated(true)
                        session.setPinSetupRequired(false)
                        Toast.makeText(this@PinSetupActivity, "PIN set successfully!", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("4-digit PIN set successfully", checkSettings = true)
                        hapticFeedback.vibrateSuccess()
                        
                        // Navigate based on whether this is an existing user or new registration
                        val nextDestination = if (isExistingUser) {
                            DuressPinSetupActivity.DEST_PIN_ENTRY
                        } else {
                            DuressPinSetupActivity.DEST_MFA
                        }
                        val duressIntent = Intent(this@PinSetupActivity, DuressPinSetupActivity::class.java).apply {
                            putExtra(DuressPinSetupActivity.EXTRA_NEXT_DESTINATION, nextDestination)
                            if (!isExistingUser) {
                                putExtra(DuressPinSetupActivity.EXTRA_FORWARD_EMAIL, intent.getStringExtra("email"))
                            }
                        }
                        startActivity(duressIntent)
                        finish()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@PinSetupActivity, "User not found", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("User not found. Please log in again", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PinSetupActivity, "Failed to save PIN: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to save PIN. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}





