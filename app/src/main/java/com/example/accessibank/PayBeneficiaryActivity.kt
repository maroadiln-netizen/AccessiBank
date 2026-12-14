package com.example.accessibank

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreBeneficiary
import com.example.accessibank.firestore.model.FirestoreAccount
import com.example.accessibank.firestore.repository.FirestoreTransactionRepository
import com.example.accessibank.firestore.model.FirestoreTransaction
import com.example.accessibank.notification.NotificationHelper
import com.example.accessibank.session.SessionManager
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.TermDefinitionHelper
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.security.DuressPinConfirmationSheet
import com.example.accessibank.firestore.model.FirestoreUser
import com.example.accessibank.util.CurrencySpeechFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import java.text.NumberFormat
import java.util.Locale
import com.google.android.material.bottomsheet.BottomSheetDialog

class PayBeneficiaryActivity : BaseActivity() {
    
    private lateinit var btnBack: ImageButton
    private lateinit var tvBeneficiaryName: TextView
    private lateinit var tvBeneficiaryDetails: TextView
    private lateinit var tvNext: TextView
    private lateinit var etAmount: EditText
    private lateinit var etYourReference: EditText
    private lateinit var etBeneficiaryReference: EditText
    private lateinit var llEapInfo: LinearLayout // T8
    private lateinit var tvBalance: TextView
    private lateinit var tvNewBalance: TextView
    
    private var beneficiary: FirestoreBeneficiary? = null
    private var userAccount: FirestoreAccount? = null
    private var userId: String? = null
    private lateinit var transactionRepo: FirestoreTransactionRepository
    
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pay_beneficiary)
        
        // Get beneficiary data from intent (with backward compatibility)
        beneficiary = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra("beneficiary", FirestoreBeneficiary::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra("beneficiary") as? FirestoreBeneficiary
        }
        val session = SessionManager(this)
        userId = session.getSessionUserIdString()
        
        // Initialize repositories
        transactionRepo = FirestoreServiceLocator.transactionRepository
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)
        
        if (beneficiary == null || userId == null) {
            Toast.makeText(this, "Beneficiary information not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        
        initializeViews()
        setupClickListeners()
        loadAccountData()
        setupEnhancedAccessibility()
        refreshSecuritySnapshot()
    }
    
    private fun initializeViews() {
        btnBack = findViewById(R.id.btnBack)
        tvBeneficiaryName = findViewById(R.id.tvBeneficiaryName)
        tvBeneficiaryDetails = findViewById(R.id.tvBeneficiaryDetails)
        tvNext = findViewById(R.id.tvNext)
        etAmount = findViewById(R.id.etAmount)
        etYourReference = findViewById(R.id.etYourReference)
        etBeneficiaryReference = findViewById(R.id.etBeneficiaryReference)
        tvBalance = findViewById(R.id.tvBalance)
        tvNewBalance = findViewById(R.id.tvNewBalance)
        llEapInfo = findViewById(R.id.llEapInfoPay)
        
        // Set beneficiary details
        tvBeneficiaryName.text = beneficiary!!.nickname
        tvBeneficiaryDetails.text = "${beneficiary!!.bankName} *** ${beneficiary!!.beneficiaryAccountNumber.takeLast(4)}"
        
        // Add real-time amount change listener
        etAmount.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                updateBalancePreview()
            }
        })
    }
    
    private fun setupClickListeners() {
        btnBack.setOnClickListener {
            finish()
        }
        llEapInfo.setOnClickListener {
            TermDefinitionHelper.showDefinition(
                this,
                TermDefinitionHelper.TermDefinition(
                    title = "Monthly EAP limit",
                    description = "Your Electronic Account Payment limit is the maximum you can send to other beneficiaries in a calendar month. Each transfer reduces the remaining limit."
                ),
                voiceFeedback,
                hapticFeedback
            )
        }
        
        tvNext.setOnClickListener {
            processPayment()
        }
    }

    private fun refreshSecuritySnapshot(onComplete: (() -> Unit)? = null) {
        val id = userId ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val snapshot = DuressSecurityHelper.refreshUserSecuritySnapshot(this@PayBeneficiaryActivity, id)
            withContext(Dispatchers.Main) {
                onComplete?.invoke()
            }
        }
    }
    
    private fun setupAccessibility() {
        btnBack.contentDescription = "Go back"
        tvBeneficiaryName.contentDescription = "Recipient: ${beneficiary!!.nickname}"
        tvBeneficiaryDetails.contentDescription = "Bank: ${beneficiary!!.bankName}, Account ending in ${beneficiary!!.beneficiaryAccountNumber.takeLast(4)}"
        etAmount.contentDescription = "Enter payment amount"
        tvNext.contentDescription = "Proceed with payment"
        
        // Announce beneficiary details for screen readers
        tvBeneficiaryName.announceForAccessibility("Paying ${beneficiary!!.nickname} at ${beneficiary!!.bankName}")
    }
    
    private fun loadAccountData() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val accountRepo = FirestoreServiceLocator.accountRepository
                val account = accountRepo.getAccountByUserId(userId!!)
                
                withContext(Dispatchers.Main) {
                    if (account != null) {
                        userAccount = account
                        updateBalanceDisplay()
                    } else {
                        Toast.makeText(this@PayBeneficiaryActivity, "Account not found", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PayBeneficiaryActivity, "Error loading account: ${e.message}", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
    
    private fun updateBalanceDisplay() {
        val formatter = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("en").setRegion("ZA").build())
        val currentBalance = userAccount?.balanceCents?.div(100.0) ?: 0.0
        val formattedBalance = formatter.format(currentBalance)
        tvBalance.text = formattedBalance
        tvBalance.contentDescription = "Balance before payment $formattedBalance"
        updateBalancePreview()
    }
    
    private fun updateBalancePreview() {
        val formatter = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("en").setRegion("ZA").build())
        val currentBalance = userAccount?.balanceCents?.div(100.0) ?: 0.0
        
        val amountText = etAmount.text.toString().trim()
        if (amountText.isNotEmpty()) {
            try {
                val amount = amountText.toDouble()
                val newBalance = currentBalance - amount
                
                // Show "---" if balance would go negative, otherwise show formatted balance
                if (newBalance < 0) {
                    tvNewBalance.text = "---"
                    tvNewBalance.contentDescription = "Balance after payment unavailable"
                } else {
                    val formattedNewBalance = formatter.format(newBalance)
                    tvNewBalance.text = formattedNewBalance
                    tvNewBalance.contentDescription = "Balance after payment $formattedNewBalance"
                }
            } catch (e: NumberFormatException) {
                val formattedCurrent = formatter.format(currentBalance)
                tvNewBalance.text = formattedCurrent
                tvNewBalance.contentDescription = "Balance after payment $formattedCurrent"
            }
        } else {
            val formattedCurrent = formatter.format(currentBalance)
            tvNewBalance.text = formattedCurrent
            tvNewBalance.contentDescription = "Balance after payment $formattedCurrent"
        }
    }
    
    private fun processPayment() {
        val amountText = etAmount.text.toString().trim()
        
        // Validation
        if (amountText.isEmpty()) {
            etAmount.error = "Please enter an amount"
            etAmount.announceForAccessibility("Please enter an amount")
            etAmount.requestFocus()
            voiceFeedback.speak("Please enter an amount", checkSettings = true)
            hapticFeedback.vibrateError()
            return
        }
        
        val amount: Double
        try {
            amount = amountText.toDouble()
        } catch (e: NumberFormatException) {
            etAmount.error = "Please enter a valid amount"
            etAmount.announceForAccessibility("Please enter a valid amount")
            etAmount.requestFocus()
            voiceFeedback.speak("Please enter a valid amount", checkSettings = true)
            hapticFeedback.vibrateError()
            return
        }
        
        if (amount <= 0) {
            etAmount.error = "Amount must be greater than zero"
            etAmount.announceForAccessibility("Amount must be greater than zero")
            etAmount.requestFocus()
            voiceFeedback.speak("Amount must be greater than zero", checkSettings = true)
            hapticFeedback.vibrateError()
            return
        }
        
        val amountCents = (amount * 100).toLong()
        val currentBalance = userAccount?.balanceCents ?: 0L
        val yourRef = etYourReference.text.toString().trim()
        val beneficiaryRef = etBeneficiaryReference.text.toString().trim()
        
        // Check sufficient balance FIRST
        if (amountCents > currentBalance) {
            etAmount.error = "Insufficient funds"
            etAmount.requestFocus()
            voiceFeedback.speak("Payment failed. Insufficient funds", checkSettings = true)
            hapticFeedback.vibrateError()
            return
        }
        
        // Check EAP limit - monthly cumulative spending (in coroutine)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val eapLimitCents = userAccount?.eapLimitCents ?: 50000000L // Default R500,000 if not set
                val monthlySpending = transactionRepo.getMonthlyEapSpending(userAccount!!.accountId)
                val remainingEapLimit = eapLimitCents - monthlySpending
                
                if (amountCents > remainingEapLimit) {
                    withContext(Dispatchers.Main) {
                        val eapLimitRands = eapLimitCents / 100.0
                        val monthlySpendingRands = monthlySpending / 100.0
                        val remainingRands = remainingEapLimit / 100.0
                        etAmount.error = "Transaction would exceed your monthly EAP limit. You have R${remainingRands} remaining out of R${eapLimitRands} monthly limit (already spent R${monthlySpendingRands} this month)"
                        etAmount.requestFocus()
                        voiceFeedback.speak("Payment failed. Transaction exceeds monthly EAP limit", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }
                
                // Continue with the rest of the payment processing
                withContext(Dispatchers.Main) {
                    showPaymentReview(amountCents, amount, yourRef, beneficiaryRef)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PayBeneficiaryActivity, "Error checking EAP limit: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun showPaymentReview(
        amountCents: Long,
        amount: Double,
        yourRef: String,
        beneficiaryRef: String
    ) {
        val beneficiaryName = beneficiary?.nickname ?: "Beneficiary"
        val bankName = beneficiary?.bankName ?: ""
        val accountEnding = beneficiary?.beneficiaryAccountNumber?.takeLast(4) ?: "----"
        val amountDisplay = "R${String.format("%.2f", amount)}"
        val amountSpeech = CurrencySpeechFormatter.format(amount)
        val yourRefDisplay = if (yourRef.isBlank()) "Not provided" else yourRef
        val beneficiaryRefDisplay = if (beneficiaryRef.isBlank()) "Not provided" else beneficiaryRef
        val summaryMessageUi = "You are about to send $amountDisplay to $beneficiaryName at $bankName."
        val summaryMessageSpeech = "You are about to send $amountSpeech to $beneficiaryName at $bankName."
        
        val dialog = BottomSheetDialog(this, com.google.android.material.R.style.ThemeOverlay_MaterialComponents_BottomSheetDialog)
        val view = layoutInflater.inflate(R.layout.dialog_transfer_review, null)
        dialog.setContentView(view)
        dialog.setCanceledOnTouchOutside(false)
        
        view.findViewById<TextView>(R.id.tvReviewTitle).text = "Review payment"
        view.findViewById<TextView>(R.id.tvReviewSummary).text =
            "$summaryMessageUi Please confirm before we send the funds."
        view.findViewById<TextView>(R.id.tvReviewAmount).apply {
            text = amountDisplay
            contentDescription = "Amount $amountSpeech"
        }
        view.findViewById<TextView>(R.id.tvReviewRecipient).apply {
            text = "Account ending in $accountEnding"
            contentDescription = "Recipient account ending in $accountEnding"
        }
        view.findViewById<TextView>(R.id.tvReviewType).apply {
            val typeLabel = "Send money to $beneficiaryName"
            text = typeLabel
            contentDescription = typeLabel
        }
        view.findViewById<TextView>(R.id.tvReviewDescription).apply {
            val descriptionText = "Your reference: $yourRefDisplay\nBeneficiary reference: $beneficiaryRefDisplay"
            text = descriptionText
            contentDescription = descriptionText
        }
        
        val btnEdit = view.findViewById<Button>(R.id.btnEditTransfer)
        val btnConfirm = view.findViewById<Button>(R.id.btnConfirmTransfer)
        
        btnEdit.setOnClickListener {
            dialog.dismiss()
            voiceFeedback.speak("Review canceled. You can edit the payment details.", checkSettings = true)
            hapticFeedback.vibrateButtonPress()
        }
        
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            requestPinBeforePayment(amountCents, amount, yourRef, beneficiaryRef)
        }
        
        dialog.show()
        voiceFeedback.speak(
            "$summaryMessageSpeech Tap confirm to send or edit to make changes.",
            checkSettings = true,
            allowSensitive = true
        )
        hapticFeedback.vibrateButtonPress()
    }

    // TEMP-DURESS: Gate payments behind an additional PIN challenge so we can trigger silent locks.
    private fun requestPinBeforePayment(
        amountCents: Long,
        amount: Double,
        yourRef: String,
        beneficiaryRef: String
    ) {
        val id = userId ?: run {
            showTransactionBlockedError()
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            val snapshot = DuressSecurityHelper.refreshUserSecuritySnapshot(this@PayBeneficiaryActivity, id)
            withContext(Dispatchers.Main) {
                if (snapshot == null) {
                    Toast.makeText(this@PayBeneficiaryActivity, "Unable to verify PIN right now. Please try again.", Toast.LENGTH_SHORT).show()
                    return@withContext
                }
                val sheet = DuressPinConfirmationSheet(
                    findViewById(android.R.id.content),
                    voiceFeedback,
                    hapticFeedback,
                    snapshot.pinHash,
                    snapshot.duressPinHash
                ) { result ->
                    when (result) {
                        DuressPinConfirmationSheet.Result.PRIMARY -> {
                            if (DuressSecurityHelper.isAccountLocked(this@PayBeneficiaryActivity)) {
                                showTransactionBlockedError()
                            } else {
                                voiceFeedback.speak("Payment confirmed. Processing now.", checkSettings = true)
                                hapticFeedback.vibrateSuccess()
                                executePaymentAfterReview(amountCents, amount, yourRef, beneficiaryRef)
                            }
                        }
                        DuressPinConfirmationSheet.Result.DURESS -> {
                            CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    DuressSecurityHelper.lockAccount(this@PayBeneficiaryActivity, id, "beneficiary_reauth")
                                } catch (e: Exception) {
                                    android.util.Log.e("PayBeneficiaryActivity", "Failed to lock account after duress reauth", e)
                                }
                            }
                            showTransactionBlockedError()
                        }
                        DuressPinConfirmationSheet.Result.CANCELLED -> {
                            Toast.makeText(this@PayBeneficiaryActivity, "Payment cancelled", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                sheet.show()
            }
        }
    }
    
    private fun executePaymentAfterReview(amountCents: Long, amount: Double, yourRef: String, beneficiaryRef: String) {
        val currentBalance = userAccount?.balanceCents ?: 0L
        
        // Balance already checked earlier, no need to check again
        
        // Process the payment
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val accountRepo = FirestoreServiceLocator.accountRepository
                val transactionRepo = FirestoreServiceLocator.transactionRepository
                
                // Check if recipient is an internal AccessiBank user
                val recipientAccount = accountRepo.getAccountByAccountNumber(beneficiary!!.beneficiaryAccountNumber)
                
                if (recipientAccount != null) {
                    // Verify recipient user still exists
                    val userRepo = FirestoreServiceLocator.userRepository
                    val recipientUser = userRepo.getUserById(recipientAccount.userId)
                    
                    if (recipientUser == null) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@PayBeneficiaryActivity, "Recipient account no longer exists. Please remove this beneficiary.", Toast.LENGTH_LONG).show()
                            voiceFeedback.speak("Payment failed. Recipient account no longer exists", checkSettings = true)
                            hapticFeedback.vibrateError()
                        }
                        return@launch
                    }
                    
                    if (recipientUser.accountLocked) {
                        withContext(Dispatchers.Main) {
                            showTransactionBlockedError()
                        }
                        return@launch
                    }
                    
                    // Internal transfer - both accounts are in our system
                    android.util.Log.d("PayBeneficiaryActivity", "Internal transfer to AccessiBank user: ${recipientAccount.userId}")
                    
                    // ATOMIC TRANSACTION: Update both balances atomically to prevent race conditions
                    val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    var actualNewBalance = currentBalance - amountCents  // Default value
                    
                    try {
                        db.runTransaction { transaction ->
                            // Read both account documents
                            val senderRef = db.collection("accounts").document(userAccount!!.accountId)
                            val recipientRef = db.collection("accounts").document(recipientAccount.accountId)
                            
                            val senderSnapshot = transaction.get(senderRef)
                            val recipientSnapshot = transaction.get(recipientRef)
                            
                            val currentSenderBalance = senderSnapshot.getLong("balanceCents") ?: 0L
                            val currentRecipientBalance = recipientSnapshot.getLong("balanceCents") ?: 0L
                            
                            // Verify sender still has sufficient balance (double-check for race condition)
                            if (currentSenderBalance < amountCents) {
                                throw Exception("Insufficient balance. Your current balance is R${String.format("%.2f", currentSenderBalance / 100.0)}")
                            }
                            
                            // Update both balances atomically
                            transaction.update(senderRef, "balanceCents", currentSenderBalance - amountCents)
                            transaction.update(recipientRef, "balanceCents", currentRecipientBalance + amountCents)
                            
                            // Store the actual new balance
                            actualNewBalance = currentSenderBalance - amountCents
                            
                            null  // Return null on success
                        }.await()
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@PayBeneficiaryActivity, "Transaction failed: ${e.message}", Toast.LENGTH_LONG).show()
                            voiceFeedback.speak("Transaction failed. ${e.message}", checkSettings = true)
                            hapticFeedback.vibrateError()
                        }
                        return@launch
                    }
                    
                    // Create debit transaction for sender
                    val debitTransaction = FirestoreTransaction(
                        accountOwnerId = userAccount!!.accountId,
                        type = "DEBIT",
                        amountCents = amountCents,
                        description = "Payment to ${beneficiary!!.nickname} - $yourRef",
                        recipientUserId = recipientAccount.userId,
                        senderUserId = userId!!
                    )
                    
                    // Create credit transaction for recipient
                    val creditTransaction = FirestoreTransaction(
                        accountOwnerId = recipientAccount.accountId,
                        type = "CREDIT",
                        amountCents = amountCents,
                        description = "Payment from ${userAccount!!.userName} - $beneficiaryRef",
                        recipientUserId = recipientAccount.userId,
                        senderUserId = userId!!
                    )
                    
                    // Save both transactions (balance already updated atomically)
                    val debitTransactionId = transactionRepo.createTransaction(debitTransaction)
                    val creditTransactionId = transactionRepo.createTransaction(creditTransaction)
                    
                    android.util.Log.d("PayBeneficiaryActivity", "Internal transfer completed successfully")
                    android.util.Log.d("PayBeneficiaryActivity", "Created debit transaction: $debitTransactionId for user: $userId")
                    android.util.Log.d("PayBeneficiaryActivity", "Created credit transaction: $creditTransactionId for user: ${recipientAccount.userId}")
                    
                    // Show notification for sender with new balance
                    val amountRands = amountCents / 100.0
                    NotificationHelper.showTransactionNotification(
                        this@PayBeneficiaryActivity,
                        "💸 Payment Sent",
                        "You paid R${String.format("%.2f", amountRands)} to ${beneficiary!!.nickname}",
                        "sent",
                        actualNewBalance
                    )
                    
                } else {
                    // External transfer - recipient is not in our system
                    android.util.Log.d("PayBeneficiaryActivity", "External transfer to ${beneficiary!!.bankName}")
                    
                    // ATOMIC TRANSACTION: Update balance atomically to prevent race conditions
                    val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    var actualNewBalance = currentBalance - amountCents  // Default value
                    
                    try {
                        db.runTransaction { transaction ->
                            // Read account document
                            val accountRef = db.collection("accounts").document(userAccount!!.accountId)
                            val accountSnapshot = transaction.get(accountRef)
                            
                            val currentSenderBalance = accountSnapshot.getLong("balanceCents") ?: 0L
                            
                            // Verify sender still has sufficient balance (double-check for race condition)
                            if (currentSenderBalance < amountCents) {
                                throw Exception("Insufficient balance. Your current balance is R${String.format("%.2f", currentSenderBalance / 100.0)}")
                            }
                            
                            // Update balance atomically
                            transaction.update(accountRef, "balanceCents", currentSenderBalance - amountCents)
                            
                            // Store the actual new balance
                            actualNewBalance = currentSenderBalance - amountCents
                            
                            null  // Return null on success
                        }.await()
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@PayBeneficiaryActivity, "Transaction failed: ${e.message}", Toast.LENGTH_LONG).show()
                            voiceFeedback.speak("Transaction failed. ${e.message}", checkSettings = true)
                            hapticFeedback.vibrateError()
                        }
                        return@launch
                    }
                    
                    // Create transaction record for sender only (balance already updated atomically)
                    val transaction = FirestoreTransaction(
                        accountOwnerId = userAccount!!.accountId,
                        type = "DEBIT",
                        amountCents = amountCents,
                        description = "Payment to ${beneficiary!!.nickname} (${beneficiary!!.bankName}) - $yourRef",
                        recipientUserId = "", // External beneficiary
                        senderUserId = userId!!
                    )
                    
                    // Save transaction
                    val transactionId = transactionRepo.createTransaction(transaction)
                    
                    android.util.Log.d("PayBeneficiaryActivity", "External transfer completed successfully")
                    android.util.Log.d("PayBeneficiaryActivity", "Created transaction: $transactionId for user: $userId")
                    
                    // Show notification for external payment with new balance
                    val amountRands = amountCents / 100.0
                    NotificationHelper.showTransactionNotification(
                        this@PayBeneficiaryActivity,
                        "💸 Payment Sent",
                        "You paid R${String.format("%.2f", amountRands)} to ${beneficiary!!.nickname} (${beneficiary!!.bankName})",
                        "sent",
                        actualNewBalance
                    )
                }
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PayBeneficiaryActivity, "Payment successful!", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    val amountRands = amountCents / 100.0
                    voiceFeedback.speakTransactionSuccess(amountRands, beneficiary!!.nickname, true)
                    hapticFeedback.vibrateSuccess()
                    
                    // Return to dashboard with success message
                    val resultIntent = Intent().apply {
                        putExtra("payment_success", true)
                        putExtra("beneficiary_name", beneficiary!!.nickname)
                        putExtra("amount", amount)
                    }
                    setResult(RESULT_OK, resultIntent)
                    
                    val dashboardIntent = Intent(this@PayBeneficiaryActivity, FirestoreDashboardActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(dashboardIntent)
                    finish()
                }
                
            } catch (e: Exception) {
                android.util.Log.e("PayBeneficiaryActivity", "Payment failed: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PayBeneficiaryActivity, "Payment failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speakTransactionFailure(e.message ?: "Unknown error")
                    hapticFeedback.vibrateError()
                }
            }
        }
    }
    
    private fun setupEnhancedAccessibility() {
        // Enhanced content descriptions for payment form
        btnBack.contentDescription = "Go back to beneficiaries"
        tvBeneficiaryName.contentDescription = "Recipient: ${beneficiary!!.nickname}"
        tvBeneficiaryDetails.contentDescription = "Bank: ${beneficiary!!.bankName}, Account ending in ${beneficiary!!.beneficiaryAccountNumber.takeLast(4)}"
        etAmount.contentDescription = "Payment amount in Rands, required field"
        etYourReference.contentDescription = "Your reference, optional field"
        etBeneficiaryReference.contentDescription = "Beneficiary reference, optional field"
        tvNext.contentDescription = "Proceed with payment"
        
        // Set up focus order for keyboard navigation
        etAmount.nextFocusDownId = etYourReference.id
        etYourReference.nextFocusDownId = etBeneficiaryReference.id
        etBeneficiaryReference.nextFocusDownId = tvNext.id
        
        // Announce page load for screen readers
        voiceFeedback.speak("Payment screen loaded. Paying ${beneficiary!!.nickname} at ${beneficiary!!.bankName}. Enter amount to proceed.", checkSettings = true)
    }

    // TEMP-DURESS: Shared error message when hidden lock rejects money movement.
    private fun showTransactionBlockedError() {
        val message = DuressSecurityHelper.buildTransactionBlockedMessage()
        AlertDialog.Builder(this)
            .setTitle("Transfer unavailable")
            .setMessage(message)
            .setPositiveButton("OK") { dialog, _ ->
                dialog.dismiss()
                val intent = Intent(this, SendMoneyActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(intent)
                finish()
            }
            .show()
        voiceFeedback.speak("Transfer unavailable. Please contact support.", checkSettings = true)
        hapticFeedback.vibrateNotification()
    }
    
}
