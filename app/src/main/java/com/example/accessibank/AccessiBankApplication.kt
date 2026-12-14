package com.example.accessibank

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class AccessiBankApplication : Application() {
    
    override fun onCreate() {
        super.onCreate()
        
        // High contrast takes precedence over dark mode
        // High contrast theme is applied per-activity in BaseActivity
        // But we still need to set dark mode globally if high contrast is off
        val highContrast = AccessibilityActivity.getHighContrast(this)
        if (!highContrast) {
            // Only apply dark mode if high contrast is not enabled
            val darkMode = AccessibilityActivity.getDarkMode(this)
            if (darkMode) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
        }
    }
}
