package com.example.accessibank

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import com.example.accessibank.accessibility.ContextualHelpDialog
import com.example.accessibank.accessibility.SkipNavigationHelper
import com.example.accessibank.accessibility.TermDefinitionHelper
import com.example.accessibank.accessibility.StatusAnnouncer
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreTransaction
import com.example.accessibank.notification.NotificationHelper
import com.example.accessibank.session.SessionManager
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.security.DuressPinConfirmationSheet
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.firestore.model.FirestoreUser
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.example.accessibank.util.CurrencySpeechFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class FirestoreTransferActivity : BaseActivity() {

    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    private var cachedUserId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transfer)
        SkipNavigationHelper.setup(this, R.id.etRecipient) // T2

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)
        cachedUserId = SessionManager(this).getSessionUserIdString()

        val ivHelp = findViewById<ImageView>(R.id.ivHelp) // T7
        val llEapInfo = findViewById<View>(R.id.llEapInfo) // T8
        val etAmount = findViewById<EditText>(R.id.etAmount)
        val etDesc = findViewById<EditText>(R.id.etDesc)
        val etRecipient = findViewById<EditText>(R.id.etRecipient)
        val rbDebit = findViewById<RadioButton>(R.id.rbDebit)
        val btnSubmit = findViewById<Button>(R.id.btnSubmitTransfer)
        val btnCancel = findViewById<Button>(R.id.btnCancelTransfer)
        val progress = findViewById<View>(R.id.progressTransfer)

        ivHelp.setOnClickListener {
            val helpBody = "To send money, enter the recipient account number, the amount in Rands, and an optional description. Choose send money or deposit, then tap Submit. We will validate the account, your balance, and monthly limits before transferring."
            ContextualHelpDialog.show(
                this,
                "Transfer help",
                helpBody,
                voiceFeedback,
                hapticFeedback
            )
        }
        llEapInfo.setOnClickListener {
            TermDefinitionHelper.showDefinition(
                this,
                TermDefinitionHelper.TermDefinition(
                    title = "Monthly EAP limit",
                    description = "The Electronic Account Payment limit is the maximum amount you can spend on transfers in a calendar month. We subtract every outgoing payment from this limit to keep your account safe."
                ),
                voiceFeedback,
                hapticFeedback
            )
        }
        
        // Enhanced accessibility setup
        setupAccessibility(etRecipient, etAmount, etDesc, rbDebit, btnSubmit, btnCancel)
        refreshSecuritySnapshot()

        btnCancel.setOnClickListener {
            finish()
        }

        btnSubmit.setOnClickListener {
            val amountText = etAmount.text.toString()
            val desc = etDesc.text.toString()
            val recipientAccountNumber = etRecipient.text.toString()

            if (amountText.isBlank()) {
                etAmount.error = "Amount is required"
                etAmount.announceForAccessibility("Amount is required")
                etAmount.requestFocus()
                voiceFeedback.speak("Amount is required", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }

            val amountCents = (amountText.toDoubleOrNull()?.times(100)?.toLong() ?: 0L)
            if (amountCents <= 0) {
                etAmount.error = "Amount must be greater than 0"
                etAmount.announceForAccessibility("Amount must be greater than 0")
                etAmount.requestFocus()
                voiceFeedback.speak("Amount must be greater than 0", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }

            if (recipientAccountNumber.isBlank()) {
                etRecipient.error = "Recipient account number is required"
                etRecipient.announceForAccessibility("Recipient account number is required")
                etRecipient.requestFocus()
                voiceFeedback.speak("Recipient account number is required", checkSettings = true)
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }
            
            val type = if (rbDebit.isChecked) "DEBIT" else "CREDIT"
            showTransferReview(amountCents, recipientAccountNumber, desc, type) {
                startTransferFlow(
                    amountCents = amountCents,
                    desc = desc,
                    recipientAccountNumber = recipientAccountNumber,
                    type = type,
                    etAmount = etAmount,
                    etRecipient = etRecipient,
                    btnSubmit = btnSubmit,
                    progress = progress
                )
            }
        }
    }
    
    private fun refreshSecuritySnapshot(onComplete: (() -> Unit)? = null) {
        val id = cachedUserId ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val snapshot = DuressSecurityHelper.refreshUserSecuritySnapshot(this@FirestoreTransferActivity, id)
            withContext(Dispatchers.Main) {
                onComplete?.invoke()
            }
        }
    }
    
    private fun startTransferFlow(
        amountCents: Long,
        desc: String,
        recipientAccountNumber: String,
        type: String,
        etAmount: EditText,
        etRecipient: EditText,
        btnSubmit: Button,
        progress: View
    ) { // T10 - confirmation step feeds error prevention (WCAG 3.3.6)
        val sessionUserId = cachedUserId ?: SessionManager(this).getSessionUserIdString()
        val userId = sessionUserId ?: "default"
        
        btnSubmit.isEnabled = false
        progress.visibility = View.VISIBLE
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val accountRepo = FirestoreServiceLocator.accountRepository
                val txRepo = FirestoreServiceLocator.transactionRepository
                val userRepo = FirestoreServiceLocator.userRepository
                
                // Validate recipient account exists
                android.util.Log.d("FirestoreTransferActivity", "Looking for recipient account: $recipientAccountNumber")
                
                val recipientAccount = accountRepo.getAccountByAccountNumber(recipientAccountNumber)
                
                if (recipientAccount == null) {
                    android.util.Log.d("FirestoreTransferActivity", "Recipient account not found: $recipientAccountNumber")
                    val statusMessage = "Recipient account not found. Transfer canceled."
                    runOnUiThread {
                        progress.visibility = View.GONE
                        btnSubmit.isEnabled = true
                        etRecipient.error = "Recipient account not found"
                        etRecipient.announceForAccessibility("Recipient account not found")
                        accessibleToast(statusMessage, Toast.LENGTH_LONG)
                    }
                    return@launch
                }
                
                android.util.Log.d("FirestoreTransferActivity", "Found recipient account: ${recipientAccount.accountId} (User: ${recipientAccount.userId})")
                
                // Get recipient user info for transaction description
                val recipientUser = userRepo.getUserById(recipientAccount.userId)
                
                if (recipientUser == null) {
                    android.util.Log.d("FirestoreTransferActivity", "Recipient user no longer exists: ${recipientAccount.userId}")
                    val statusMessage = "Recipient account no longer exists. Transfer canceled."
                    runOnUiThread {
                        progress.visibility = View.GONE
                        btnSubmit.isEnabled = true
                        etRecipient.error = "Recipient account no longer exists"
                        etRecipient.announceForAccessibility("Recipient account no longer exists")
                        accessibleToast(statusMessage, Toast.LENGTH_LONG)
                        voiceFeedback.speak("Transfer failed. Recipient account no longer exists", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }
                
                if (recipientUser.accountLocked) {
                    runOnUiThread {
                        progress.visibility = View.GONE
                        btnSubmit.isEnabled = true
                        showTransactionBlockedError()
                    }
                    return@launch
                }

                val recipientName = recipientUser.name
                
                // Get sender account and user info
                val senderUser = userRepo.getUserById(userId)
                val senderName = senderUser?.name ?: "Unknown User"
                val senderEmail = senderUser?.email ?: ""
                val senderAccount = accountRepo.ensurePrimaryAccount(userId, senderName, senderEmail)
                
                android.util.Log.d("FirestoreTransferActivity", "Sender account ID: ${senderAccount.accountId}")
                android.util.Log.d("FirestoreTransferActivity", "Recipient account ID: ${recipientAccount.accountId}")
                android.util.Log.d("FirestoreTransferActivity", "Sender name: $senderName")
                
                // Check sufficient balance for DEBIT FIRST
                if (type == "DEBIT" && senderAccount.balanceCents < amountCents) {
                    val statusMessage = "Transfer failed. Insufficient balance."
                    runOnUiThread {
                        progress.visibility = View.GONE
                        btnSubmit.isEnabled = true
                        etAmount.error = "Insufficient balance"
                        etAmount.announceForAccessibility("Insufficient balance")
                        accessibleToast(statusMessage)
                        voiceFeedback.speak("Transfer failed. Insufficient balance", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }
                
                // Check EAP limit for DEBIT transactions (only if balance is sufficient)
                if (type == "DEBIT") {
                    val eapLimitCents = senderAccount.eapLimitCents
                    val monthlySpending = txRepo.getMonthlyEapSpending(senderAccount.accountId)
                    val remainingEapLimit = eapLimitCents - monthlySpending
                    
                    if (amountCents > remainingEapLimit) {
                        val statusMessage = "Transfer canceled. Transaction exceeds monthly limit."
                        runOnUiThread {
                            progress.visibility = View.GONE
                            btnSubmit.isEnabled = true
                            val eapLimitRands = eapLimitCents / 100.0
                            val monthlySpendingRands = monthlySpending / 100.0
                            val remainingRands = remainingEapLimit / 100.0
                            etAmount.error = "Transaction would exceed your monthly EAP limit. You have R${remainingRands} remaining out of R${eapLimitRands} monthly limit (already spent R${monthlySpendingRands} this month)"
                            etAmount.announceForAccessibility("Transaction would exceed your monthly EAP limit. You have R${remainingRands} remaining out of R${eapLimitRands} monthly limit (already spent R${monthlySpendingRands} this month)")
                            etAmount.requestFocus()
                            accessibleToast(statusMessage)
                            voiceFeedback.speak("Transfer failed. Transaction exceeds monthly EAP limit", checkSettings = true)
                            hapticFeedback.vibrateError()
                        }
                        return@launch
                    }
                }
                
                // Process transfer
                if (type == "DEBIT") {
                    // Sender pays recipient - ATOMIC TRANSACTION to prevent race conditions
                    val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    var newSenderBalance = 0L
                    
                    try {
                        db.runTransaction { transaction ->
                            // Read both account documents
                            val senderRef = db.collection("accounts").document(senderAccount.accountId)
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
                            
                            newSenderBalance = currentSenderBalance - amountCents
                            
                            null  // Return null on success
                        }.await()
                    } catch (e: Exception) {
                        val statusMessage = "Transfer failed. ${e.message ?: "Account conflict"}."
                        runOnUiThread {
                            hapticFeedback.vibrateError()
                            voiceFeedback.speakTransactionFailure(e.message ?: "Transaction conflict")
                            progress.visibility = View.GONE
                            btnSubmit.isEnabled = true
                            accessibleToast(statusMessage)
                        }
                        return@launch
                    }
                    
                    // Record transactions (balances already updated atomically)
                    android.util.Log.d("FirestoreTransferActivity", "Creating DEBIT transaction for sender account: ${senderAccount.accountId}")
                    val debitTx = FirestoreTransaction(
                        accountOwnerId = senderAccount.accountId,
                        type = "DEBIT",
                        amountCents = amountCents,
                        description = "Transfer to $recipientName: $desc",
                        recipientUserId = recipientAccount.userId,
                        senderUserId = userId
                    )
                    txRepo.createTransaction(debitTx)
                    
                    android.util.Log.d("FirestoreTransferActivity", "Creating CREDIT transaction for recipient account: ${recipientAccount.accountId}")
                    val creditTx = FirestoreTransaction(
                        accountOwnerId = recipientAccount.accountId,
                        type = "CREDIT",
                        amountCents = amountCents,
                        description = "Transfer from $senderName: $desc",
                        recipientUserId = recipientAccount.userId,
                        senderUserId = userId
                    )
                    txRepo.createTransaction(creditTx)
                    
                    // Show notification for successful transfer with new balance
                    val amountRands = amountCents / 100.0
                    NotificationHelper.showTransactionNotification(
                        this@FirestoreTransferActivity,
                        "💸 Money Sent",
                        "You sent R${String.format("%.2f", amountRands)} to $recipientName",
                        "sent",
                        newSenderBalance
                    )
                    
                    // Voice and haptic feedback
                    voiceFeedback.speakTransactionSuccess(amountRands, recipientName, true)
                    hapticFeedback.vibrateMoneySent()
                } else {
                    // CREDIT - add funds to current user (self-deposit) - ATOMIC TRANSACTION
                    val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    var newBalance = 0L
                    
                    try {
                        db.runTransaction { transaction ->
                            val accountRef = db.collection("accounts").document(senderAccount.accountId)
                            val accountSnapshot = transaction.get(accountRef)
                            
                            val currentBalance = accountSnapshot.getLong("balanceCents") ?: 0L
                            
                            // Update balance atomically
                            transaction.update(accountRef, "balanceCents", currentBalance + amountCents)
                            
                            newBalance = currentBalance + amountCents
                            
                            null  // Return null on success
                        }.await()
                    } catch (e: Exception) {
                        val statusMessage = "Deposit failed. ${e.message ?: "Account conflict"}."
                        runOnUiThread {
                            hapticFeedback.vibrateError()
                            voiceFeedback.speakTransactionFailure(e.message ?: "Transaction conflict")
                            progress.visibility = View.GONE
                            btnSubmit.isEnabled = true
                            accessibleToast(statusMessage)
                        }
                        return@launch
                    }
                    
                    txRepo.createTransaction(
                        FirestoreTransaction(
                            accountOwnerId = senderAccount.accountId,
                            type = "CREDIT",
                            amountCents = amountCents,
                            description = desc,
                            recipientUserId = userId,
                            senderUserId = userId
                        )
                    )
                    
                    // Show notification for successful deposit with new balance
                    val amountRands = amountCents / 100.0
                    NotificationHelper.showTransactionNotification(
                        this@FirestoreTransferActivity,
                        "💰 Money Received",
                        "You deposited R${String.format("%.2f", amountRands)} into your account",
                        "received",
                        newBalance
                    )
                    
                    // Voice and haptic feedback
                    voiceFeedback.speakTransactionSuccess(amountRands, "your account", false)
                    hapticFeedback.vibrateMoneyReceived()
                }
                
                val amountRands = amountCents / 100.0
                val successMessage = if (type == "DEBIT") {
                    "Transfer successful. Sent R${String.format("%.2f", amountRands)} to $recipientName."
                } else {
                    "Deposit successful. Added R${String.format("%.2f", amountRands)} to your account."
                }
                runOnUiThread {
                    progress.visibility = View.GONE
                    btnSubmit.isEnabled = true
                    accessibleToast(successMessage)
                    hapticFeedback.vibrateSuccess()
                    setResult(RESULT_OK)
                    finish()
                }
            } catch (e: Exception) {
                val failureMessage = "Transfer failed. ${e.message ?: "Please try again"}."
                runOnUiThread {
                    hapticFeedback.vibrateError()
                    voiceFeedback.speakTransactionFailure(e.message ?: "Unknown error")
                    progress.visibility = View.GONE
                    btnSubmit.isEnabled = true
                    accessibleToast(failureMessage)
                }
            }
        }
    }
    
    private fun showTransferReview(
        amountCents: Long,
        recipientAccountNumber: String,
        desc: String,
        type: String,
        onConfirm: () -> Unit
    ) { // T10 - disable accidental submissions via review dialog
        val amountRands = amountCents / 100.0
        val amountDisplay = "R${String.format("%.2f", amountRands)}"
        val amountSpeech = CurrencySpeechFormatter.format(amountRands)
        val description = if (desc.isBlank()) "No description provided" else desc
        val transferTypeLabel = if (type == "DEBIT") {
            "Send money (debit your account)"
        } else {
            "Deposit to your AccessiBank account"
        }
        val summaryMessageUi = if (type == "DEBIT") {
            "You are sending $amountDisplay to account $recipientAccountNumber."
        } else {
            "You are depositing $amountDisplay into your account."
        }
        val summaryMessageSpeech = if (type == "DEBIT") {
            "You are sending $amountSpeech to account $recipientAccountNumber."
        } else {
            "You are depositing $amountSpeech into your account."
        }
        
        val dialog = BottomSheetDialog(this, com.google.android.material.R.style.ThemeOverlay_MaterialComponents_BottomSheetDialog)
        val view = layoutInflater.inflate(R.layout.dialog_transfer_review, null)
        val tvSummary = view.findViewById<TextView>(R.id.tvReviewSummary)
        val tvAmount = view.findViewById<TextView>(R.id.tvReviewAmount)
        val tvRecipient = view.findViewById<TextView>(R.id.tvReviewRecipient)
        val tvType = view.findViewById<TextView>(R.id.tvReviewType)
        val tvDescription = view.findViewById<TextView>(R.id.tvReviewDescription)
        val btnEdit = view.findViewById<Button>(R.id.btnEditTransfer)
        val btnConfirm = view.findViewById<Button>(R.id.btnConfirmTransfer)
        
        tvSummary.text = "$summaryMessageUi Please confirm before we move the funds."
        tvAmount.text = amountDisplay
        tvAmount.contentDescription = "Amount $amountSpeech"
        tvRecipient.text = recipientAccountNumber
        tvRecipient.contentDescription = "Recipient account number $recipientAccountNumber"
        tvType.text = transferTypeLabel
        tvType.contentDescription = transferTypeLabel
        tvDescription.text = description
        tvDescription.contentDescription = "Description $description"
        
        dialog.setContentView(view)
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        
        val audibleSummary = "$summaryMessageSpeech Tap confirm to continue or edit to make changes."
        voiceFeedback.speak(audibleSummary, checkSettings = true, allowSensitive = true)
        StatusAnnouncer.announce(this, summaryMessageSpeech)
        hapticFeedback.vibrateButtonPress()
        
        btnEdit.setOnClickListener {
            dialog.dismiss()
            voiceFeedback.speak("Review canceled. You can edit the transfer details.", checkSettings = true)
            hapticFeedback.vibrateButtonPress()
        }
        
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            requestPinBeforeTransfer(onConfirm)
        }
    }
    
    private fun setupAccessibility(etRecipient: EditText, etAmount: EditText, etDesc: EditText, rbDebit: RadioButton, btnSubmit: Button, btnCancel: Button) {
        // Enhanced content descriptions for transfer form
        etRecipient.contentDescription = "Recipient account number, required field"
        etAmount.contentDescription = "Transfer amount in Rands, required field"
        etDesc.contentDescription = "Transfer description, optional field"
        rbDebit.contentDescription = "Transfer type, currently selected: Send money"
        btnSubmit.contentDescription = "Submit transfer"
        btnCancel.contentDescription = "Cancel transfer"
        
        // Set up focus order for keyboard navigation
        etRecipient.nextFocusDownId = etAmount.id
        etAmount.nextFocusDownId = etDesc.id
        etDesc.nextFocusDownId = rbDebit.id
        rbDebit.nextFocusDownId = btnSubmit.id
        btnSubmit.nextFocusDownId = btnCancel.id
        
        // Announce page load for screen readers
        voiceFeedback.speak("Transfer money screen loaded. Enter recipient account number and amount to send money.", checkSettings = true)
    }

    // TEMP-DURESS: Require re-auth before moving funds in the generic transfer screen.
    private fun requestPinBeforeTransfer(onSuccess: () -> Unit) {
        val id = cachedUserId
        if (id.isNullOrEmpty()) {
            showTransactionBlockedError()
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            val snapshot = DuressSecurityHelper.refreshUserSecuritySnapshot(this@FirestoreTransferActivity, id)
            withContext(Dispatchers.Main) {
                if (snapshot == null) {
                    Toast.makeText(this@FirestoreTransferActivity, "Unable to verify PIN right now. Please try again.", Toast.LENGTH_SHORT).show()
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
                            if (DuressSecurityHelper.isAccountLocked(this@FirestoreTransferActivity)) {
                                showTransactionBlockedError()
                            } else {
                                voiceFeedback.speak("Transfer confirmed. Processing now.", checkSettings = true)
                                hapticFeedback.vibrateSuccess()
                                onSuccess()
                            }
                        }
                        DuressPinConfirmationSheet.Result.DURESS -> {
                            CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    DuressSecurityHelper.lockAccount(this@FirestoreTransferActivity, id, "manual_transfer_reauth")
                                } catch (e: Exception) {
                                    android.util.Log.e("FirestoreTransferActivity", "Failed to lock account after duress reauth", e)
                                }
                            }
                            showTransactionBlockedError()
                        }
                        DuressPinConfirmationSheet.Result.CANCELLED -> {
                            Toast.makeText(this@FirestoreTransferActivity, "Transfer cancelled", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                sheet.show()
            }
        }
    }

    // TEMP-DURESS: Consistent copy for hidden lock failures.
    private fun showTransactionBlockedError() {
        val message = DuressSecurityHelper.buildTransactionBlockedMessage()
        androidx.appcompat.app.AlertDialog.Builder(this)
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
    
    private fun accessibleToast(message: String, duration: Int = Toast.LENGTH_SHORT) { // T3
        Toast.makeText(this, message, duration).show()
        announceStatus(message)
    }

    private fun announceStatus(message: String) {
        StatusAnnouncer.announce(this, message)
    }

}
