package com.example.accessibank.security

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import com.example.accessibank.BaseActivity
import com.example.accessibank.FirestoreMainActivity
import com.example.accessibank.PinEntryActivity
import com.example.accessibank.R
import com.example.accessibank.session.SessionManager

/**
 * Manages user inactivity timeout for security purposes.
 * Shows a dialog after 5 minutes of inactivity asking "Are you still there?"
 */
class InactivityManager(private val activity: Activity) {
    
    companion object {
        private const val TAG = "InactivityManager"
        private const val INACTIVITY_TIMEOUT_MS = 5 * 60 * 1000L // 5 minutes
        private const val DIALOG_TIMEOUT_MS = 30 * 1000L // 30 seconds for dialog response
        private const val RESET_DELAY_MS = 100L // Small delay to prevent rapid resets
    }
    
    private var inactivityHandler: Handler? = null
    private var inactivityRunnable: Runnable? = null
    private var dialogCountdownHandler: Handler? = null
    private var dialogCountdownRunnable: Runnable? = null
    private var isDialogShowing = false
    private var lastActivityTime = System.currentTimeMillis()
    private var countdownSeconds = 30
    
    // Touch listener to detect user activity
    private val activityListener = View.OnTouchListener { _, _ ->
        resetInactivityTimer()
        false // Don't consume the event
    }
    
    init {
        Log.d(TAG, "InactivityManager initialized for ${activity.javaClass.simpleName}")
        startInactivityTimer()
    }
    
    /**
     * Starts the inactivity timer
     */
    fun startInactivityTimer() {
        Log.d(TAG, "Starting inactivity timer")
        stopInactivityTimer() // Stop any existing timer
        
        inactivityHandler = Handler(Looper.getMainLooper())
        inactivityRunnable = Runnable {
            if (!isDialogShowing) {
                Log.w(TAG, "Inactivity timeout reached - showing security dialog")
                showInactivityDialog()
            }
        }
        
        // Set up touch listener on the activity's root view
        setupActivityListener()
        
        // Schedule the timeout
        scheduleTimeout()
    }
    
    /**
     * Stops the inactivity timer
     */
    fun stopInactivityTimer() {
        Log.d(TAG, "Stopping inactivity timer")
        inactivityRunnable?.let { runnable ->
            inactivityHandler?.removeCallbacks(runnable)
        }
        stopDialogCountdown()
        inactivityHandler = null
        inactivityRunnable = null
    }
    
    /**
     * Resets the inactivity timer when user activity is detected
     */
    fun resetInactivityTimer() {
        if (isDialogShowing) {
            Log.d(TAG, "Dialog is showing - not resetting timer")
            return
        }
        
        lastActivityTime = System.currentTimeMillis()
        Log.d(TAG, "User activity detected - resetting timer")
        
        // Remove existing callback and schedule new one
        inactivityRunnable?.let { runnable ->
            inactivityHandler?.removeCallbacks(runnable)
        }
        scheduleTimeout()
    }
    
    /**
     * Schedules the timeout callback
     */
    private fun scheduleTimeout() {
        inactivityRunnable?.let { runnable ->
            inactivityHandler?.postDelayed(runnable, INACTIVITY_TIMEOUT_MS)
            Log.d(TAG, "Inactivity timeout scheduled for ${INACTIVITY_TIMEOUT_MS}ms")
        }
    }
    
    /**
     * Sets up touch listener on the activity's root view
     */
    private fun setupActivityListener() {
        try {
            val rootView = activity.findViewById<View>(android.R.id.content)
            rootView?.setOnTouchListener(activityListener)
            Log.d(TAG, "Activity listener set up on root view")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set up activity listener", e)
        }
    }
    
    /**
     * Shows the inactivity timeout dialog
     */
    private fun showInactivityDialog() {
        if (isDialogShowing) {
            Log.d(TAG, "Dialog already showing - ignoring")
            return
        }
        
        isDialogShowing = true
        countdownSeconds = 30
        Log.w(TAG, "Showing inactivity timeout dialog")
        
        try {
            val inflater = LayoutInflater.from(activity)
            val dialogView = inflater.inflate(R.layout.dialog_inactivity_timeout, null)
            
            val tvMessage = dialogView.findViewById<TextView>(R.id.tvInactivityMessage)
            val tvTimeoutMessage = dialogView.findViewById<TextView>(R.id.tvTimeoutMessage)
            val btnYes = dialogView.findViewById<Button>(R.id.btnYes)
            val btnNo = dialogView.findViewById<Button>(R.id.btnNo)
            
            // Create dialog
            val dialog = AlertDialog.Builder(activity)
                .setView(dialogView)
                .setCancelable(false) // Prevent dismissing by back button
                .create()
            
            // Set up button listeners
            btnYes.setOnClickListener {
                Log.d(TAG, "User confirmed they are still there")
                stopDialogCountdown()
                dialog.dismiss()
                onUserConfirmed()
            }
            
            btnNo.setOnClickListener {
                Log.w(TAG, "User confirmed they are not there - logging out")
                stopDialogCountdown()
                dialog.dismiss()
                onUserDenied()
            }
            
            // Show dialog
            dialog.show()
            
            // Apply theme-aware styling to buttons
            applyThemeToDialogButtons(btnYes, btnNo)
            
            // Start countdown (update message instead of button text)
            startDialogCountdown(tvTimeoutMessage, dialog)
            
            // Announce dialog for accessibility
            tvMessage.announceForAccessibility("Session timeout: Are you still there? Please select Yes or No within 30 seconds")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show inactivity dialog", e)
            isDialogShowing = false
        }
    }
    
    /**
     * Applies theme-aware styling to dialog buttons
     */
    private fun applyThemeToDialogButtons(btnYes: Button, btnNo: Button) {
        try {
            // Use theme-provided attributes from layout; no hardcoded colors.
            // This ensures:
            // - Light/Dark: white text
            // - High Contrast: black text
            Log.d(TAG, "Dialog buttons use theme attributes for colors")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply theme styling to buttons", e)
        }
    }
    
    /**
     * Called when user confirms they are still there
     */
    private fun onUserConfirmed() {
        Log.d(TAG, "User confirmed presence - continuing session")
        isDialogShowing = false
        
        // Reset the timer
        resetInactivityTimer()
        
        // Provide haptic feedback
        if (activity is BaseActivity) {
            try {
                val hapticHelper = com.example.accessibank.accessibility.HapticFeedbackHelper(activity)
                hapticHelper.vibrateSuccess()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to provide haptic feedback", e)
            }
        }
    }
    
    /**
     * Called when user denies they are still there
     */
    private fun onUserDenied() {
        Log.w(TAG, "User denied presence - redirecting to PIN page")
        isDialogShowing = false

        // Redirect to PIN entry (do not destroy entire session; only require PIN)
        redirectToPinPage()
    }
    
    /**
     * Pauses the inactivity timer (useful when showing other dialogs)
     */
    fun pauseInactivityTimer() {
        Log.d(TAG, "Pausing inactivity timer")
        stopInactivityTimer()
    }
    
    /**
     * Resumes the inactivity timer
     */
    fun resumeInactivityTimer() {
        Log.d(TAG, "Resuming inactivity timer")
        startInactivityTimer()
    }
    
    /**
     * Exposes the inactivity dialog for manual testing.
     */
    fun showDialogNowForTesting() {
        Log.d(TAG, "Manually triggering inactivity dialog for testing")
        showInactivityDialog()
    }
    
    /**
     * Starts the dialog countdown timer
     */
    private fun startDialogCountdown(tvTimeoutMessage: TextView?, dialog: AlertDialog) {
        dialogCountdownHandler = Handler(Looper.getMainLooper())
        dialogCountdownRunnable = object : Runnable {
            override fun run() {
                if (countdownSeconds > 0) {
                    tvTimeoutMessage?.text = "You have been inactive for 5 minutes, the session will timeout in ${countdownSeconds}s."
                    countdownSeconds--
                    dialogCountdownHandler?.postDelayed(this, 1000)
                } else {
                    // Timeout reached - redirect to PIN page
                    Log.w(TAG, "Dialog timeout reached - redirecting to PIN page")
                    stopDialogCountdown()
                    dialog.dismiss()
                    redirectToPinPage()
                }
            }
        }
        dialogCountdownHandler?.post(dialogCountdownRunnable!!)
    }
    
    /**
     * Stops the dialog countdown timer
     */
    private fun stopDialogCountdown() {
        dialogCountdownRunnable?.let { runnable ->
            dialogCountdownHandler?.removeCallbacks(runnable)
        }
        dialogCountdownHandler = null
        dialogCountdownRunnable = null
    }
    
    /**
     * Redirects user to PIN page
     */
    private fun redirectToPinPage() {
        try {
            Log.w(TAG, "Redirecting to PIN page due to dialog timeout")
            
            // Clear PIN authentication to force PIN entry
            val sessionManager = SessionManager(activity)
            sessionManager.clearPinAuthentication()
            
            // Navigate to PIN entry
            val intent = Intent(activity, PinEntryActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            activity.startActivity(intent)
            activity.finish()
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to redirect to PIN page", e)
            // Fallback to logout
            onUserDenied()
        }
    }
    
    /**
     * Cleans up resources
     */
    fun cleanup() {
        Log.d(TAG, "Cleaning up InactivityManager")
        stopInactivityTimer()
        stopDialogCountdown()
        isDialogShowing = false
    }
}
