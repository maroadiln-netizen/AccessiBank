package com.example.accessibank.accessibility

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.accessibank.AccessibilityActivity

class HapticFeedbackHelper(private val context: Context) {
    
    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }
    
    private fun vibrate(pattern: LongArray) {
        if (!AccessibilityActivity.getHapticFeedback(context)) {
            return
        }
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, -1)
            }
            Log.d("HapticFeedback", "Vibration triggered")
        } catch (e: Exception) {
            Log.e("HapticFeedback", "Vibration failed: ${e.message}")
        }
    }
    
    /**
     * Single short vibration for success
     */
    fun vibrateSuccess() {
        vibrate(longArrayOf(0, 100))
    }
    
    /**
     * Double vibration for failure/error
     */
    fun vibrateError() {
        vibrate(longArrayOf(0, 100, 50, 100))
    }
    
    /**
     * Pattern vibration for money received
     */
    fun vibrateMoneyReceived() {
        vibrate(longArrayOf(0, 50, 50, 50, 50, 200))
    }
    
    /**
     * Single medium vibration for money sent
     */
    fun vibrateMoneySent() {
        vibrate(longArrayOf(0, 150))
    }
    
    /**
     * Very short vibration for button presses
     */
    fun vibrateButtonPress() {
        if (!AccessibilityActivity.getHapticFeedback(context)) {
            return
        }
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(10)
            }
        } catch (e: Exception) {
            Log.e("HapticFeedback", "Button vibration failed: ${e.message}")
        }
    }
    
    /**
     * Long vibration for notifications
     */
    fun vibrateNotification() {
        vibrate(longArrayOf(0, 300, 100, 300))
    }
}











































