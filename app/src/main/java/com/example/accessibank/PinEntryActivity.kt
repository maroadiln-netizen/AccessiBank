package com.example.accessibank

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class PinEntryActivity : BaseActivity() {

    private lateinit var tvUserName: TextView
    private lateinit var tvError: TextView
    private lateinit var tvLogout: TextView
    private lateinit var pinDot1: View
    private lateinit var pinDot2: View
    private lateinit var pinDot3: View
    private lateinit var pinDot4: View
    private lateinit var etPinInput: EditText
    private lateinit var btnFingerprint: ImageView
    
    private val pinDots by lazy { listOf(pinDot1, pinDot2, pinDot3, pinDot4) }
    private var currentPin = ""
    private var attemptCount = 0
    private val maxAttempts = 5
    
    private lateinit var biometricPrompt: BiometricPrompt
    private lateinit var promptInfo: BiometricPrompt.PromptInfo
    private lateinit var sessionManager: SessionManager
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setContentView(R.layout.activity_pin_entry)
        } catch (e: Exception) {
            android.util.Log.e("PinEntryActivity", "Error setting content view: ${e.message}")
            e.printStackTrace()
            throw e
        }

        // Initialize views
        try {
            tvUserName = findViewById(R.id.tvUserName)
            tvError = findViewById(R.id.tvError)
            tvLogout = findViewById(R.id.tvLogout)
            pinDot1 = findViewById(R.id.pinDot1)
            pinDot2 = findViewById(R.id.pinDot2)
            pinDot3 = findViewById(R.id.pinDot3)
            pinDot4 = findViewById(R.id.pinDot4)
            etPinInput = findViewById(R.id.etPinInput)
            btnFingerprint = findViewById(R.id.btnFingerprint)
        } catch (e: Exception) {
            android.util.Log.e("PinEntryActivity", "Error initializing views: ${e.message}")
            e.printStackTrace()
            throw e
        }

        // Initialize session manager
        sessionManager = SessionManager(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        // Load user name
        loadUserName()

        // Set up biometric authentication
        setupBiometricAuthentication()

        // Set up number pad
        setupNumberPad()
        
        // Set up logout link
        tvLogout.setOnClickListener {
            logout()
        }
    }

    private fun loadUserName() {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString()

        if (userId != null) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val userRepo = FirestoreServiceLocator.userRepository
                    val user = userRepo.getUserById(userId)
                    
                    withContext(Dispatchers.Main) {
                        if (user != null) {
                            if (user.duressPinHash.isEmpty()) {
                                val intent = Intent(this@PinEntryActivity, DuressPinSetupActivity::class.java)
                                intent.putExtra(DuressPinSetupActivity.EXTRA_NEXT_DESTINATION, DuressPinSetupActivity.DEST_PIN_ENTRY)
                                startActivity(intent)
                                finish()
                                return@withContext
                            }
                            tvUserName.text = "Welcome back, ${user.name}!"
                            voiceFeedback.speak("Welcome back ${user.name}. Please enter your PIN", checkSettings = true)
                        }
                    }
                } catch (e: Exception) {
                    // Ignore error, keep default text
                }
            }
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

        findViewById<ImageView>(R.id.btnBackspace).setOnClickListener {
            onBackspacePressed()
        }

        // Set up fingerprint button
        btnFingerprint.setOnClickListener {
            showBiometricPrompt()
        }
    }
    
    private fun setupBiometricAuthentication() {
        // Check if fingerprint is enabled in settings
        val fingerprintEnabled = SettingsActivity.getFingerprintEnabled(this)
        
        if (!fingerprintEnabled) {
            // Fingerprint is disabled in settings - hide the button completely
            btnFingerprint.visibility = View.GONE
            return
        }
        
        // Fingerprint is enabled - show button and check hardware availability
        btnFingerprint.visibility = View.VISIBLE
        
        // Check if biometric authentication is available
        val biometricManager = BiometricManager.from(this)
        when (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                // Biometric is available, enable the fingerprint button
                btnFingerprint.isEnabled = true
                btnFingerprint.alpha = 1.0f
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                // No biometric hardware available - show button but disable it
                btnFingerprint.isEnabled = false
                btnFingerprint.alpha = 0.5f // Make it appear disabled
            }
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                // Biometric hardware is unavailable - show button but disable it
                btnFingerprint.isEnabled = false
                btnFingerprint.alpha = 0.5f
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                // No biometric enrolled - show button but disable it
                btnFingerprint.isEnabled = false
                btnFingerprint.alpha = 0.5f
            }
            else -> {
                // Unknown error - show button but disable it
                btnFingerprint.isEnabled = false
                btnFingerprint.alpha = 0.5f
            }
        }

        // Set up biometric prompt
        val executor = ContextCompat.getMainExecutor(this)
        biometricPrompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED -> {
                        // User canceled, do nothing
                        voiceFeedback.speak("Biometric authentication canceled", checkSettings = true)
                    }
                    BiometricPrompt.ERROR_LOCKOUT -> {
                        Toast.makeText(this@PinEntryActivity, "Too many failed attempts. Please use PIN.", Toast.LENGTH_LONG).show()
                        voiceFeedback.speak("Too many failed biometric attempts. Please use your PIN", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    else -> {
                        Toast.makeText(this@PinEntryActivity, "Biometric authentication error: $errString", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Biometric authentication error. Please use your PIN", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                }
            }

            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                // Biometric authentication successful
                sessionManager.setBiometricAuthenticated(true)
                sessionManager.setPinAuthenticated(true)
                
                Toast.makeText(this@PinEntryActivity, "Authentication successful!", Toast.LENGTH_SHORT).show()
                voiceFeedback.speak("Biometric authentication successful. Welcome", checkSettings = true)
                hapticFeedback.vibrateSuccess()
                
                val intent = Intent(this@PinEntryActivity, FirestoreDashboardActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                finish()
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                Toast.makeText(this@PinEntryActivity, "Authentication failed. Please try again.", Toast.LENGTH_SHORT).show()
                voiceFeedback.speak("Biometric authentication failed. Try again or use PIN", checkSettings = true)
                hapticFeedback.vibrateError()
            }
        })

        // Set up prompt info
        promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("AccessiBank Authentication")
            .setSubtitle("Use your fingerprint to access your account")
            .setNegativeButtonText("Use PIN Instead")
            .build()
    }
    
    private fun showBiometricPrompt() {
        // Check if biometric is available before showing prompt
        val biometricManager = BiometricManager.from(this)
        when (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                // Biometric is available, show the prompt
                biometricPrompt.authenticate(promptInfo)
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                Toast.makeText(this, "Fingerprint hardware not available on this device", Toast.LENGTH_LONG).show()
                voiceFeedback.speak("Fingerprint hardware not available. Please use PIN", checkSettings = true)
            }
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                Toast.makeText(this, "Fingerprint hardware is currently unavailable", Toast.LENGTH_LONG).show()
                voiceFeedback.speak("Fingerprint hardware unavailable. Please use PIN", checkSettings = true)
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                Toast.makeText(this, "No fingerprints enrolled. Please set up fingerprints in device settings", Toast.LENGTH_LONG).show()
                voiceFeedback.speak("No fingerprints enrolled. Please use PIN", checkSettings = true)
            }
            else -> {
                Toast.makeText(this, "Fingerprint authentication not available. Please use PIN instead", Toast.LENGTH_LONG).show()
                voiceFeedback.speak("Fingerprint authentication not available. Please use PIN", checkSettings = true)
            }
        }
    }

    private fun onNumberPressed(number: String) {
        if (currentPin.length < 4) {
            currentPin += number
            updatePinDots()
            
            if (currentPin.length == 4) {
                // PIN complete - verify it
                verifyPin(currentPin)
            }
        }
    }

    private fun onBackspacePressed() {
        if (currentPin.isNotEmpty()) {
            currentPin = currentPin.dropLast(1)
            updatePinDots()
            tvError.visibility = View.GONE
        }
    }

    private fun updatePinDots() {
        try {
            pinDots.forEachIndexed { index, dot ->
                val drawable = if (index < currentPin.length) {
                    // Try to get theme-specific drawable first
                    val typedValue = android.util.TypedValue()
                    val resolved = theme.resolveAttribute(R.attr.pinDotFilled, typedValue, true)
                    if (resolved && typedValue.resourceId != 0) {
                        ContextCompat.getDrawable(this, typedValue.resourceId)
                    } else {
                        // Fallback to direct drawable
                        ContextCompat.getDrawable(this, R.drawable.pin_dot_filled)
                    }
                } else {
                    // Try to get theme-specific drawable first
                    val typedValue = android.util.TypedValue()
                    val resolved = theme.resolveAttribute(R.attr.pinDotEmpty, typedValue, true)
                    if (resolved && typedValue.resourceId != 0) {
                        ContextCompat.getDrawable(this, typedValue.resourceId)
                    } else {
                        // Fallback to direct drawable
                        ContextCompat.getDrawable(this, R.drawable.pin_dot_empty)
                    }
                }
                dot.background = drawable
            }
        } catch (e: Exception) {
            android.util.Log.e("PinEntryActivity", "Error updating PIN dots: ${e.message}")
            e.printStackTrace()
            // Fallback to basic drawables
            pinDots.forEachIndexed { index, dot ->
                dot.background = ContextCompat.getDrawable(this, 
                    if (index < currentPin.length) R.drawable.pin_dot_filled
                    else R.drawable.pin_dot_empty
                )
            }
        }
    }

    private fun verifyPin(pin: String) {
        try {
            val session = SessionManager(this)
            val userId = session.getSessionUserIdString()

            if (userId == null) {
                Toast.makeText(this, "Session error. Please log in again.", Toast.LENGTH_SHORT).show()
                logout()
                return
            }

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val userRepo = FirestoreServiceLocator.userRepository
                    val user = userRepo.getUserById(userId)

                if (user != null) {
                    val pinHash = hashPin(pin)
                    val duressHash = user.duressPinHash
                    val isDuressPin = duressHash.isNotEmpty() && pinHash == duressHash
                    
                    withContext(Dispatchers.Main) {
                        if (pinHash == user.pinHash || isDuressPin) {
                            // TEMP-DURESS: Accept the duress PIN but silently lock the account afterwards.
                            session.setPinAuthenticated(true)
                            session.setDuressModeActive(isDuressPin)
                            session.setAccountLocked(isDuressPin || user.accountLocked)
                            voiceFeedback.speak("PIN correct. Welcome to AccessiBank", checkSettings = true)
                            hapticFeedback.vibrateSuccess()
                            if (isDuressPin) {
                                CoroutineScope(Dispatchers.IO).launch {
                                    try {
                                        DuressSecurityHelper.lockAccount(this@PinEntryActivity, user.userId, "pin_entry")
                                    } catch (e: Exception) {
                                        android.util.Log.e("PinEntryActivity", "Failed to lock account after duress PIN", e)
                                    }
                                }
                            }
                            
                            val intent = Intent(this@PinEntryActivity, FirestoreDashboardActivity::class.java)
                            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                            startActivity(intent)
                            finish()
                        } else {
                            // PIN incorrect
                            attemptCount++
                            if (attemptCount >= maxAttempts) {
                                Toast.makeText(this@PinEntryActivity, "Too many failed attempts. Please log in again.", Toast.LENGTH_LONG).show()
                                voiceFeedback.speak("Too many failed PIN attempts. Please log in again", checkSettings = true)
                                hapticFeedback.vibrateError()
                                logout()
                            } else {
                                tvError.text = "Incorrect PIN. ${maxAttempts - attemptCount} attempts remaining."
                                tvError.visibility = View.VISIBLE
                                voiceFeedback.speak("Incorrect PIN. ${maxAttempts - attemptCount} attempts remaining", checkSettings = true)
                                hapticFeedback.vibrateError()
                                currentPin = ""
                                updatePinDots()
                            }
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@PinEntryActivity, "User not found", Toast.LENGTH_SHORT).show()
                        logout()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PinEntryActivity, "Failed to verify PIN: ${e.message}", Toast.LENGTH_SHORT).show()
                    currentPin = ""
                    updatePinDots()
                }
            }
        }
        } catch (e: Exception) {
            android.util.Log.e("PinEntryActivity", "Error in verifyPin: ${e.message}")
            e.printStackTrace()
            Toast.makeText(this, "PIN verification error. Please try again.", Toast.LENGTH_SHORT).show()
            currentPin = ""
            updatePinDots()
        }
    }

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun logout() {
        val session = SessionManager(this)
        session.clearSession()
        com.example.accessibank.firestore.FirebaseAuthHelper.signOut()
        
        voiceFeedback.speak("Logging out. Goodbye", checkSettings = true)
        
        val intent = Intent(this, FirestoreMainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        finish()
    }
    
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Disable back button - user must enter PIN or logout
        Toast.makeText(this, "Please enter your PIN to continue", Toast.LENGTH_SHORT).show()
        voiceFeedback.speak("Please enter your PIN to continue or tap logout", checkSettings = true)
    }
}

