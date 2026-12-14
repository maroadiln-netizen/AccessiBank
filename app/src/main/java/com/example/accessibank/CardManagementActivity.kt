package com.example.accessibank

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreCard
import com.example.accessibank.firestore.model.FirestoreTransaction
import com.example.accessibank.firestore.ui.FirestoreCardAdapter
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class CardManagementActivity : BaseActivity() {

    private lateinit var ivBack: android.widget.ImageView
    private lateinit var btnAddCard: Button
    private lateinit var rvCards: RecyclerView
    private lateinit var tvEmptyCards: TextView
    private val adapter = FirestoreCardAdapter()
    private var allCards: List<FirestoreCard> = listOf()
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_card_management)

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        ivBack = findViewById(R.id.ivBack)
        btnAddCard = findViewById(R.id.btnAddCard)
        rvCards = findViewById(R.id.rvCards)
        tvEmptyCards = findViewById(R.id.tvEmptyCards)

        rvCards.layoutManager = LinearLayoutManager(this)
        rvCards.adapter = adapter

        // Set up click listeners
        ivBack.setOnClickListener {
            finish()
        }

        btnAddCard.setOnClickListener {
            showCreateCardDialog()
        }

        adapter.setOnItemClickListener { position ->
            val card = adapter.getItemAt(position)
            if (card != null) {
                showCardOptionsDialog(card)
            }
        }

        adapter.setOnItemLongClickListener { position ->
            val card = adapter.getItemAt(position)
            if (card != null) {
                showCardDetailsDialog(card)
            }
            true
        }

        // Load cards for current user
        loadCards()
    }

    private fun loadCards() {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val cardRepo = FirestoreServiceLocator.cardRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                cardRepo.observeCardsByUserId(userId).collect { cards ->
                    withContext(Dispatchers.Main) {
                        allCards = cards
                        if (cards.isNotEmpty()) {
                            adapter.updateCards(cards)
                            rvCards.visibility = RecyclerView.VISIBLE
                            tvEmptyCards.visibility = TextView.GONE
                        } else {
                            rvCards.visibility = RecyclerView.GONE
                            tvEmptyCards.visibility = TextView.VISIBLE
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    rvCards.visibility = RecyclerView.GONE
                    tvEmptyCards.visibility = TextView.VISIBLE
                    Toast.makeText(this@CardManagementActivity, "Failed to load cards: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showCreateCardDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_create_card, null)
        val etCardName = dialogView.findViewById<EditText>(R.id.etCardName)
        val btnCreateCard = dialogView.findViewById<Button>(R.id.btnCreateCard)
        val btnCancelCard = dialogView.findViewById<Button>(R.id.btnCancelCard)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        btnCreateCard.setOnClickListener {
            val cardName = etCardName.text.toString().trim()
            if (cardName.isBlank()) {
                etCardName.error = "Card name is required"
                Toast.makeText(this, "Card name is required", Toast.LENGTH_SHORT).show()
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }
            dialog.dismiss()
            createCard(cardName)
        }
        
        btnCancelCard.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun createCard(cardName: String) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        // Get user's account
        val accountRepo = FirestoreServiceLocator.accountRepository
        val cardRepo = FirestoreServiceLocator.cardRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val account = accountRepo.getAccountByUserId(userId)
                if (account != null) {
                    // Generate full 16-digit card number
                    val cardNumber = generateCardNumber()
                    
                    // Generate 3-digit CVV
                    val cvv = generateCVV()
                    
                    // Generate expiry (2 years from now)
                    val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                    val expiryYear = currentYear + 2
                    val expiryMonth = 12

                    val newCard = FirestoreCard(
                        userId = userId,
                        accountId = account.accountId,
                        cardNumber = cardNumber,
                        cardType = "VIRTUAL",
                        cardName = cardName,
                        status = "ACTIVE",
                        expiryMonth = expiryMonth,
                        expiryYear = expiryYear,
                        cvv = cvv
                    )

                    cardRepo.createCard(newCard)

                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@CardManagementActivity, "Virtual card created successfully!", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@CardManagementActivity, "No account found", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CardManagementActivity, "Failed to create card: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun generateCardNumber(): String {
        // Generate a 16-digit card number starting with 4 (Visa) or 5 (Mastercard)
        val prefix = if (Random.nextBoolean()) "4" else "5" // Visa or Mastercard
        val remaining15Digits = (1..15).map { Random.nextInt(0, 9) }.joinToString("")
        return prefix + remaining15Digits
    }
    
    private fun generateCVV(): String {
        // Generate a 3-digit CVV
        return Random.nextInt(100, 999).toString()
    }

    private fun showCardOptionsDialog(card: FirestoreCard) {
        val options = if (card.status == "ACTIVE") {
            arrayOf("Make Purchase", "View Details", "Freeze Card", "Delete Card")
        } else if (card.status == "FROZEN") {
            arrayOf("View Details", "Unfreeze Card", "Delete Card")
        } else {
            arrayOf("View Details", "Delete Card")
        }

        AlertDialog.Builder(this)
            .setTitle(card.cardName)
            .setItems(options) { _, which ->
                when (options[which]) {
                    "Make Purchase" -> showMakePurchaseDialog(card)
                    "View Details" -> showCardDetailsDialog(card)
                    "Freeze Card" -> updateCardStatus(card, "FROZEN")
                    "Unfreeze Card" -> updateCardStatus(card, "ACTIVE")
                    "Delete Card" -> showDeleteCardDialog(card)
                }
            }
            .show()
    }

    private fun showCardDetailsDialog(card: FirestoreCard) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_card_details, null)
        
        val tvCardName = dialogView.findViewById<TextView>(R.id.tvCardName)
        val tvCardNumber = dialogView.findViewById<TextView>(R.id.tvCardNumber)
        val tvCardType = dialogView.findViewById<TextView>(R.id.tvCardType)
        val tvCardStatus = dialogView.findViewById<TextView>(R.id.tvCardStatus)
        val tvCardExpiry = dialogView.findViewById<TextView>(R.id.tvCardExpiry)
        val tvCardCVV = dialogView.findViewById<TextView>(R.id.tvCardCVV)
        val ivToggleCVV = dialogView.findViewById<android.widget.ImageView>(R.id.ivToggleCVV)
        
        // Set card details
        tvCardName.text = card.cardName
        tvCardNumber.text = card.getFormattedCardNumber()
        tvCardType.text = card.cardType
        tvCardStatus.text = card.status
        tvCardExpiry.text = "${card.expiryMonth.toString().padStart(2, '0')}/${card.expiryYear}"
        
        // Initially hide CVV
        var isCVVVisible = false
        tvCardCVV.text = "***"
        ivToggleCVV.setImageResource(R.drawable.ic_eye_off)
        
        // Toggle CVV visibility
        ivToggleCVV.setOnClickListener {
            isCVVVisible = !isCVVVisible
            if (isCVVVisible) {
                tvCardCVV.text = card.cvv
                ivToggleCVV.setImageResource(R.drawable.ic_eye_on)
            } else {
                tvCardCVV.text = "***"
                ivToggleCVV.setImageResource(R.drawable.ic_eye_off)
            }
        }
        
        val dialog = AlertDialog.Builder(this)
            .setTitle("Card Details")
            .setView(dialogView)
            .setPositiveButton("OK", null)
            .create()
        
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button?.let {
                // Apply theme-aware text color only
                val typedValue = android.util.TypedValue()
                theme.resolveAttribute(R.attr.buttonTextColor, typedValue, true)
                it.setTextColor(typedValue.data)
                // Keep the default background for floating effect
            }
        }
        
        dialog.show()
    }

    private fun updateCardStatus(card: FirestoreCard, newStatus: String) {
        val cardRepo = FirestoreServiceLocator.cardRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                cardRepo.updateCardStatus(card.cardId, newStatus)
                withContext(Dispatchers.Main) {
                    val statusText = if (newStatus == "FROZEN") "frozen" else "unfrozen"
                    Toast.makeText(this@CardManagementActivity, "Card $statusText successfully", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CardManagementActivity, "Failed to update card: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showDeleteCardDialog(card: FirestoreCard) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_confirmation, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogMessage = dialogView.findViewById<TextView>(R.id.tvDialogMessage)
        val ivDialogIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivDialogIcon)
        val btnDialogPositive = dialogView.findViewById<Button>(R.id.btnDialogPositive)
        val btnDialogNegative = dialogView.findViewById<Button>(R.id.btnDialogNegative)
        
        tvDialogTitle.text = "Delete Card"
        tvDialogMessage.text = "Are you sure you want to delete ${card.cardName}? This action cannot be undone."
        ivDialogIcon.setImageResource(R.drawable.ic_warning_red)
        ivDialogIcon.clearColorFilter()  // icon already red
        btnDialogPositive.text = "Delete"
        btnDialogPositive.setBackgroundResource(R.drawable.red_button_background)
        btnDialogNegative.text = "Cancel"
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        btnDialogPositive.setOnClickListener {
            dialog.dismiss()
            deleteCard(card)
        }
        
        btnDialogNegative.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun deleteCard(card: FirestoreCard) {
        val cardRepo = FirestoreServiceLocator.cardRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                cardRepo.deleteCard(card.cardId)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CardManagementActivity, "Card deleted successfully", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CardManagementActivity, "Failed to delete card: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showMakePurchaseDialog(card: FirestoreCard) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_make_purchase, null)
        val tvPurchaseTitle = dialogView.findViewById<TextView>(R.id.tvPurchaseTitle)
        val tvCardInfo = dialogView.findViewById<TextView>(R.id.tvCardInfo)
        val etMerchantName = dialogView.findViewById<EditText>(R.id.etMerchantName)
        val etPurchaseAmount = dialogView.findViewById<EditText>(R.id.etPurchaseAmount)
        val btnPayPurchase = dialogView.findViewById<Button>(R.id.btnPayPurchase)
        val btnCancelPurchase = dialogView.findViewById<Button>(R.id.btnCancelPurchase)

        tvPurchaseTitle.text = "Make Purchase with ${card.cardName}"
        tvCardInfo.text = "Card: ${card.getMaskedCardNumber()}"
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        btnPayPurchase.setOnClickListener {
            val merchantName = etMerchantName.text.toString().trim()
            val amountText = etPurchaseAmount.text.toString().trim()

            if (merchantName.isBlank()) {
                etMerchantName.error = "Merchant name is required"
                Toast.makeText(this, "Merchant name is required", Toast.LENGTH_SHORT).show()
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }

            if (amountText.isBlank()) {
                etPurchaseAmount.error = "Amount is required"
                Toast.makeText(this, "Amount is required", Toast.LENGTH_SHORT).show()
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }

            val amount = amountText.toDoubleOrNull()
            if (amount == null || amount <= 0) {
                etPurchaseAmount.error = "Please enter a valid amount"
                Toast.makeText(this, "Please enter a valid amount", Toast.LENGTH_SHORT).show()
                hapticFeedback.vibrateError()
                return@setOnClickListener
            }

            val amountCents = (amount * 100).toLong()
            dialog.dismiss()
            processPurchase(card, merchantName, amountCents)
        }
        
        btnCancelPurchase.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun processPurchase(card: FirestoreCard, merchantName: String, amountCents: Long) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val accountRepo = FirestoreServiceLocator.accountRepository
        val transactionRepo = FirestoreServiceLocator.transactionRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Get user's account
                val account = accountRepo.getAccountById(card.accountId)
                if (account == null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@CardManagementActivity, "Account not found", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Purchase failed. Account not found", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                // Check if card is active
                if (card.status != "ACTIVE") {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@CardManagementActivity, "Card is not active. Please unfreeze it first.", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Purchase failed. Card is ${card.status.lowercase()}", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                // Check EAP limit BEFORE processing purchase
                val eapLimitCents = account.eapLimitCents
                val monthlySpending = transactionRepo.getMonthlyEapSpending(account.accountId)
                val remainingEapLimit = eapLimitCents - monthlySpending
                
                if (amountCents > remainingEapLimit) {
                    withContext(Dispatchers.Main) {
                        val eapLimitRands = eapLimitCents / 100.0
                        val remainingRands = remainingEapLimit / 100.0
                        Toast.makeText(this@CardManagementActivity, "Purchase would exceed your monthly EAP limit. You have R${String.format("%.2f", remainingRands)} remaining out of R${String.format("%.2f", eapLimitRands)} monthly limit", Toast.LENGTH_LONG).show()
                        voiceFeedback.speak("Purchase failed. EAP limit exceeded", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }
                
                // Check sufficient balance
                if (account.balanceCents < amountCents) {
                    withContext(Dispatchers.Main) {
                        val balanceRands = account.balanceCents / 100.0
                        Toast.makeText(this@CardManagementActivity, "Insufficient balance. Available: R${String.format("%.2f", balanceRands)}", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Purchase failed. Insufficient balance", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                // Process purchase - ATOMIC TRANSACTION to prevent race conditions
                val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                var newBalance = 0L
                
                try {
                    db.runTransaction { transaction ->
                        val accountRef = db.collection("accounts").document(account.accountId)
                        val accountSnapshot = transaction.get(accountRef)
                        
                        val currentBalance = accountSnapshot.getLong("balanceCents") ?: 0L
                        
                        // Verify account still has sufficient balance (double-check for race condition)
                        if (currentBalance < amountCents) {
                            throw Exception("Insufficient balance. Your current balance is R${String.format("%.2f", currentBalance / 100.0)}")
                        }
                        
                        // Update balance atomically
                        transaction.update(accountRef, "balanceCents", currentBalance - amountCents)
                        
                        newBalance = currentBalance - amountCents
                        
                        null  // Return null on success
                    }.await()
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@CardManagementActivity, "Purchase failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        voiceFeedback.speak("Purchase failed. ${e.message}", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                // Create transaction record (balance already updated atomically)
                val transaction = FirestoreTransaction(
                    accountOwnerId = account.accountId,
                    type = "DEBIT",
                    amountCents = amountCents,
                    description = "Card purchase at $merchantName",
                    recipientUserId = "",
                    senderUserId = userId,
                    cardId = card.cardId
                )
                transactionRepo.createTransaction(transaction)

                withContext(Dispatchers.Main) {
                    val amountRands = amountCents / 100.0
                    val newBalanceRands = newBalance / 100.0
                    Toast.makeText(this@CardManagementActivity, "Purchase successful! R${String.format("%.2f", amountRands)} paid to $merchantName", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    voiceFeedback.speak(
                        "Purchase successful. You paid R${String.format("%.2f", amountRands)} to $merchantName using ${card.cardName}. New balance: R${String.format("%.2f", newBalanceRands)}",
                        checkSettings = true,
                        allowSensitive = true
                    )
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CardManagementActivity, "Purchase failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Purchase failed. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }
}