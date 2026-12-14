package com.example.accessibank

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.accessibank.accessibility.TextSpacingApplier
import com.example.accessibank.security.InactivityManager
import com.example.accessibank.session.SessionManager

open class BaseActivity : AppCompatActivity() {
    
    companion object {
        // Track number of activities currently in started state
        private var activityReferences = 0
        private var isActivityChangingConfigurations = false
    }
    
    // Inactivity timeout manager
    private var inactivityManager: InactivityManager? = null
    
    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration)
        // Apply saved font scale from accessibility settings
        val fontScale = AccessibilityActivity.getFontScale(newBase)
        config.fontScale = fontScale
        val ctx = newBase.createConfigurationContext(config)
        super.attachBaseContext(ctx)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply theme BEFORE super.onCreate()
        applyThemeBeforeSetContentView()
        super.onCreate(savedInstanceState)
        applyReduceMotionIfNeeded()
    }

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        applyAccessibilityTextPreferences() // T1
    }

    override fun setContentView(view: View?) {
        super.setContentView(view)
        applyAccessibilityTextPreferences()
    }

    override fun setContentView(view: View?, params: ViewGroup.LayoutParams?) {
        super.setContentView(view, params)
        applyAccessibilityTextPreferences()
    }
    
    private fun applyThemeBeforeSetContentView() {
        // High contrast takes precedence over dark mode
        val highContrast = AccessibilityActivity.getHighContrast(this)
        android.util.Log.d("BaseActivity", "applyThemeBeforeSetContentView - highContrast: $highContrast")
        if (highContrast) {
            android.util.Log.d("BaseActivity", "Applying HIGH CONTRAST theme")
            // Force light mode base, then apply HC theme on top
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO)
            setTheme(R.style.Theme_AccessiBank_HighContrast)
        } else {
            // Only apply dark mode if high contrast is not enabled
            val darkMode = AccessibilityActivity.getDarkMode(this)
            android.util.Log.d("BaseActivity", "applyThemeBeforeSetContentView - darkMode: $darkMode")
            if (darkMode) {
                android.util.Log.d("BaseActivity", "Applying DARK MODE theme")
                androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES)
                setTheme(R.style.Theme_AccessiBank_Dark)
            } else {
                android.util.Log.d("BaseActivity", "Applying LIGHT MODE theme")
                androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO)
                setTheme(R.style.Theme_AccessiBank_Light)
            }
        }
    }

    private fun applyReduceMotionIfNeeded() {
        if (AccessibilityActivity.isReduceMotionEnabled(this)) {
            window.setWindowAnimations(0)
        }
    }

    override fun onStart() {
        super.onStart()
        
        ++activityReferences
        
        android.util.Log.d("BaseActivity", "${this.javaClass.simpleName}.onStart() - activityReferences: $activityReferences")
        
        // Initialize inactivity manager for security timeout
        initializeInactivityManager()
        
        // PIN check is NOT done here - it's only done in specific entry activities
        // Dashboard checks PIN in its onCreate, which is the right place
    }
    
    override fun onResume() {
        super.onResume()
        
        // Resume inactivity timer when activity resumes
        inactivityManager?.resumeInactivityTimer()
        applyReduceMotionIfNeeded()
        applyAccessibilityTextPreferences()
    }
    
    override fun onStop() {
        super.onStop()
        
        // Pause inactivity timer when activity stops
        inactivityManager?.pauseInactivityTimer()
        
        isActivityChangingConfigurations = isChangingConfigurations
        
        --activityReferences
        
        // Safeguard: ensure activityReferences doesn't go negative
        if (activityReferences < 0) {
            android.util.Log.e("BaseActivity", "ERROR: activityReferences went negative! Resetting to 0")
            activityReferences = 0
        }
        
        android.util.Log.d("BaseActivity", "${this.javaClass.simpleName}.onStop() - activityReferences: $activityReferences, isChangingConfigurations: $isActivityChangingConfigurations, isFinishing: $isFinishing")
        
        if (activityReferences == 0 && !isActivityChangingConfigurations) {
            // App went to background - only clear PIN if this is a real backgrounding
            android.util.Log.w("BaseActivity", "CRITICAL: All activities stopped - App went to background - clearing PIN")
            
            if (this !is PinEntryActivity && this !is PinSetupActivity && this !is FirestoreMainActivity && this !is FirestoreRegisterActivity) {
                val session = SessionManager(this)
                session.clearPinAuthentication()
                android.util.Log.w("BaseActivity", "PIN authentication cleared")
            }
        } else {
            android.util.Log.d("BaseActivity", "Activity stopped but app still has $activityReferences active activities - NOT clearing PIN")
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        
        // Clean up inactivity manager
        inactivityManager?.cleanup()
        inactivityManager = null
    }
    
    /**
     * Initializes the inactivity manager for security timeout
     */
    private fun initializeInactivityManager() {
        try {
            // Only initialize for activities that should have inactivity timeout
            // Skip login, register, and PIN entry activities
            if (this is PinEntryActivity || 
                this is PinSetupActivity || 
                this is FirestoreMainActivity || 
                this is FirestoreRegisterActivity) {
                android.util.Log.d("BaseActivity", "Skipping inactivity manager for ${this.javaClass.simpleName}")
                return
            }
            
            // Clean up existing manager if any
            inactivityManager?.cleanup()
            
            // Create new inactivity manager
            inactivityManager = InactivityManager(this)
            android.util.Log.d("BaseActivity", "Inactivity manager initialized for ${this.javaClass.simpleName}")
            
        } catch (e: Exception) {
            android.util.Log.e("BaseActivity", "Failed to initialize inactivity manager", e)
        }
    }
    
    /**
     * Pauses the inactivity timer (useful when showing other dialogs)
     */
    protected fun pauseInactivityTimer() {
        inactivityManager?.pauseInactivityTimer()
    }
    
    /**
     * Resumes the inactivity timer
     */
    protected fun resumeInactivityTimer() {
        inactivityManager?.resumeInactivityTimer()
    }
    
    /**
     * Shows the inactivity dialog immediately (testing only).
     */
    protected fun showInactivityDialogNowForTesting() {
        inactivityManager?.showDialogNowForTesting()
    }

    private fun applyAccessibilityTextPreferences() {
        val root = findViewById<ViewGroup?>(android.R.id.content)
        TextSpacingApplier.apply(root, this) // T1/T9
    }
}
