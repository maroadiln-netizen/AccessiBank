package com.example.accessibank

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.Toast
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.session.SessionManager
import com.example.accessibank.utils.FingerprintUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : BaseActivity() {
    
    companion object {
        private const val PREFS_NAME = "settings_prefs"
        private const val KEY_PUSH_NOTIFICATIONS = "push_notifications_enabled"
        private const val KEY_FINGERPRINT_ENABLED = "fingerprint_enabled"
        
        fun getPushNotificationsEnabled(context: android.content.Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            return prefs.getBoolean(KEY_PUSH_NOTIFICATIONS, true)
        }
        
        fun getFingerprintEnabled(context: android.content.Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            return prefs.getBoolean(KEY_FINGERPRINT_ENABLED, true)
        }
    }
    
    private lateinit var prefs: SharedPreferences
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    private var isLockToggleProcessing = false
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Initialize SharedPreferences
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        val ivBack: android.widget.ImageView = findViewById(R.id.ivBack)
        val btnAccessibility: LinearLayout = findViewById(R.id.btnAccessibility)
        val btnReportProblem: LinearLayout = findViewById(R.id.btnReportProblem)
        val switchPushNotifications: Switch = findViewById(R.id.switchPushNotifications)
        val switchFingerprint: Switch = findViewById(R.id.switchFingerprint)
        val switchAccountLock: Switch = findViewById(R.id.switchAccountLock)
        val fingerprintSection: LinearLayout = findViewById(R.id.fingerprintSection)

        // Always show fingerprint option, but check availability when toggling
        val fingerprintAvailable = FingerprintUtils.isFingerprintAvailable(this)
        android.util.Log.d("SettingsActivity", "Fingerprint availability: $fingerprintAvailable")
        if (!fingerprintAvailable) {
            android.util.Log.d("SettingsActivity", "Fingerprint not available: ${FingerprintUtils.getFingerprintUnavailableMessage(this)}")
        }

        // Load current settings
        loadCurrentSettings(switchPushNotifications, switchFingerprint, fingerprintAvailable)
        switchAccountLock.isChecked = SessionManager(this).isAccountLocked()

        ivBack.setOnClickListener {
            finish()
        }

        btnAccessibility.setOnClickListener {
            voiceFeedback.speak("Opening accessibility settings", checkSettings = true)
            startActivity(Intent(this, AccessibilityActivity::class.java))
        }

        btnReportProblem.setOnClickListener {
            voiceFeedback.speak("Opening support form", checkSettings = true)
            startActivity(Intent(this, SupportActivity::class.java))
        }

        // Handle push notifications toggle
        switchPushNotifications.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_PUSH_NOTIFICATIONS, isChecked).apply()
            
            // Also save to Firestore so Cloud Functions can check it
            savePushNotificationSettingToFirestore(isChecked)
            
            val message = "Push notifications ${if (isChecked) "enabled" else "disabled"}"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) hapticFeedback.vibrateSuccess()
        }

        // Handle fingerprint toggle - always show option but check availability when toggling
        switchFingerprint.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                // User is trying to enable fingerprint - check if it's available
                val currentFingerprintAvailable = FingerprintUtils.isFingerprintAvailable(this)
                if (!currentFingerprintAvailable) {
                    // Fingerprint not available - revert switch and show message
                    switchFingerprint.isChecked = false
                    val unavailableMessage = FingerprintUtils.getFingerprintUnavailableMessage(this)
                    Toast.makeText(this, unavailableMessage, Toast.LENGTH_LONG).show()
                    voiceFeedback.speak(unavailableMessage, checkSettings = true)
                    hapticFeedback.vibrateError()
                    
                    // Log detailed status for debugging
                    android.util.Log.d("SettingsActivity", "Fingerprint status: ${FingerprintUtils.getFingerprintStatus(this)}")
                    return@setOnCheckedChangeListener
                }
            }
            
            // Fingerprint is available or user is disabling it
            prefs.edit().putBoolean(KEY_FINGERPRINT_ENABLED, isChecked).apply()
            val message = "Fingerprint login ${if (isChecked) "enabled" else "disabled"}"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) hapticFeedback.vibrateSuccess() else hapticFeedback.vibrateButtonPress()
            
            // Log status change
            android.util.Log.d("SettingsActivity", "Fingerprint setting changed to: $isChecked")
        }

        // TEMP-DURESS: Manual account lock toggle for testing the flow
        switchAccountLock.setOnCheckedChangeListener { _, isChecked ->
            if (isLockToggleProcessing) return@setOnCheckedChangeListener
            val session = SessionManager(this)
            val userId = session.getSessionUserIdString()
            if (userId == null) {
                Toast.makeText(this, "Session expired. Please log in again.", Toast.LENGTH_SHORT).show()
                switchAccountLock.isChecked = !isChecked
                return@setOnCheckedChangeListener
            }
            isLockToggleProcessing = true
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    if (isChecked) {
                        DuressSecurityHelper.lockAccount(this@SettingsActivity, userId, "settings_toggle")
                    } else {
                        DuressSecurityHelper.unlockAccount(this@SettingsActivity, userId, "settings_toggle")
                    }
                    withContext(Dispatchers.Main) {
                        isLockToggleProcessing = false
                        val message = if (isChecked) {
                            "Account locked for testing"
                        } else {
                            "Account unlocked"
                        }
                        Toast.makeText(this@SettingsActivity, message, Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak(message, checkSettings = true)
                        if (isChecked) hapticFeedback.vibrateNotification() else hapticFeedback.vibrateSuccess()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        isLockToggleProcessing = false
                        switchAccountLock.isChecked = !isChecked
                        Toast.makeText(this@SettingsActivity, "Failed to update lock state: ${e.message}", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Failed to update account lock", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                }
            }
        }
        
        // Debug: Long press fingerprint section to show detailed status
        fingerprintSection.setOnLongClickListener {
            val status = FingerprintUtils.getFingerprintStatus(this)
            val available = FingerprintUtils.isFingerprintAvailable(this)
            val message = "Fingerprint Status: $status\nAvailable: $available"
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            voiceFeedback.speak("Fingerprint status: $status", checkSettings = true)
            android.util.Log.d("SettingsActivity", "Fingerprint debug info: $message")
            true
        }
    }
    
    private fun loadCurrentSettings(switchPushNotifications: Switch, switchFingerprint: Switch, fingerprintAvailable: Boolean) {
        // Load push notifications setting (default: enabled)
        val pushNotificationsEnabled = prefs.getBoolean(KEY_PUSH_NOTIFICATIONS, true)
        switchPushNotifications.isChecked = pushNotificationsEnabled
        
        // Load fingerprint setting - always load, but only enable if available
        val fingerprintEnabled = prefs.getBoolean(KEY_FINGERPRINT_ENABLED, false)
        switchFingerprint.isChecked = fingerprintEnabled && fingerprintAvailable
        
        // If fingerprint was previously enabled but is no longer available, save the disabled state
        if (fingerprintEnabled && !fingerprintAvailable) {
            prefs.edit().putBoolean(KEY_FINGERPRINT_ENABLED, false).apply()
        }
    }
    
    
    private fun savePushNotificationSettingToFirestore(enabled: Boolean) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val session = com.example.accessibank.session.SessionManager(this@SettingsActivity)
                val userId = session.getSessionUserIdString()
                
                if (userId != null) {
                    val userRepo = FirestoreServiceLocator.userRepository
                    userRepo.updateUserField(userId, "pushNotificationsEnabled", enabled)
                    
                    withContext(Dispatchers.Main) {
                        android.util.Log.d("SettingsActivity", "Push notification setting saved to Firestore: $enabled")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    android.util.Log.e("SettingsActivity", "Failed to save push notification setting to Firestore", e)
                }
            }
        }
    }
}
