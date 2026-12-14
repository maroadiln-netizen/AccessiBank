package com.example.accessibank

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.ImageView
import android.widget.SearchView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreTransaction
import com.example.accessibank.firestore.ui.FirestoreTransactionAdapter
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FirestoreTransactionsActivity : BaseActivity() {

    private lateinit var rv: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var searchView: SearchView
    private lateinit var btnFilter: Button
    private lateinit var btnSort: Button
    private lateinit var ivBack: ImageView
    private val adapter = FirestoreTransactionAdapter()
    private var allTransactions: List<FirestoreTransaction> = listOf()
    private var currentFilter: String = "ALL" // ALL, DEBIT, CREDIT
    private var sortDescending: Boolean = true
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transactions)

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        rv = findViewById(R.id.rvAllTransactions)
        emptyView = findViewById(R.id.tvAllEmpty)
        searchView = findViewById(R.id.searchView)
        btnFilter = findViewById(R.id.btnFilter)
        btnSort = findViewById(R.id.btnSort)
        ivBack = findViewById(R.id.ivBack)

        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        // Set up long press to delete
        adapter.setOnItemLongClickListener { position ->
            val transaction = adapter.getItemAt(position)
            if (transaction != null) {
                showDeleteDialog(transaction)
            }
            true
        }

        // Set up search functionality
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                filterTransactions(query)
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                filterTransactions(newText)
                return true
            }
        })

        // Set up filter button
        btnFilter.setOnClickListener {
            showFilterDialog()
        }

        // Set up sort button
        btnSort.setOnClickListener {
            showSortDialog()
        }

        ivBack.setOnClickListener {
            finish()
        }

        // Initialize button text
        updateFilterButtonText()
        updateSortButtonText()

        // Load transactions for current user
        loadTransactions()
    }

    private fun loadTransactions() {
        val session = SessionManager(this)
        val sessionUserId = session.getSessionUserIdString()
        val userId = sessionUserId ?: "default"

        // Get account for user
        val accountRepo = FirestoreServiceLocator.accountRepository
        val transactionRepo = FirestoreServiceLocator.transactionRepository

        // Use coroutine scope for suspend functions
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val account = accountRepo.getAccountByUserId(userId)
                if (account != null) {
                    // Start real-time listener for all transactions
                    transactionRepo.observeAllTransactions(account.accountId).collect { transactions ->
                        runOnUiThread {
                            allTransactions = transactions
                            filterTransactions(searchView.query.toString())
                        }
                    }
                } else {
                    runOnUiThread {
                        rv.visibility = RecyclerView.GONE
                        emptyView.visibility = TextView.VISIBLE
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    rv.visibility = RecyclerView.GONE
                    emptyView.visibility = TextView.VISIBLE
                    Toast.makeText(this@FirestoreTransactionsActivity, "Failed to load transactions: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun filterTransactions(query: String?) {
        var filtered = allTransactions

        // Filter by type (DEBIT/CREDIT/ALL)
        if (currentFilter != "ALL") {
            filtered = filtered.filter { it.type == currentFilter }
        }

        // Filter by search query (description or amount)
        if (!query.isNullOrBlank()) {
            filtered = filtered.filter { transaction ->
                val amountText = "${transaction.amountCents / 100}.${(transaction.amountCents % 100).toString().padStart(2, '0')}"
                transaction.description.contains(query, ignoreCase = true) || 
                amountText.contains(query, ignoreCase = true)
            }
        }

        // Sort by date
        filtered = if (sortDescending) {
            filtered.sortedByDescending { it.dateUtcMillis?.time ?: 0L }
        } else {
            filtered.sortedBy { it.dateUtcMillis?.time ?: 0L }
        }

        // Update UI
        if (filtered.isNotEmpty()) {
            adapter.updateTransactions(filtered)
            rv.visibility = RecyclerView.VISIBLE
            emptyView.visibility = TextView.GONE
        } else {
            adapter.updateTransactions(emptyList())
            rv.visibility = RecyclerView.GONE
            emptyView.visibility = TextView.VISIBLE
        }
    }

    private fun updateFilterButtonText() {
        val filterText = when (currentFilter) {
            "ALL" -> "Filter: All"
            "DEBIT" -> "Filter: Debit"
            "CREDIT" -> "Filter: Credit"
            else -> "Filter"
        }
        btnFilter.text = filterText
    }

    private fun updateSortButtonText() {
        val sortText = if (sortDescending) "Sort: Newest First" else "Sort: Oldest First"
        btnSort.text = sortText
    }

    private fun showFilterDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_choice, null)
        val tvChoiceTitle = dialogView.findViewById<TextView>(R.id.tvChoiceTitle)
        val ivChoiceIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivChoiceIcon)
        val rgChoices = dialogView.findViewById<android.widget.RadioGroup>(R.id.rgChoices)
        val btnChoiceApply = dialogView.findViewById<Button>(R.id.btnChoiceApply)
        val btnChoiceCancel = dialogView.findViewById<Button>(R.id.btnChoiceCancel)
        
        tvChoiceTitle.text = "Filter Transactions"
        ivChoiceIcon.setImageResource(R.drawable.ic_more_vert)
        
        // Create radio buttons
        val options = arrayOf("All Transactions", "Sent (Debit)", "Received (Credit)")
        val currentSelection = when (currentFilter) {
            "ALL" -> 0
            "DEBIT" -> 1
            "CREDIT" -> 2
            else -> 0
        }
        
        options.forEachIndexed { index, option ->
            val radioButton = android.widget.RadioButton(this)
            radioButton.text = option
            radioButton.textSize = 16f
            val typedValue = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.textColorPrimary, typedValue, true)
            radioButton.setTextColor(getColor(typedValue.resourceId))
            radioButton.setPadding(16, 16, 16, 16)
            radioButton.id = index
            radioButton.isChecked = index == currentSelection
            rgChoices.addView(radioButton)
        }
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        // Accessibility: Announce dialog and set focus
        dialog.setOnShowListener {
            tvChoiceTitle.announceForAccessibility("Filter transactions dialog opened. Select a filter option.")
            rgChoices.requestFocus()
        }
        
        btnChoiceApply.setOnClickListener {
            val selectedId = rgChoices.checkedRadioButtonId
            currentFilter = when (selectedId) {
                0 -> "ALL"
                1 -> "DEBIT"
                2 -> "CREDIT"
                else -> "ALL"
            }
            updateFilterButtonText()
            filterTransactions(searchView.query.toString())
            
            val filterMessage = when (currentFilter) {
                "ALL" -> "Showing all transactions"
                "DEBIT" -> "Showing sent transactions only"
                "CREDIT" -> "Showing received transactions only"
                else -> "Filter applied"
            }
            voiceFeedback.speak(filterMessage, checkSettings = true)
            hapticFeedback.vibrateSuccess()
            
            dialog.dismiss()
        }
        
        btnChoiceCancel.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun showSortDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_choice, null)
        val tvChoiceTitle = dialogView.findViewById<TextView>(R.id.tvChoiceTitle)
        val ivChoiceIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivChoiceIcon)
        val rgChoices = dialogView.findViewById<android.widget.RadioGroup>(R.id.rgChoices)
        val btnChoiceApply = dialogView.findViewById<Button>(R.id.btnChoiceApply)
        val btnChoiceCancel = dialogView.findViewById<Button>(R.id.btnChoiceCancel)
        
        tvChoiceTitle.text = "Sort Transactions"
        ivChoiceIcon.setImageResource(R.drawable.ic_arrow_forward)
        
        // Create radio buttons
        val options = arrayOf("Newest First", "Oldest First")
        val currentSelection = if (sortDescending) 0 else 1
        
        options.forEachIndexed { index, option ->
            val radioButton = android.widget.RadioButton(this)
            radioButton.text = option
            radioButton.textSize = 16f
            val typedValue = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.textColorPrimary, typedValue, true)
            radioButton.setTextColor(getColor(typedValue.resourceId))
            radioButton.setPadding(16, 16, 16, 16)
            radioButton.id = index
            radioButton.isChecked = index == currentSelection
            rgChoices.addView(radioButton)
        }
        
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        // Accessibility: Announce dialog and set focus
        dialog.setOnShowListener {
            tvChoiceTitle.announceForAccessibility("Sort transactions dialog opened. Select a sort option.")
            rgChoices.requestFocus()
        }
        
        btnChoiceApply.setOnClickListener {
            val selectedId = rgChoices.checkedRadioButtonId
            sortDescending = selectedId == 0
            updateSortButtonText()
            filterTransactions(searchView.query.toString())
            
            val sortMessage = if (sortDescending) "Sorting by newest first" else "Sorting by oldest first"
            voiceFeedback.speak(sortMessage, checkSettings = true)
            hapticFeedback.vibrateSuccess()
            
            dialog.dismiss()
        }
        
        btnChoiceCancel.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun showDeleteDialog(transaction: FirestoreTransaction) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_confirmation, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogMessage = dialogView.findViewById<TextView>(R.id.tvDialogMessage)
        val ivDialogIcon = dialogView.findViewById<android.widget.ImageView>(R.id.ivDialogIcon)
        val btnDialogPositive = dialogView.findViewById<Button>(R.id.btnDialogPositive)
        val btnDialogNegative = dialogView.findViewById<Button>(R.id.btnDialogNegative)
        
        tvDialogTitle.text = "Delete Transaction"
        tvDialogMessage.text = "Are you sure you want to delete this transaction? This action cannot be undone."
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
            deleteTransaction(transaction)
        }
        
        btnDialogNegative.setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.show()
    }

    private fun deleteTransaction(transaction: FirestoreTransaction) {
        val transactionRepo = FirestoreServiceLocator.transactionRepository
        CoroutineScope(Dispatchers.IO).launch {
            try {
                transactionRepo.deleteTransaction(transaction.transactionId)
                runOnUiThread {
                    Toast.makeText(this@FirestoreTransactionsActivity, "Transaction deleted", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Transaction deleted successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                    loadTransactions() // Refresh the list
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this@FirestoreTransactionsActivity, "Failed to delete transaction: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to delete transaction. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }
}
