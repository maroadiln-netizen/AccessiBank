package com.example.accessibank

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreDebitOrder
import com.example.accessibank.firestore.ui.FirestoreDebitOrderAdapter
import com.example.accessibank.security.DuressPinConfirmationSheet
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.session.SessionManager
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

class DebitOrdersActivity : BaseActivity() {

    private lateinit var ivBack: android.widget.ImageView
    private lateinit var rvDebitOrders: RecyclerView
    private lateinit var tvEmptyDebitOrders: TextView
    private lateinit var fabAddDebitOrder: FloatingActionButton
    private val adapter = FirestoreDebitOrderAdapter()
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_debit_orders)

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        ivBack = findViewById(R.id.ivBack)
        rvDebitOrders = findViewById(R.id.rvDebitOrders)
        tvEmptyDebitOrders = findViewById(R.id.tvEmptyDebitOrders)
        fabAddDebitOrder = findViewById(R.id.fabAddDebitOrder)

        rvDebitOrders.layoutManager = LinearLayoutManager(this)
        rvDebitOrders.adapter = adapter

        ivBack.setOnClickListener {
            finish()
        }

        adapter.setOnItemClickListener { position ->
            val debitOrder = adapter.getItemAt(position)
            if (debitOrder != null) {
                showDebitOrderOptionsDialog(debitOrder)
            }
        }

        fabAddDebitOrder.setOnClickListener {
            if (DuressSecurityHelper.isAccountLocked(this)) {
                showDebitActionBlockedError()
            } else {
                showCreateDebitOrderDialog()
            }
        }

        // Load debit orders for current user
        loadDebitOrders()
    }

    private fun loadDebitOrders() {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val debitOrderRepo = FirestoreServiceLocator.debitOrderRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                debitOrderRepo.getDebitOrdersForUser(userId).collect { allDebitOrders ->
                    withContext(Dispatchers.Main) {
                        // Filter out reversed, rejected, and failed debit orders
                        val activeDebitOrders = allDebitOrders.filter { debitOrder ->
                            debitOrder.status in listOf("ACTIVE", "PENDING_APPROVAL", "STOPPED")
                        }
                        
                        if (activeDebitOrders.isNotEmpty()) {
                            adapter.updateDebitOrders(activeDebitOrders)
                            rvDebitOrders.visibility = RecyclerView.VISIBLE
                            tvEmptyDebitOrders.visibility = TextView.GONE
                        } else {
                            rvDebitOrders.visibility = RecyclerView.GONE
                            tvEmptyDebitOrders.visibility = TextView.VISIBLE
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    rvDebitOrders.visibility = RecyclerView.GONE
                    tvEmptyDebitOrders.visibility = TextView.VISIBLE
                    Toast.makeText(this@DebitOrdersActivity, "Failed to load debit orders: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showDebitOrderOptionsDialog(debitOrder: FirestoreDebitOrder) {
        val options = when (debitOrder.status) {
            "ACTIVE" -> arrayOf("View Details", "Stop Debit Order", "Reverse Debit Order")
            "PENDING_APPROVAL" -> arrayOf("View Details", "Approve", "Reject")
            "STOPPED" -> arrayOf("View Details", "Reactivate")
            "FAILED" -> arrayOf("View Details", "Delete")
            else -> arrayOf("View Details")
        }

        AlertDialog.Builder(this)
            .setTitle(debitOrder.companyName)
            .setItems(options) { _, which ->
                when (options[which]) {
                    "View Details" -> showDebitOrderDetailsDialog(debitOrder)
                    "Stop Debit Order" -> requestPinForDebitAction("Stop debit order") {
                        updateDebitOrderStatus(debitOrder, "STOPPED", "stopped")
                    }
                    "Reverse Debit Order" -> showReverseConfirmation(debitOrder)
                    "Approve" -> requestPinForDebitAction("Approve debit order") {
                        updateDebitOrderStatus(debitOrder, "ACTIVE", "approved")
                    }
                    "Reject" -> requestPinForDebitAction("Reject debit order") {
                        updateDebitOrderStatus(debitOrder, "REJECTED", "rejected")
                    }
                    "Reactivate" -> requestPinForDebitAction("Reactivate debit order") {
                        updateDebitOrderStatus(debitOrder, "ACTIVE", "reactivated")
                    }
                    "Delete" -> deleteDebitOrder(debitOrder)
                }
            }
            .show()
    }

    private fun showDebitOrderDetailsDialog(debitOrder: FirestoreDebitOrder) {
        val rands = debitOrder.amountCents / 100
        val cents = debitOrder.amountCents % 100
        
        val message = """
            Company: ${debitOrder.companyName}
            Amount: R ${rands}.${cents.toString().padStart(2, '0')}
            Frequency: ${debitOrder.frequency}
            Status: ${debitOrder.status}
            Next Payment: ${if (debitOrder.nextPaymentDate != null) debitOrder.nextPaymentDate.toString() else "Not scheduled"}
        """.trimIndent()

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_info, null)
        val tvInfoTitle = dialogView.findViewById<TextView>(R.id.tvInfoTitle)
        val tvInfoMessage = dialogView.findViewById<TextView>(R.id.tvInfoMessage)
        val ivInfoIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivInfoIcon)
        val btnInfoOk = dialogView.findViewById<Button>(R.id.btnInfoOk)
        
        tvInfoTitle.text = "Debit Order Details"
        tvInfoMessage.text = message
        ivInfoIcon.setImageResource(R.drawable.ic_report_problem)
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        btnInfoOk.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun showReverseConfirmation(debitOrder: FirestoreDebitOrder) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_confirmation, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogMessage = dialogView.findViewById<TextView>(R.id.tvDialogMessage)
        val ivDialogIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivDialogIcon)
        val btnDialogPositive = dialogView.findViewById<Button>(R.id.btnDialogPositive)
        val btnDialogNegative = dialogView.findViewById<Button>(R.id.btnDialogNegative)
        
        tvDialogTitle.text = "Reverse Debit Order"
        tvDialogMessage.text = "Are you sure you want to reverse this debit order? This will cancel the last payment and credit your account."
        ivDialogIcon.setImageResource(R.drawable.ic_arrow_back)
        ivDialogIcon.setColorFilter(getColor(R.color.primary))
        btnDialogPositive.text = "Reverse"
        btnDialogNegative.text = "Cancel"
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        btnDialogPositive.setOnClickListener {
            dialog.dismiss()
            requestPinForDebitAction("Reverse debit order") {
                updateDebitOrderStatus(debitOrder, "REVERSED", "reversed")
            }
        }
        
        btnDialogNegative.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun updateDebitOrderStatus(debitOrder: FirestoreDebitOrder, newStatus: String, actionText: String) {
        val debitOrderRepo = FirestoreServiceLocator.debitOrderRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                debitOrderRepo.updateDebitOrderStatus(debitOrder.debitOrderId, newStatus)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DebitOrdersActivity, "Debit order $actionText successfully", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    voiceFeedback.speak("Debit order for ${debitOrder.companyName} $actionText successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DebitOrdersActivity, "Failed to $actionText debit order: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to $actionText debit order. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun deleteDebitOrder(debitOrder: FirestoreDebitOrder) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_confirmation, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogMessage = dialogView.findViewById<TextView>(R.id.tvDialogMessage)
        val ivDialogIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivDialogIcon)
        val btnDialogPositive = dialogView.findViewById<Button>(R.id.btnDialogPositive)
        val btnDialogNegative = dialogView.findViewById<Button>(R.id.btnDialogNegative)
        
        tvDialogTitle.text = "Delete Debit Order"
        tvDialogMessage.text = "Are you sure you want to delete this failed debit order? This action cannot be undone."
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
            requestPinForDebitAction("Delete debit order") {
                performDeleteDebitOrder(debitOrder)
            }
        }
        
        btnDialogNegative.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun performDeleteDebitOrder(debitOrder: FirestoreDebitOrder) {
        val debitOrderRepo = FirestoreServiceLocator.debitOrderRepository
        CoroutineScope(Dispatchers.IO).launch {
            try {
                debitOrderRepo.deleteDebitOrder(debitOrder.debitOrderId)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DebitOrdersActivity, "Debit order deleted successfully", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Debit order for ${debitOrder.companyName} deleted successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DebitOrdersActivity, "Failed to delete debit order: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to delete debit order. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun showCreateDebitOrderDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_create_debit_order, null)
        
        val etCompanyName = dialogView.findViewById<EditText>(R.id.etCompanyName)
        val etAmount = dialogView.findViewById<EditText>(R.id.etAmount)
        val spFrequency = dialogView.findViewById<Spinner>(R.id.spFrequency)
        val etAccountNumber = dialogView.findViewById<EditText>(R.id.etAccountNumber)
        val tvNextPaymentDate = dialogView.findViewById<TextView>(R.id.tvNextPaymentDate)
        
            // Setup frequency spinner (including test frequencies)
            val frequencyOptions = arrayOf("MONTHLY", "WEEKLY", "DAILY", "TEST_10_SEC", "TEST_20_SEC", "TEST_30_SEC")
            val frequencyAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, frequencyOptions)
            frequencyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spFrequency.adapter = frequencyAdapter
            spFrequency.setSelection(0) // Default to MONTHLY
        
        var selectedDate = Calendar.getInstance()
        
        tvNextPaymentDate.setOnClickListener {
            val datePickerDialog = DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    selectedDate.set(year, month, dayOfMonth)
                    tvNextPaymentDate.text = String.format("%04d-%02d-%02d", year, month + 1, dayOfMonth)
                },
                selectedDate.get(Calendar.YEAR),
                selectedDate.get(Calendar.MONTH),
                selectedDate.get(Calendar.DAY_OF_MONTH)
            )
            datePickerDialog.datePicker.minDate = System.currentTimeMillis()
            datePickerDialog.show()
        }
        
        // Set default date to today
        tvNextPaymentDate.text = String.format(
            "%04d-%02d-%02d",
            selectedDate.get(Calendar.YEAR),
            selectedDate.get(Calendar.MONTH) + 1,
            selectedDate.get(Calendar.DAY_OF_MONTH)
        )
        
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)
        val btnCreate = dialogView.findViewById<Button>(R.id.btnCreate)
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        btnCancel.setOnClickListener {
            dialog.dismiss()
        }
        
        btnCreate.setOnClickListener {
            val companyName = etCompanyName.text.toString().trim()
            val amountText = etAmount.text.toString().trim()
            val accountNumber = etAccountNumber.text.toString().trim()
            val frequency = spFrequency.selectedItem.toString()
            
            if (companyName.isBlank()) {
                etCompanyName.error = "Company name is required"
                etCompanyName.requestFocus()
                return@setOnClickListener
            }
            
            if (amountText.isBlank()) {
                etAmount.error = "Amount is required"
                etAmount.requestFocus()
                return@setOnClickListener
            }
            
            if (accountNumber.isBlank()) {
                etAccountNumber.error = "Account number is required"
                etAccountNumber.requestFocus()
                return@setOnClickListener
            }
            
            val amount = amountText.toDoubleOrNull()
            if (amount == null || amount <= 0) {
                etAmount.error = "Please enter a valid amount"
                etAmount.requestFocus()
                return@setOnClickListener
            }
            
            val amountCents = (amount * 100).toLong()
            dialog.dismiss()
            requestPinForDebitAction("Create debit order for $companyName") {
                createDebitOrder(companyName, amountCents, frequency, accountNumber, selectedDate.time)
            }
        }
        
        dialog.show()
    }

    private fun requestPinForDebitAction(actionDescription: String, onConfirmed: () -> Unit) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString()
        if (userId == null) {
            Toast.makeText(this, "Session expired. Please log in again.", Toast.LENGTH_SHORT).show()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            val snapshot = DuressSecurityHelper.refreshUserSecuritySnapshot(this@DebitOrdersActivity, userId)
            withContext(Dispatchers.Main) {
                if (snapshot == null) {
                    Toast.makeText(this@DebitOrdersActivity, "Unable to verify PIN right now. Please try again.", Toast.LENGTH_SHORT).show()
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
                            if (DuressSecurityHelper.isAccountLocked(this@DebitOrdersActivity)) {
                                showDebitActionBlockedError()
                            } else {
                                voiceFeedback.speak("$actionDescription confirmed. Processing now.", checkSettings = true)
                                hapticFeedback.vibrateSuccess()
                                onConfirmed()
                            }
                        }
                        DuressPinConfirmationSheet.Result.DURESS -> {
                            CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    DuressSecurityHelper.lockAccount(this@DebitOrdersActivity, userId, "debit_order_action")
                                } catch (e: Exception) {
                                    android.util.Log.e("DebitOrdersActivity", "Failed to lock account after duress PIN", e)
                                }
                            }
                            showDebitActionBlockedError()
                        }
                        DuressPinConfirmationSheet.Result.CANCELLED -> {
                            Toast.makeText(this@DebitOrdersActivity, "Action cancelled", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                sheet.show()
            }
        }
    }

    private fun showDebitActionBlockedError() {
        val message = DuressSecurityHelper.buildTransactionBlockedMessage()
        AlertDialog.Builder(this)
            .setTitle("Action unavailable")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
        voiceFeedback.speak("Action unavailable. Please contact support.", checkSettings = true)
        hapticFeedback.vibrateNotification()
    }
    
    private fun createDebitOrder(
        companyName: String,
        amountCents: Long,
        frequency: String,
        accountNumber: String,
        nextPaymentDate: Date
    ) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"
        
        val debitOrder = FirestoreDebitOrder(
            userId = userId,
            accountId = accountNumber, // Store account number in accountId field
            companyName = companyName,
            amountCents = amountCents,
            frequency = frequency,
            status = "PENDING_APPROVAL",
            nextPaymentDate = nextPaymentDate,
            requiresApproval = true
        )
        
        val debitOrderRepo = FirestoreServiceLocator.debitOrderRepository
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                debitOrderRepo.createDebitOrder(debitOrder)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DebitOrdersActivity, "Debit order created successfully", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    val amountRands = amountCents / 100.0
                    voiceFeedback.speak(
                        "Debit order for ${companyName} created successfully. Amount: R${String.format("%.2f", amountRands)}",
                        checkSettings = true,
                        allowSensitive = true
                    )
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@DebitOrdersActivity, "Failed to create debit order: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to create debit order. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }
}

