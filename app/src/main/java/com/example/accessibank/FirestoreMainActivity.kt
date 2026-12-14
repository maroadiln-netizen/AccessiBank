package com.example.accessibank

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.SkipNavigationHelper
import com.example.accessibank.accessibility.StatusAnnouncer
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirebaseAuthHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreUser
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FirestoreMainActivity : BaseActivity() {

    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var btnRegister: Button
    private lateinit var ivAccessibilityMenu: ImageView
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Check if user is already logged in
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString()
        val isMfaVerified = session.isMfaVerified()
        
        android.util.Log.d("FirestoreMainActivity", "Session check - userId: $userId, isMfaVerified: $isMfaVerified")
        
        if (userId != null && isMfaVerified) {
            // User is already logged in and MFA verified - go directly to PIN entry
            android.util.Log.d("FirestoreMainActivity", "User already logged in, redirecting to PIN entry")
            val intent = Intent(this, PinEntryActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            finish()
            return
        } else {
            android.util.Log.d("FirestoreMainActivity", "No valid session found, showing login screen")
        }
        
        setContentView(R.layout.activity_login)
        SkipNavigationHelper.setup(this, R.id.etUsername) // T2

        // Initialize Firestore
        try {
            FirestoreServiceLocator.init(this)
            android.util.Log.d("FirestoreMainActivity", "Firebase initialized successfully")
        } catch (e: Exception) {
            accessibleToast("Firebase initialization failed. Please check your configuration.", Toast.LENGTH_LONG)
            android.util.Log.e("FirestoreMainActivity", "Firebase initialization failed: ${e.message}")
            // Don't crash the app, just show a warning
        }
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnRegister = findViewById(R.id.btnRegister)
        ivAccessibilityMenu = findViewById(R.id.ivAccessibilityMenu)
        val tvForgotPassword = findViewById<TextView>(R.id.tvForgotPassword)
        
        // Enhanced accessibility setup
        setupAccessibility()

        // Accessibility menu
        ivAccessibilityMenu.setOnClickListener {
            showAccessibilityMenu()
        }

        // Register logic
        btnRegister.setOnClickListener {
            startActivity(Intent(this, FirestoreRegisterActivity::class.java))
        }
        
        // Forgot password logic
        tvForgotPassword.setOnClickListener {
            showForgotPasswordDialog()
        }
        
        // Login logic
        btnLogin.setOnClickListener {
            val username = etUsername.text.toString()
            val password = etPassword.text.toString()
            if (username.isBlank()) {
                etUsername.error = "Username is required"
                etUsername.announceForAccessibility("Username is required")
                etUsername.requestFocus()
                voiceFeedback.speak("Username is required", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }
            if (password.isBlank()) {
                etPassword.error = "Password is required"
                etPassword.announceForAccessibility("Password is required")
                etPassword.requestFocus()
                voiceFeedback.speak("Password is required", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }

            // Show loading
            btnLogin.isEnabled = false
            btnLogin.text = "Logging in..."

            // Try to login with both email and username
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val userRepo = FirestoreServiceLocator.userRepository
                    android.util.Log.d("FirestoreMainActivity", "Attempting login for: $username")
                    
                    // First try as email (if it contains @) - case insensitive
                    var existing: FirestoreUser? = null
                    var loginEmail: String? = null
                    
                    if (username.contains("@")) {
                        android.util.Log.d("FirestoreMainActivity", "Trying email login: $username")
                        existing = userRepo.getUserByEmail(username.lowercase())
                        loginEmail = username.lowercase()
                    }
                    
                    // If not found as email, try as username - case sensitive
                    if (existing == null) {
                        android.util.Log.d("FirestoreMainActivity", "Trying username login: $username")
                        existing = userRepo.getUserByName(username)
                        loginEmail = existing?.email
                    }
                    
                    android.util.Log.d("FirestoreMainActivity", "User found: ${existing != null}")
                    

                    // This ensures password reset works correctly
                    if (existing != null && loginEmail != null) {
                        android.util.Log.d("FirestoreMainActivity", "Attempting Firebase Auth login: $loginEmail")
                        val authResult = FirebaseAuthHelper.signInWithEmailPassword(loginEmail, password)
                        
                        if (authResult.isSuccess) {
                            // Firebase Auth succeeded - this is the authoritative password check
                            android.util.Log.d("FirestoreMainActivity", "Firebase Auth successful for user: ${existing.name}")
                            
                            // Sync Firestore passwordHash if it's different (e.g., after password reset)
                            val currentPasswordHash = password.hashCode().toString()
                            if (existing.passwordHash != currentPasswordHash) {
                                android.util.Log.d("FirestoreMainActivity", "Password hash mismatch detected - syncing Firestore with Firebase Auth")
                                try {
                                    userRepo.updateUserField(existing.userId, "passwordHash", currentPasswordHash)
                                    android.util.Log.d("FirestoreMainActivity", "Firestore passwordHash synced successfully")
                                } catch (e: Exception) {
                                    android.util.Log.e("FirestoreMainActivity", "Failed to sync passwordHash: ${e.message}")
                                    // Non-critical error - login can still proceed
                                }

                            }
                                // Check if email is verified
                                val isEmailVerified = FirebaseAuthHelper.isEmailVerified()
                                android.util.Log.d("FirestoreMainActivity", "Email verified: $isEmailVerified")
                                
                                // TODO: TEMP - Bypass email verification for admin accounts (testing only)
                                val isAdmin = existing.name.startsWith("Admin") && existing.name.matches(Regex("Admin\\d+"))
                                val effectiveEmailVerified = isEmailVerified || isAdmin
                                if (isAdmin && !isEmailVerified) {
                                    android.util.Log.d("FirestoreMainActivity", "Admin account detected - bypassing email verification")
                                }
                                
                                // Store session
                                val session = SessionManager(this@FirestoreMainActivity)
                                session.setSessionUserIdString(existing.userId)
                                session.setFirebaseEmail(loginEmail)
                                session.setMfaVerified(effectiveEmailVerified)
                                
                                // Check if user has PIN set
                                val hasPinSet = existing.pinHash.isNotEmpty()
                                // TEMP-DURESS: Track duress readiness + cached lock state.
                                val hasDuressPin = existing.duressPinHash.isNotEmpty()
                                session.setAccountLocked(existing.accountLocked)
                                session.setDuressModeActive(false)
                                
                                withContext(Dispatchers.Main) {
                                    if (!effectiveEmailVerified) {
                                        // Email not verified - go to MFA screen
                                        this@FirestoreMainActivity.accessibleToast("Please verify your email to continue", Toast.LENGTH_LONG)
                                        voiceFeedback.speak("Please verify your email to continue", checkSettings = true)
                                        hapticFeedback.vibrateError()
                                        val intent = Intent(this@FirestoreMainActivity, MfaVerificationActivity::class.java)
                                        intent.putExtra("email", loginEmail)
                                        startActivity(intent)
                                        finish()
                                    } else if (!hasPinSet) {
                                        // Email verified but no PIN - existing user needs to set PIN
                                        session.setPinSetupRequired(true)
                                        this@FirestoreMainActivity.accessibleToast("Security update required. Please set up your PIN.", Toast.LENGTH_LONG)
                                        voiceFeedback.speak("Security update required. Please set up your PIN", checkSettings = true)
                                        hapticFeedback.vibrateNotification()
                                        val intent = Intent(this@FirestoreMainActivity, PinSetupActivity::class.java)
                                        intent.putExtra("isExistingUser", true)
                                        startActivity(intent)
                                        finish()
                                    } else if (!hasDuressPin) {
                                        val intent = Intent(this@FirestoreMainActivity, DuressPinSetupActivity::class.java)
                                        intent.putExtra(DuressPinSetupActivity.EXTRA_NEXT_DESTINATION, DuressPinSetupActivity.DEST_PIN_ENTRY)
                                        startActivity(intent)
                                        finish()
                                    } else {
                                        // Email verified and PIN + duress PIN set - go to PIN entry
                                        this@FirestoreMainActivity.accessibleToast("Login successful! Welcome ${existing.name}", Toast.LENGTH_SHORT)
                                        voiceFeedback.speak("Login successful. Welcome ${existing.name}", checkSettings = true)
                                        hapticFeedback.vibrateSuccess()
                                        val intent = Intent(this@FirestoreMainActivity, PinEntryActivity::class.java)
                                        startActivity(intent)
                                        finish()
                                    }
                                }
                        } else {
                            // Firebase Auth failed - check if account doesn't exist
                            val exception = authResult.exceptionOrNull()
                            android.util.Log.d("FirestoreMainActivity", "Firebase Auth failed: ${exception?.message}")
                            
                            // Check if the error is "user not found" or similar
                            val errorMessage = exception?.message?.lowercase() ?: ""
                            val isUserNotFound = errorMessage.contains("user not found") || 
                                               errorMessage.contains("there is no user record") ||
                                               errorMessage.contains("invalid email") ||
                                               errorMessage.contains("auth/user-not-found")
                            
                            if (isUserNotFound) {
                                // User exists in Firestore but not in Firebase Auth - create the account
                                android.util.Log.d("FirestoreMainActivity", "Creating Firebase Auth account for: $loginEmail")
                                val createResult = FirebaseAuthHelper.createUserWithEmailPassword(loginEmail, password)
                                
                                if (createResult.isSuccess) {
                                    android.util.Log.d("FirestoreMainActivity", "Firebase Auth account created successfully")
                                    // Continue with normal login flow
                                    val authResult2 = FirebaseAuthHelper.signInWithEmailPassword(loginEmail, password)
                                    if (authResult2.isSuccess) {
                                        // Proceed with the rest of the login logic
                                        android.util.Log.d("FirestoreMainActivity", "Firebase Auth login successful after account creation")
                                        
                                        // Check if email is verified
                                        val isEmailVerified = FirebaseAuthHelper.isEmailVerified()
                                        android.util.Log.d("FirestoreMainActivity", "Email verified: $isEmailVerified")
                                        
                                        // TODO: TEMP - Bypass email verification for admin accounts (testing only)
                                        val isAdmin = existing.name.startsWith("Admin") && existing.name.matches(Regex("Admin\\d+"))
                                        val effectiveEmailVerified = isEmailVerified || isAdmin
                                        if (isAdmin && !isEmailVerified) {
                                            android.util.Log.d("FirestoreMainActivity", "Admin account detected - bypassing email verification")
                                        }
                                        
                                        // Store session
                                        val session = SessionManager(this@FirestoreMainActivity)
                                        session.setSessionUserIdString(existing.userId)
                                        session.setFirebaseEmail(loginEmail)
                                        session.setMfaVerified(effectiveEmailVerified)
                                        
                                        // Check if user has PIN set
                                        val hasPinSet = existing.pinHash.isNotEmpty()
                                        val hasDuressPin = existing.duressPinHash.isNotEmpty()
                                        session.setAccountLocked(existing.accountLocked)
                                        session.setDuressModeActive(false)
                                        
                                        withContext(Dispatchers.Main) {
                                            if (!effectiveEmailVerified) {
                                                // Email not verified - go to MFA screen
                                                this@FirestoreMainActivity.accessibleToast("Please verify your email to continue", Toast.LENGTH_LONG)
                                                voiceFeedback.speak("Please verify your email to continue", checkSettings = true)
                                                hapticFeedback.vibrateError()
                                                val intent = Intent(this@FirestoreMainActivity, MfaVerificationActivity::class.java)
                                                intent.putExtra("email", loginEmail)
                                                startActivity(intent)
                                                finish()
                                            } else if (!hasPinSet) {
                                                // Email verified but no PIN - existing user needs to set PIN
                                                session.setPinSetupRequired(true)
                                                this@FirestoreMainActivity.accessibleToast("Security update required. Please set up your PIN.", Toast.LENGTH_LONG)
                                                voiceFeedback.speak("Security update required. Please set up your PIN", checkSettings = true)
                                                hapticFeedback.vibrateNotification()
                                                val intent = Intent(this@FirestoreMainActivity, PinSetupActivity::class.java)
                                                intent.putExtra("isExistingUser", true)
                                                startActivity(intent)
                                                finish()
                                            } else if (!hasDuressPin) {
                                                val intent = Intent(this@FirestoreMainActivity, DuressPinSetupActivity::class.java)
                                                intent.putExtra(DuressPinSetupActivity.EXTRA_NEXT_DESTINATION, DuressPinSetupActivity.DEST_PIN_ENTRY)
                                                startActivity(intent)
                                                finish()
                                            } else {
                                                // Email verified and PIN set - go to PIN entry
                                                this@FirestoreMainActivity.accessibleToast("Login successful! Welcome ${existing.name}", Toast.LENGTH_SHORT)
                                                voiceFeedback.speak("Login successful. Welcome ${existing.name}", checkSettings = true)
                                                hapticFeedback.vibrateSuccess()
                                                val intent = Intent(this@FirestoreMainActivity, PinEntryActivity::class.java)
                                                startActivity(intent)
                                                finish()
                                            }
                                        }
                                    } else {
                                        android.util.Log.d("FirestoreMainActivity", "Firebase Auth login failed after account creation: ${authResult2.exceptionOrNull()?.message}")
                                        withContext(Dispatchers.Main) {
                                            this@FirestoreMainActivity.accessibleToast("Account created but login failed. Please try again.", Toast.LENGTH_LONG)
                                            voiceFeedback.speak("Account created but login failed. Please try again", checkSettings = true)
                                            hapticFeedback.vibrateError()
                                        }
                                    }
                                } else {
                                    android.util.Log.d("FirestoreMainActivity", "Failed to create Firebase Auth account: ${createResult.exceptionOrNull()?.message}")
                                    withContext(Dispatchers.Main) {
                                        this@FirestoreMainActivity.accessibleToast("Failed to create account. Please try again.", Toast.LENGTH_LONG)
                                        voiceFeedback.speak("Failed to create account. Please try again", checkSettings = true)
                                        hapticFeedback.vibrateError()
                                    }
                                }
                            } else {
                                // Firebase Auth failed for other reasons (wrong password, etc.)
                                android.util.Log.d("FirestoreMainActivity", "Firebase Auth failed: ${exception?.message}")
                            withContext(Dispatchers.Main) {
                                this@FirestoreMainActivity.accessibleToast("Invalid credentials. Please check your email and password.", Toast.LENGTH_LONG)
                                voiceFeedback.speak("Invalid credentials. Please check your email and password", checkSettings = true)
                                hapticFeedback.vibrateError()
                                }
                            }
                        }
                    } else {
                        // User not found in Firestore
                        android.util.Log.d("FirestoreMainActivity", "Login failed - user not found")
                        withContext(Dispatchers.Main) {
                            this@FirestoreMainActivity.accessibleToast("Invalid credentials. Please check your username/email and password.", Toast.LENGTH_LONG)
                            voiceFeedback.speak("Invalid credentials. Please check your username and password", checkSettings = true)
                            hapticFeedback.vibrateError()
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("FirestoreMainActivity", "Login error: ${e.message}", e)
                    withContext(Dispatchers.Main) {
                        this@FirestoreMainActivity.accessibleToast("Login failed: ${e.message}", Toast.LENGTH_SHORT)
                        voiceFeedback.speak("Login failed. ${e.message}", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                } finally {
                    withContext(Dispatchers.Main) {
                        btnLogin.isEnabled = true
                        btnLogin.text = "Login"
                    }
                }
            }
        }
    }
    private fun showAccessibilityMenu() {
        // Inflate the popup menu layout
        val inflater = LayoutInflater.from(this)
        val popupView = inflater.inflate(R.layout.popup_accessibility_menu, null)

        // Create the popup window
        val popupWindow = PopupWindow(
            popupView,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        )

        // Get switches from popup view
        val switchVoiceFeedback = popupView.findViewById<SwitchCompat>(R.id.switchVoiceFeedback)
        val switchHapticFeedback = popupView.findViewById<SwitchCompat>(R.id.switchHapticFeedback)

        // Get current settings using public methods
        val voiceFeedbackEnabled = AccessibilityActivity.getVoiceFeedback(this)
        val hapticFeedbackEnabled = AccessibilityActivity.getHapticFeedback(this)

        // Set switch states
        switchVoiceFeedback.isChecked = voiceFeedbackEnabled
        switchHapticFeedback.isChecked = hapticFeedbackEnabled

        // Voice feedback switch listener
        switchVoiceFeedback.setOnCheckedChangeListener { _, isChecked ->
            val prefs = getSharedPreferences("AccessibilityPrefs", MODE_PRIVATE)
            prefs.edit().putBoolean("voiceFeedback", isChecked).apply()
            
            if (isChecked) {
                // Test voice feedback when enabled
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    voiceFeedback.speakTest("Voice feedback enabled for login")
                }, 300)
                hapticFeedback.vibrateSuccess()
            } else {
                hapticFeedback.vibrateNotification()
            }
        }

        // Haptic feedback switch listener
        switchHapticFeedback.setOnCheckedChangeListener { _, isChecked ->
            val prefs = getSharedPreferences("AccessibilityPrefs", MODE_PRIVATE)
            prefs.edit().putBoolean("hapticFeedback", isChecked).apply()
            
            if (isChecked) {
                hapticFeedback.vibrateSuccess()
            }
        }

        // Show popup at top right
        popupWindow.elevation = 10f
        popupWindow.showAsDropDown(ivAccessibilityMenu, -200, 0, Gravity.END)
    }
    
    private fun showForgotPasswordDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_forgot_password, null)
        val etEmailReset = dialogView.findViewById<EditText>(R.id.etEmailReset)
        val btnSendReset = dialogView.findViewById<Button>(R.id.btnSendReset)
        val btnCancelReset = dialogView.findViewById<Button>(R.id.btnCancelReset)
        
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        // Accessibility: Set focus to email field when dialog opens
        dialog.setOnShowListener {
            etEmailReset.requestFocus()
            etEmailReset.announceForAccessibility("Forgot password dialog opened. Enter your email address to receive a password reset link.")
            // Show keyboard
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(etEmailReset, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        
        btnSendReset.setOnClickListener {
            val email = etEmailReset.text.toString().trim()
            if (email.isBlank()) {
                etEmailReset.error = "Email is required"
                accessibleToast("Please enter your email address", Toast.LENGTH_SHORT)
                voiceFeedback.speak("Please enter your email address", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }
            
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etEmailReset.error = "Invalid email format"
                accessibleToast("Please enter a valid email address", Toast.LENGTH_SHORT)
                voiceFeedback.speak("Please enter a valid email address", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }
            
            dialog.dismiss()
            sendPasswordResetEmail(email)
        }
        
        btnCancelReset.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }
    
    private fun sendPasswordResetEmail(email: String) {
        // Show progress
        accessibleToast("Sending password reset email...", Toast.LENGTH_SHORT)
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                android.util.Log.d("FirestoreMainActivity", "=== PASSWORD RESET ATTEMPT ===")
                android.util.Log.d("FirestoreMainActivity", "Email: $email")
                android.util.Log.d("FirestoreMainActivity", "Firebase Auth initialized: ${com.google.firebase.auth.FirebaseAuth.getInstance() != null}")
                
                // First check if user exists in Firestore
                val userRepo = FirestoreServiceLocator.userRepository
                val existingUser = userRepo.getUserByEmail(email.lowercase())
                
                if (existingUser == null) {
                    android.util.Log.e("FirestoreMainActivity", "User not found in Firestore with email: ${email.lowercase()}")
                    withContext(Dispatchers.Main) {
                        this@FirestoreMainActivity.accessibleToast(
                            "No account found with email: $email. Please check the email address or register a new account.",
                            Toast.LENGTH_LONG
                        )
                        voiceFeedback.speak("No account found with this email address", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }
                
                android.util.Log.d("FirestoreMainActivity", "User found in Firestore: ${existingUser.name}")
                android.util.Log.d("FirestoreMainActivity", "Attempting to send Firebase Auth password reset email...")
                
                val result = FirebaseAuthHelper.sendPasswordResetEmail(email.lowercase())
                
                withContext(Dispatchers.Main) {
                    if (result.isSuccess) {
                        this@FirestoreMainActivity.accessibleToast(
                            "Password reset email sent! Please check your inbox (and spam folder) at $email",
                            Toast.LENGTH_LONG
                        )
                        voiceFeedback.speak("Password reset email sent to $email. Please check your inbox and spam folder", checkSettings = true)
                        hapticFeedback.vibrateSuccess()
                        
                        android.util.Log.d("FirestoreMainActivity", "✓ Password reset email sent successfully via Firebase Auth")
                        android.util.Log.d("FirestoreMainActivity", "✓ User should receive email at: $email")
                        android.util.Log.d("FirestoreMainActivity", "=== PASSWORD RESET SUCCESS ===")
                    } else {
                        val exception = result.exceptionOrNull()
                        val errorMessage = exception?.message ?: "Unknown error"
                        android.util.Log.e("FirestoreMainActivity", "✗ Failed to send password reset email")
                        android.util.Log.e("FirestoreMainActivity", "Error type: ${exception?.javaClass?.simpleName}")
                        android.util.Log.e("FirestoreMainActivity", "Error message: $errorMessage")
                        android.util.Log.e("FirestoreMainActivity", "Stack trace:", exception)
                        
                        // Provide user-friendly error messages
                        val friendlyMessage = when {
                            errorMessage.contains("no user record", ignoreCase = true) || 
                            errorMessage.contains("user not found", ignoreCase = true) -> 
                                "No Firebase Auth account found with email: $email. The account may need to be recreated."
                            errorMessage.contains("network", ignoreCase = true) -> 
                                "Network error. Please check your internet connection and try again."
                            errorMessage.contains("too many", ignoreCase = true) -> 
                                "Too many reset attempts. Please try again later."
                            else -> 
                                "Failed to send reset email: $errorMessage. Please contact support if this persists."
                        }
                        
                        this@FirestoreMainActivity.accessibleToast(friendlyMessage, Toast.LENGTH_LONG)
                        voiceFeedback.speak(friendlyMessage, checkSettings = true)
                        hapticFeedback.vibrateError()
                        android.util.Log.d("FirestoreMainActivity", "=== PASSWORD RESET FAILED ===")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("FirestoreMainActivity", "Exception sending password reset: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    this@FirestoreMainActivity.accessibleToast(
                        "Failed to send reset email: ${e.message}",
                        Toast.LENGTH_LONG
                    )
                    voiceFeedback.speak("Failed to send reset email. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }
    
    private fun accessibleToast(message: String, duration: Int = Toast.LENGTH_SHORT) { // T3
        Toast.makeText(this, message, duration).show()
        StatusAnnouncer.announce(this, message)
    }
    
    private fun setupAccessibility() {
        // Enhanced content descriptions
        etUsername.contentDescription = "Username, required field"
        etPassword.contentDescription = "Password, required field"
        btnLogin.contentDescription = "Login button"
        btnRegister.contentDescription = "Register new account"
        ivAccessibilityMenu.contentDescription = "Accessibility settings menu"
        
        // Set up focus order for keyboard navigation
        etUsername.nextFocusDownId = etPassword.id
        etPassword.nextFocusDownId = btnLogin.id
        btnLogin.nextFocusDownId = btnRegister.id
        
        // Announce page load for screen readers
        voiceFeedback.speak("Login screen loaded. Enter your username and password to sign in.", checkSettings = true)
    }
    
}
