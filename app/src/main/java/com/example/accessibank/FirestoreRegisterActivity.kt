package com.example.accessibank

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.SkipNavigationHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirebaseAuthHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreUser
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FirestoreRegisterActivity : BaseActivity() {

    private lateinit var etUsername: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPhone: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirmPassword: EditText
    private lateinit var btnRegister: Button
    private lateinit var tvSignIn: TextView
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)
        SkipNavigationHelper.setup(this, R.id.etUsername) // T2

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        etUsername = findViewById(R.id.etUsername)
        etEmail = findViewById(R.id.etEmail)
        etPhone = findViewById(R.id.etPhone)
        etPassword = findViewById(R.id.etPassword)
        etConfirmPassword = findViewById(R.id.etConfirmPassword)
        btnRegister = findViewById(R.id.btnRegister)
        tvSignIn = findViewById(R.id.tvSignIn)

        // Sign in text - navigates back to login
        tvSignIn.setOnClickListener {
            finish()
        }

        // Register logic
        btnRegister.setOnClickListener {
            val username = etUsername.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val phone = etPhone.text.toString().trim()
            val password = etPassword.text.toString()
            val confirmPassword = etConfirmPassword.text.toString()

            // Validation
            if (username.isBlank()) {
                etUsername.error = "Username is required"
                etUsername.announceForAccessibility("Username is required")
                etUsername.requestFocus()
                return@setOnClickListener
            }

            if (email.isBlank()) {
                etEmail.error = "Email is required"
                etEmail.announceForAccessibility("Email is required")
                etEmail.requestFocus()
                return@setOnClickListener
            }

            if (phone.isBlank()) {
                etPhone.error = "Phone number is required"
                etPhone.announceForAccessibility("Phone number is required")
                etPhone.requestFocus()
                return@setOnClickListener
            }

            if (password.isBlank()) {
                etPassword.error = "Password is required"
                etPassword.announceForAccessibility("Password is required")
                etPassword.requestFocus()
                return@setOnClickListener
            }

            if (confirmPassword.isBlank()) {
                etConfirmPassword.error = "Confirm password is required"
                etConfirmPassword.announceForAccessibility("Confirm password is required")
                etConfirmPassword.requestFocus()
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                etConfirmPassword.error = "Passwords do not match"
                etConfirmPassword.announceForAccessibility("Passwords do not match")
                etConfirmPassword.requestFocus()
                return@setOnClickListener
            }

            if (password.length < 6) {
                etPassword.error = "Password must be at least 6 characters"
                etPassword.announceForAccessibility("Password must be at least 6 characters")
                etPassword.requestFocus()
                return@setOnClickListener
            }

            // Disable button during registration
            btnRegister.isEnabled = false
            btnRegister.text = "Creating Account..."

            // Check for duplicate username/email
            val userRepo = FirestoreServiceLocator.userRepository
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    // Check if email already exists in Firestore
                    val existingUser = userRepo.getUserByEmail(email.lowercase())
                    if (existingUser != null) {
                        withContext(Dispatchers.Main) {
                            etEmail.error = "Email already exists"
                            etEmail.announceForAccessibility("Email already exists")
                            etEmail.requestFocus()
                            Toast.makeText(this@FirestoreRegisterActivity, "Email already exists", Toast.LENGTH_SHORT).show()
                            voiceFeedback.speak("Email address already registered. Please use a different email", checkSettings = true)
                            hapticFeedback.vibrateError()
                            btnRegister.isEnabled = true
                            btnRegister.text = "Register"
                        }
                        return@launch
                    }

                    // Step 1: Create Firebase Auth user
                    android.util.Log.d("FirestoreRegisterActivity", "Creating Firebase Auth user: $email")
                    val authResult = FirebaseAuthHelper.createUserWithEmailPassword(email.lowercase(), password)
                    
                    if (authResult.isFailure) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@FirestoreRegisterActivity, "Firebase Auth failed: ${authResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                            voiceFeedback.speak("Registration failed. ${authResult.exceptionOrNull()?.message}", checkSettings = true)
                            hapticFeedback.vibrateError()
                            btnRegister.isEnabled = true
                            btnRegister.text = "Register"
                        }
                        return@launch
                    }
                    
                    val firebaseUser = authResult.getOrNull()!!
                    android.util.Log.d("FirestoreRegisterActivity", "Firebase Auth user created: ${firebaseUser.uid}")

                    // Step 2: Send email verification
                    android.util.Log.d("FirestoreRegisterActivity", "Sending email verification...")
                    val verificationResult = FirebaseAuthHelper.sendEmailVerification()
                    
                    if (verificationResult.isFailure) {
                        android.util.Log.e("FirestoreRegisterActivity", "Email verification failed: ${verificationResult.exceptionOrNull()?.message}")
                    }

                    // Step 3: Create Firestore user document
                    val newUser = FirestoreUser(
                        name = username,
                        email = email.lowercase(),
                        passwordHash = password.hashCode().toString(),
                        phone = phone
                    )
                    
                    android.util.Log.d("FirestoreRegisterActivity", "Creating Firestore user document")
                    val userId = userRepo.createUser(newUser)
                    android.util.Log.d("FirestoreRegisterActivity", "Firestore user created with ID: $userId")
                    
                    // Step 4: Store session data
                    val session = SessionManager(this@FirestoreRegisterActivity)
                    session.setSessionUserIdString(userId)
                    session.setFirebaseEmail(email.lowercase())
                    session.setMfaVerified(false) // Email not verified yet
                    session.setPinAuthenticated(false) // PIN not set yet
                    
                    // Step 5: Navigate to PIN setup screen
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@FirestoreRegisterActivity, "Account created! Please set up your PIN.", Toast.LENGTH_LONG).show()
                        voiceFeedback.speak("Account created successfully. Welcome $username. Please set up your PIN", checkSettings = true)
                        hapticFeedback.vibrateSuccess()
                        val intent = Intent(this@FirestoreRegisterActivity, PinSetupActivity::class.java)
                        intent.putExtra("email", email.lowercase())
                        intent.putExtra("isExistingUser", false)
                        startActivity(intent)
                        finish()
                    }
                } catch (e: Exception) {
                    android.util.Log.e("FirestoreRegisterActivity", "Registration failed: ${e.message}", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@FirestoreRegisterActivity, "Registration failed: ${e.message}", Toast.LENGTH_LONG).show()
                        voiceFeedback.speak("Registration failed. ${e.message}", checkSettings = true)
                        hapticFeedback.vibrateError()
                        btnRegister.isEnabled = true
                        btnRegister.text = "Register"
                    }
                }
            }
        }
    }
}
