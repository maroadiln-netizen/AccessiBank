package com.example.accessibank

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.view.LayoutInflater
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import kotlin.system.exitProcess

class AccessibilityActivity : BaseActivity() {
    
    companion object {
        private const val PREFS_NAME = "AccessibilityPrefs"
        private const val KEY_FONT_SCALE = "fontScale"
        private const val KEY_HIGH_CONTRAST = "highContrast"
        private const val KEY_DARK_MODE = "darkMode"
        private const val KEY_VOICE_FEEDBACK = "voiceFeedback"
        private const val KEY_HAPTIC_FEEDBACK = "hapticFeedback"
        private const val KEY_SENSITIVE_VOICE = "sensitiveVoiceFeedback"
        // T1 - Text spacing preferences (WCAG 1.4.12)
        private const val KEY_TEXT_SPACING_ENABLED = "textSpacingEnabled"
        private const val KEY_LINE_SPACING_MULTIPLIER = "lineSpacingMultiplier"
        private const val KEY_PARAGRAPH_SPACING_MULTIPLIER = "paragraphSpacingMultiplier"
        private const val KEY_LETTER_SPACING = "letterSpacing"
        // T9 - Reduce motion preference
        private const val KEY_REDUCE_MOTION = "reduceMotion"
        // T4 - pending announcement
        private const val KEY_PENDING_THEME_ANNOUNCEMENT = "pendingThemeAnnouncement"
        
        fun getFontScale(context: Context): Float {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getFloat(KEY_FONT_SCALE, 1.0f)
        }
        
        fun getHighContrast(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val highContrast = prefs.getBoolean(KEY_HIGH_CONTRAST, false)
            android.util.Log.d("AccessibilityActivity", "getHighContrast: $highContrast")
            return highContrast
        }
        
        fun getDarkMode(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_DARK_MODE, false)
        }
        
        fun getVoiceFeedback(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_VOICE_FEEDBACK, false)
        }
        
        fun getHapticFeedback(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true) // Enabled by default
        }

        fun isSensitiveVoiceFeedbackAllowed(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_SENSITIVE_VOICE, true)
        }

        fun setPendingThemeAnnouncement(context: Context, message: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_PENDING_THEME_ANNOUNCEMENT, message).apply()
        }

        fun consumePendingThemeAnnouncement(context: Context): String? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val message = prefs.getString(KEY_PENDING_THEME_ANNOUNCEMENT, null)
            if (message != null) {
                prefs.edit().remove(KEY_PENDING_THEME_ANNOUNCEMENT).apply()
            }
            return message
        }

        fun isReduceMotionEnabled(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_REDUCE_MOTION, false)
        }

        fun isTextSpacingEnabled(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_TEXT_SPACING_ENABLED, false)
        }

        fun getLineSpacingMultiplier(context: Context): Float {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getFloat(KEY_LINE_SPACING_MULTIPLIER, 1.0f)
        }

        fun getParagraphSpacingMultiplier(context: Context): Float {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getFloat(KEY_PARAGRAPH_SPACING_MULTIPLIER, 1.0f)
        }

        fun getLetterSpacing(context: Context): Float {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getFloat(KEY_LETTER_SPACING, 0.0f)
        }
    }
    
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    private val darkModeRecreateHandler = android.os.Handler(android.os.Looper.getMainLooper()) // T4
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_accessibility)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        val ivBack: android.widget.ImageView = findViewById(R.id.ivBack)
        val seek: SeekBar = findViewById(R.id.seekFont)
        val lblScale: TextView = findViewById(R.id.lblFontScale)
        val switchHighContrast: SwitchCompat = findViewById(R.id.switchHighContrast)
        val switchDarkMode: SwitchCompat = findViewById(R.id.switchDarkMode)
        val switchVoiceFeedback: SwitchCompat = findViewById(R.id.switchVoiceFeedback)
        val switchSensitiveVoice: SwitchCompat = findViewById(R.id.switchSensitiveVoice)
        val switchHapticFeedback: SwitchCompat = findViewById(R.id.switchHapticFeedback)
        val switchReduceMotion: SwitchCompat = findViewById(R.id.switchReduceMotion)
        val btnTestVoiceFeedback: android.widget.Button = findViewById(R.id.btnTestVoiceFeedback)
        val switchTextSpacing: SwitchCompat = findViewById(R.id.switchTextSpacing) // T1
        val lblTextSpacing: TextView = findViewById(R.id.lblTextSpacing)

        ivBack.setOnClickListener {
            finish()
        }

        // Load saved settings
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureTextSpacingDefaults(prefs)
        val savedScale = prefs.getFloat(KEY_FONT_SCALE, 1.0f)
        val savedContrast = prefs.getBoolean(KEY_HIGH_CONTRAST, false)
        val savedDarkMode = prefs.getBoolean(KEY_DARK_MODE, false)
        val savedVoiceFeedback = prefs.getBoolean(KEY_VOICE_FEEDBACK, false)
        val savedSensitiveVoice = prefs.getBoolean(KEY_SENSITIVE_VOICE, true)
        val savedHapticFeedback = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
        val textSpacingEnabled = prefs.getBoolean(KEY_TEXT_SPACING_ENABLED, false)
        val reduceMotionEnabled = prefs.getBoolean(KEY_REDUCE_MOTION, false)

        // Initialize with saved values
        seek.max = 115 // maps ~0.85 to 2.00 (115 steps: 0.85 + 1.15 = 2.00)
        val progress = ((savedScale - 0.85f) * 100).toInt()
        seek.progress = progress
        lblScale.text = String.format("Font scale: %.2fx", savedScale)
        switchHighContrast.isChecked = savedContrast
        switchDarkMode.isChecked = savedDarkMode
        switchVoiceFeedback.isChecked = savedVoiceFeedback
        switchSensitiveVoice.isChecked = savedSensitiveVoice
        switchHapticFeedback.isChecked = savedHapticFeedback
        switchTextSpacing.isChecked = textSpacingEnabled // T1
        switchReduceMotion.isChecked = reduceMotionEnabled
        updateTextSpacingDescription(lblTextSpacing, textSpacingEnabled)

        // Font Scale - Apply and save on change with debouncing
        var recreateHandler: android.os.Handler? = null
        var recreateRunnable: Runnable? = null
        
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val scale = 0.85f + (progress / 100f)
                lblScale.text = String.format("Font scale: %.2fx", scale)
                
                if (fromUser) {
                    // Save immediately
                    prefs.edit().putFloat(KEY_FONT_SCALE, scale).apply()
                    
                    // Cancel any pending recreation
                    recreateRunnable?.let { recreateHandler?.removeCallbacks(it) }
                    
                    // Create new handler and runnable for debounced recreation
                    recreateHandler = android.os.Handler(android.os.Looper.getMainLooper())
                    recreateRunnable = Runnable {
                        Toast.makeText(this@AccessibilityActivity, "Font scale updated", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Font scale set to ${String.format("%.2f", scale)} times", checkSettings = true)
                        recreate()
                    }
                    
                    // Schedule recreation after 500ms delay (debouncing)
                    recreateRunnable?.let { recreateHandler?.postDelayed(it, 500) }
                }
            }
            
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                // Cancel any pending recreation when user starts dragging
                recreateRunnable?.let { recreateHandler?.removeCallbacks(it) }
            }
            
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                // Apply changes immediately when user stops dragging
                val progress = seekBar?.progress ?: 0
                val scale = 0.85f + (progress / 100f)
                
                // Cancel any pending recreation
                recreateRunnable?.let { recreateHandler?.removeCallbacks(it) }
                
                // Apply immediately
                Toast.makeText(this@AccessibilityActivity, "Font scale updated", Toast.LENGTH_SHORT).show()
                voiceFeedback.speak("Font scale set to ${String.format("%.2f", scale)} times", checkSettings = true)
                recreate()
            }
        })

        // High Contrast - Apply and save immediately
        switchHighContrast.setOnCheckedChangeListener { _, isChecked ->
            // Show restart dialog before applying changes
            showRestartDialog(isChecked)
        }

        // Dark Mode - Apply and save immediately
        switchDarkMode.setOnCheckedChangeListener { _, isChecked -> // T4
            prefs.edit().putBoolean(KEY_DARK_MODE, isChecked).apply()
            
            // Apply the theme change immediately
            if (isChecked) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            
            val message = if (isChecked) "Dark Mode enabled" else "Dark Mode disabled"
            setPendingThemeAnnouncement(this, message) // T4
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) hapticFeedback.vibrateSuccess()
            
            // Delay recreation slightly so the TTS message isn't interrupted
            darkModeRecreateHandler.removeCallbacksAndMessages(null) // T4
            darkModeRecreateHandler.postDelayed({ recreate() }, 700) // T4
        }

        // Voice Feedback - Apply and save immediately
        switchVoiceFeedback.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_VOICE_FEEDBACK, isChecked).apply()
            val message = if (isChecked) "Voice Feedback enabled" else "Voice Feedback disabled"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            hapticFeedback.vibrateSuccess()
            
            // Test voice feedback immediately when enabled
            if (isChecked) {
                // Delay the voice feedback test to ensure TTS has time to initialize
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    voiceFeedback.speakTest("Voice feedback is now enabled. You will hear announcements for transactions and important events.")
                }, 500)
            } else {
                // When disabling, speak without checking settings (last announcement)
                voiceFeedback.speakTest("Voice feedback disabled")
            }
        }

        switchSensitiveVoice.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_SENSITIVE_VOICE, isChecked).apply()
            val message = if (isChecked) "Sensitive voice prompts enabled" else "Sensitive voice prompts hidden"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) {
                hapticFeedback.vibrateSuccess()
            } else {
                hapticFeedback.vibrateButtonPress()
            }
        }

        // Haptic Feedback - Apply and save immediately
        switchHapticFeedback.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, isChecked).apply()
            val message = if (isChecked) "Haptic Feedback enabled" else "Haptic Feedback disabled"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) {
                // Test haptic immediately when enabled
                hapticFeedback.vibrateSuccess()
            }
        }

        // Text Spacing (T1)
        switchTextSpacing.setOnCheckedChangeListener { _, isChecked -> // T1
            applyTextSpacingPreferences(isChecked)
            updateTextSpacingDescription(lblTextSpacing, isChecked)
            val message = if (isChecked) "Text spacing enabled" else "Text spacing disabled"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) {
                hapticFeedback.vibrateSuccess()
            }
            recreate()
        }

        switchReduceMotion.setOnCheckedChangeListener { _, isChecked -> // T9
            prefs.edit().putBoolean(KEY_REDUCE_MOTION, isChecked).apply()
            val message = if (isChecked) "Reduce motion enabled" else "Reduce motion disabled"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            voiceFeedback.speak(message, checkSettings = true)
            if (isChecked) hapticFeedback.vibrateButtonPress() else hapticFeedback.vibrateSuccess()
        }
        
        // Test Voice Feedback Button
        btnTestVoiceFeedback.setOnClickListener {
            // Show a toast first
            Toast.makeText(this, "Testing voice feedback...", Toast.LENGTH_SHORT).show()
            
            // Test voice feedback (force speak without checking settings)
            voiceFeedback.speakTest("Voice feedback test. This is how you will hear transaction confirmations and important announcements.")
            hapticFeedback.vibrateSuccess()
        }
    }
    
    private fun ensureTextSpacingDefaults(prefs: android.content.SharedPreferences) { // T1
        if (!prefs.contains(KEY_LINE_SPACING_MULTIPLIER)) {
            prefs.edit()
                .putFloat(KEY_LINE_SPACING_MULTIPLIER, 1.0f)
                .putFloat(KEY_PARAGRAPH_SPACING_MULTIPLIER, 1.0f)
                .putFloat(KEY_LETTER_SPACING, 0.0f)
                .apply()
        }
    }

    private fun applyTextSpacingPreferences(enable: Boolean) { // T1
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lineMultiplier = if (enable) 1.5f else 1.0f
        val paragraphMultiplier = if (enable) 2.0f else 1.0f
        val letterSpacing = if (enable) 0.12f else 0.0f
        prefs.edit()
            .putBoolean(KEY_TEXT_SPACING_ENABLED, enable)
            .putFloat(KEY_LINE_SPACING_MULTIPLIER, lineMultiplier)
            .putFloat(KEY_PARAGRAPH_SPACING_MULTIPLIER, paragraphMultiplier)
            .putFloat(KEY_LETTER_SPACING, letterSpacing)
            .apply()
    }

    private fun updateTextSpacingDescription(label: TextView, enabled: Boolean) { // T1
        label.text = if (enabled) {
            "Line height 1.5x, paragraphs 2x, letter spacing 0.12 em"
        } else {
            "Applies WCAG 2.1 recommended spacing for readability"
        }
    }
    
    private fun showRestartDialog(enableHighContrast: Boolean) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_restart_app, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogMessage = dialogView.findViewById<TextView>(R.id.tvDialogMessage)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)
        val btnRestart = dialogView.findViewById<Button>(R.id.btnRestart)

        val modeName = if (enableHighContrast) "High Contrast mode" else "Normal mode"
        tvDialogTitle.text = "Restart Required"
        tvDialogMessage.text = "To apply $modeName to all screens, the app needs to restart. Your session will be preserved."

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        btnCancel.setOnClickListener {
            // Revert the switch state without triggering the listener
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val currentState = prefs.getBoolean(KEY_HIGH_CONTRAST, false)
            findViewById<SwitchCompat>(R.id.switchHighContrast).setOnCheckedChangeListener(null)
            findViewById<SwitchCompat>(R.id.switchHighContrast).isChecked = currentState
            
            // Re-attach the listener
            findViewById<SwitchCompat>(R.id.switchHighContrast).setOnCheckedChangeListener { _, isChecked ->
                showRestartDialog(isChecked)
            }
            
            dialog.dismiss()
        }

        btnRestart.setOnClickListener {
            // Save the new setting
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_HIGH_CONTRAST, enableHighContrast).apply()
            
            // Force immediate save to ensure it's persisted before restart
            prefs.edit().commit()
            
            val message = if (enableHighContrast) "High Contrast enabled" else "High Contrast disabled"
            voiceFeedback.speak("$message. Restarting app now", checkSettings = true)
            hapticFeedback.vibrateSuccess()
            
            dialog.dismiss()
            
            // Restart the entire app
            restartApp()
        }

        // Show dialog
        dialog.show()
        
        // Voice feedback for the dialog - use speakTest to ensure it works in all modes
        voiceFeedback.speakTest("Restart required to apply $modeName. Choose Cancel or Restart Now")
    }
    
    private fun restartApp() {
        // Get the launch intent for the main activity
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        
        // Start the app again
        startActivity(intent)
        
        // Kill the current process to ensure clean restart
        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}



