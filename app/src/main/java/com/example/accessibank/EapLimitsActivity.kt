package com.example.accessibank

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EapLimitsActivity : BaseActivity() {

    private lateinit var tvCurrentLimit: TextView
    private lateinit var etNewLimit: EditText
    private lateinit var btnUpdateLimit: Button
    private lateinit var btnPreset50k: Button
    private lateinit var btnPreset100k: Button
    private lateinit var btnPreset250k: Button
    private lateinit var btnPreset500k: Button
    private lateinit var ivBack: ImageView
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    
    private var currentAccountId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_eap_limits)

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        tvCurrentLimit = findViewById(R.id.tvCurrentLimit)
        etNewLimit = findViewById(R.id.etNewLimit)
        btnUpdateLimit = findViewById(R.id.btnUpdateLimit)
        btnPreset50k = findViewById(R.id.btnPreset50k)
        btnPreset100k = findViewById(R.id.btnPreset100k)
        btnPreset250k = findViewById(R.id.btnPreset250k)
        btnPreset500k = findViewById(R.id.btnPreset500k)
        ivBack = findViewById(R.id.ivBack)

        // Load current EAP limit
        loadCurrentLimit()

        // Set up click listeners
        btnUpdateLimit.setOnClickListener {
            updateLimit()
        }

        btnPreset50k.setOnClickListener {
            setPresetLimit(50000L)
        }

        btnPreset100k.setOnClickListener {
            setPresetLimit(100000L)
        }

        btnPreset250k.setOnClickListener {
            setPresetLimit(250000L)
        }

        btnPreset500k.setOnClickListener {
            setPresetLimit(500000L)
        }

        ivBack.setOnClickListener {
            finish()
        }
    }

    private fun loadCurrentLimit() {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val accountRepo = FirestoreServiceLocator.accountRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val account = accountRepo.getAccountByUserId(userId)
                if (account != null) {
                    currentAccountId = account.accountId
                    val limitRands = account.eapLimitCents / 100
                    val limitCents = account.eapLimitCents % 100

                    withContext(Dispatchers.Main) {
                        tvCurrentLimit.text = "R ${formatAmount(limitRands)}.${limitCents.toString().padStart(2, '0')}"
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@EapLimitsActivity, "No account found", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@EapLimitsActivity, "Failed to load limit: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateLimit() {
        val newLimitText = etNewLimit.text.toString()
        if (newLimitText.isBlank()) {
            Toast.makeText(this, "Please enter a limit amount", Toast.LENGTH_SHORT).show()
            etNewLimit.requestFocus()
            return
        }

        val newLimitRands = try {
            newLimitText.toLong()
        } catch (e: NumberFormatException) {
            Toast.makeText(this, "Invalid amount", Toast.LENGTH_SHORT).show()
            return
        }

        if (newLimitRands <= 0) {
            Toast.makeText(this, "Limit must be greater than 0", Toast.LENGTH_SHORT).show()
            return
        }

        // Removed previous hard cap of R500,000 – users can now set higher limits

        val newLimitCents = newLimitRands * 100

        val accountRepo = FirestoreServiceLocator.accountRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                accountRepo.updateEapLimit(currentAccountId, newLimitCents)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@EapLimitsActivity, "EAP limit updated successfully!", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    val limitRands = newLimitCents / 100
                    voiceFeedback.speak(
                        "Spending limit updated to R${formatAmount(limitRands)}",
                        checkSettings = true,
                        allowSensitive = true
                    )
                    hapticFeedback.vibrateSuccess()
                    
                    etNewLimit.text.clear()
                    loadCurrentLimit()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@EapLimitsActivity, "Failed to update limit: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to update spending limit. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun setPresetLimit(limitRands: Long) {
        etNewLimit.setText(limitRands.toString())
    }

    private fun formatAmount(amount: Long): String {
        return String.format("%,d", amount)
    }
}

