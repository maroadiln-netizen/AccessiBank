package com.example.accessibank.accessibility

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import android.widget.Toast
import com.example.accessibank.AccessibilityActivity
import java.util.*

class VoiceFeedbackHelper(private val context: Context) {
    
    companion object {
        private const val TAG = "VoiceFeedback"
        
        @Volatile
        private var instance: VoiceFeedbackHelper? = null
        
        fun getInstance(context: Context): VoiceFeedbackHelper {
            return instance ?: synchronized(this) {
                instance ?: VoiceFeedbackHelper(context.applicationContext).also { instance = it }
            }
        }
    }
    
    private var tts: TextToSpeech? = null
    @Volatile
    private var isInitialized = false
    @Volatile
    private var isInitializing = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingMessages = mutableListOf<String>()
    
    init {
        Log.d(TAG, "VoiceFeedbackHelper instance created")
        initializeTTS()
    }
    
    private fun initializeTTS() {
        if (isInitializing) {
            Log.d(TAG, "TTS initialization already in progress, skipping...")
            return
        }
        
        Log.d(TAG, "Initializing TTS... (isInitialized=$isInitialized, tts=$tts)")
        isInitializing = true
        
        // Don't clean up if already initialized and working
        if (isInitialized && tts != null) {
            Log.d(TAG, "TTS already initialized and working, skipping re-initialization")
            isInitializing = false
            return
        }
        
        // Clean up existing instance only if needed
        if (tts != null) {
            try {
                Log.d(TAG, "Shutting down existing TTS instance")
                tts?.stop()
                tts?.shutdown()
            } catch (e: Exception) {
                Log.e(TAG, "Error shutting down existing TTS: ${e.message}")
            }
            tts = null
            isInitialized = false
        }
        
        try {
            Log.d(TAG, "Creating new TextToSpeech instance")
            tts = TextToSpeech(context) { status ->
                Log.d(TAG, "TTS initialization callback - status: $status (SUCCESS=${TextToSpeech.SUCCESS}, ERROR=${TextToSpeech.ERROR})")
                isInitializing = false
                
                if (status == TextToSpeech.SUCCESS) {
                    tts?.let { textToSpeech ->
                        try {
                            val result = textToSpeech.setLanguage(Locale.US)
                            Log.d(TAG, "Language set result: $result")
                            
                            when (result) {
                                TextToSpeech.LANG_MISSING_DATA -> {
                                    Log.e(TAG, "Language data missing")
                                    showToast("Text-to-Speech language data missing. Please install language pack.")
                                    isInitialized = false
                                }
                                TextToSpeech.LANG_NOT_SUPPORTED -> {
                                    Log.e(TAG, "Language not supported")
                                    showToast("English language not supported by Text-to-Speech engine.")
                                    isInitialized = false
                                }
                                else -> {
                                    isInitialized = true
                                    Log.d(TAG, "TTS initialized successfully! Processing ${pendingMessages.size} pending messages")
                                    
                                    // Process any pending messages
                                    synchronized(pendingMessages) {
                                        pendingMessages.forEach { message ->
                                            Log.d(TAG, "Speaking pending message: $message")
                                            textToSpeech.speak(message, TextToSpeech.QUEUE_ADD, null, null)
                                        }
                                        pendingMessages.clear()
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Exception setting language: ${e.message}", e)
                            isInitialized = false
                        }
                    }
                } else {
                    Log.e(TAG, "TTS initialization failed with status: $status")
                    showToast("Text-to-Speech initialization failed. Please check device settings.")
                    isInitialized = false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during TTS initialization: ${e.message}", e)
            showToast("Text-to-Speech error: ${e.message}")
            isInitializing = false
            isInitialized = false
        }
    }
    
    private fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    
    /**
     * Speak text with settings check
     */
    fun speak(text: String, checkSettings: Boolean = true, allowSensitive: Boolean = false) {
        Log.d(TAG, "speak() called - text: '$text', checkSettings: $checkSettings")
        
        if (checkSettings && !AccessibilityActivity.getVoiceFeedback(context)) {
            Log.d(TAG, "Voice feedback disabled in settings")
            return
        }

        if (allowSensitive && !AccessibilityActivity.isSensitiveVoiceFeedbackAllowed(context)) {
            Log.d(TAG, "Sensitive voice feedback disabled. Skipping text: '$text'")
            return
        }
        
        speakNow(text)
    }
    
    /**
     * Force speak without checking settings (for testing)
     */
    fun speakTest(text: String) {
        Log.d(TAG, "speakTest() called - text: '$text'")
        speakNow(text)
    }
    
    private fun speakNow(text: String) {
        Log.d(TAG, "speakNow() called - isInitialized=$isInitialized, isInitializing=$isInitializing, tts=$tts")
        
        if (isInitialized && tts != null) {
            try {
                val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
                Log.d(TAG, "TTS speak() result: $result (SUCCESS=${TextToSpeech.SUCCESS}, ERROR=${TextToSpeech.ERROR})")
                if (result == TextToSpeech.ERROR) {
                    Log.e(TAG, "TTS speak() returned ERROR, re-initializing...")
                    isInitialized = false
                    initializeTTS()
                    // Queue the message
                    synchronized(pendingMessages) {
                        pendingMessages.add(text)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception during speak(): ${e.message}", e)
                showToast("Text-to-Speech error: ${e.message}")
                // Try to re-initialize
                isInitialized = false
                initializeTTS()
            }
        } else if (isInitializing) {
            Log.w(TAG, "TTS is initializing, queuing message: $text")
            synchronized(pendingMessages) {
                pendingMessages.add(text)
            }
        } else {
            Log.w(TAG, "TTS not initialized, attempting to initialize and queue message")
            synchronized(pendingMessages) {
                pendingMessages.add(text)
            }
            initializeTTS()
        }
    }
    
    fun speakTransactionSuccess(amount: Double, recipient: String, isDebit: Boolean) {
        mainHandler.post {
            val amountText = "%.2f Rand".format(amount)
        val message = if (isDebit) {
            "You sent $amountText to $recipient. Transaction successful."
        } else {
            "You received $amountText from $recipient. Transaction successful."
        }
        speak(message, checkSettings = true, allowSensitive = true)
        }
    }
    
    fun speakBalanceUpdate(newBalance: Long) {
        mainHandler.post {
            val balanceRands = newBalance / 100
            val balanceCents = newBalance % 100
        val message = "New balance: ${balanceRands} Rand and ${balanceCents} cents"
        speak(message, checkSettings = true, allowSensitive = true)
        }
    }
    
    fun speakTransactionFailure(reason: String) {
        mainHandler.post {
        speak("Transaction failed. $reason", checkSettings = true)
        }
    }
    
    fun speakMoneyReceived(amount: Double, sender: String, newBalance: Long) {
        mainHandler.post {
            val amountText = "%.2f Rand".format(amount)
            val balanceRands = newBalance / 100
            val balanceCents = newBalance % 100
        val message = "You received $amountText from $sender. New balance: ${balanceRands} Rand and ${balanceCents} cents"
        speak(message, checkSettings = true, allowSensitive = true)
        }
    }
    
    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        isInitialized = false
        Log.d("VoiceFeedback", "TTS shut down")
    }
}




