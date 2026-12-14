package com.example.accessibank

import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirebaseAuthHelper
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MfaVerificationActivity : BaseActivity() {

    private lateinit var tvInstructions: TextView
    private lateinit var tvEmail: TextView
    private lateinit var tvTimer: TextView
    private lateinit var btnVerify: Button
    private lateinit var btnResend: Button
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    
    private var countDownTimer: CountDownTimer? = null
    private val verificationTimeoutMs = 10 * 60 * 1000L // 10 minutes
    private var canResend = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mfa_verification)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        // Initialize views
        tvInstructions = findViewById(R.id.tvMfaInstructions)
        tvEmail = findViewById(R.id.tvMfaEmail)
        tvTimer = findViewById(R.id.tvMfaTimer)
        btnVerify = findViewById(R.id.btnVerify)
        btnResend = findViewById(R.id.btnResend)

        // Get email from intent or Firebase
        val email = intent.getStringExtra("email") ?: FirebaseAuthHelper.getCurrentUserEmail() ?: "your email"
        tvEmail.text = email

        // Setup accessibility
        tvInstructions.contentDescription = "Email verification required. Please check your email inbox for a verification link."
        tvEmail.contentDescription = "Verification email sent to $email"
        btnVerify.contentDescription = "Check if email is verified"
        btnResend.contentDescription = "Resend verification email"

        // Start countdown timer
        startCountdownTimer()

        // Setup button listeners
        btnVerify.setOnClickListener {
            checkEmailVerification()
        }

        btnResend.setOnClickListener {
            if (canResend) {
                resendVerificationEmail()
            } else {
                Toast.makeText(this, "Please wait before resending", Toast.LENGTH_SHORT).show()
            }
        }
        
        // Announce for accessibility
        tvInstructions.announceForAccessibility("Email verification required. Please check your email and click the verification link.")
    }

    private fun startCountdownTimer() {
        countDownTimer?.cancel()
        canResend = false
        btnResend.isEnabled = false
        
        countDownTimer = object : CountDownTimer(verificationTimeoutMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val minutes = millisUntilFinished / 1000 / 60
                val seconds = (millisUntilFinished / 1000) % 60
                tvTimer.text = String.format("Code expires in: %02d:%02d", minutes, seconds)
                
                // Enable resend after 1 minute
                if (millisUntilFinished < (verificationTimeoutMs - 60000)) {
                    canResend = true
                    btnResend.isEnabled = true
                }
            }

            override fun onFinish() {
                tvTimer.text = "Verification expired"
                canResend = true
                btnResend.isEnabled = true
                Toast.makeText(this@MfaVerificationActivity, "Verification link expired. Please resend.", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun checkEmailVerification() {
        btnVerify.isEnabled = false
        btnVerify.text = "Verifying..."

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Reload user to get latest email verification status
                FirebaseAuthHelper.reloadUser()
                
                val isVerified = FirebaseAuthHelper.isEmailVerified()
                
                withContext(Dispatchers.Main) {
                    if (isVerified) {
                        // Email verified successfully
                        Toast.makeText(this@MfaVerificationActivity, "Email verified successfully!", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Email verified successfully. Proceeding to dashboard", checkSettings = true)
                        hapticFeedback.vibrateSuccess()
                        
                        // Store MFA verification in session
                        val session = SessionManager(this@MfaVerificationActivity)
                        session.setMfaVerified(true)
                        
                        // Navigate to dashboard
                        val intent = Intent(this@MfaVerificationActivity, FirestoreDashboardActivity::class.java)
                        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                        finish()
                    } else {
                        Toast.makeText(this@MfaVerificationActivity, "Email not verified yet. Please check your inbox and click the verification link.", Toast.LENGTH_LONG).show()
                        voiceFeedback.speak("Email not yet verified. Please check your inbox and click the verification link", checkSettings = true)
                        hapticFeedback.vibrateNotification()
                        btnVerify.isEnabled = true
                        btnVerify.text = "Check Verification Status"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MfaVerificationActivity, "Error checking verification: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Error checking verification. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                    btnVerify.isEnabled = true
                    btnVerify.text = "Check Verification Status"
                }
            }
        }
    }

    private fun resendVerificationEmail() {
        btnResend.isEnabled = false
        btnResend.text = "Sending..."

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val result = FirebaseAuthHelper.sendEmailVerification()
                
                withContext(Dispatchers.Main) {
                    if (result.isSuccess) {
                        Toast.makeText(this@MfaVerificationActivity, "Verification email sent! Please check your inbox.", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Verification email sent. Please check your inbox", checkSettings = true)
                        hapticFeedback.vibrateSuccess()
                        startCountdownTimer() // Restart timer
                    } else {
                        Toast.makeText(this@MfaVerificationActivity, "Failed to send email: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        voiceFeedback.speak("Failed to send verification email. ${result.exceptionOrNull()?.message}", checkSettings = true)
                        hapticFeedback.vibrateError()
                        btnResend.isEnabled = true
                    }
                    btnResend.text = "Resend Email"
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MfaVerificationActivity, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Error sending email. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                    btnResend.isEnabled = true
                    btnResend.text = "Resend Email"
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
    }
}

