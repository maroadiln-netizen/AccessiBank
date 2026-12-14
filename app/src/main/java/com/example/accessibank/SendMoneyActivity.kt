package com.example.accessibank

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SearchView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.accessibility.ContextualHelpDialog
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreBeneficiary
import com.example.accessibank.firestore.ui.FirestoreBeneficiaryAdapter
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SendMoneyActivity : BaseActivity() {
    
    private lateinit var btnBack: ImageView
    private lateinit var ivHelp: ImageView // T7
    private lateinit var searchView: SearchView
    private lateinit var llAddBeneficiary: LinearLayout
    private lateinit var rvBeneficiaries: RecyclerView
    private lateinit var tvEmptyBeneficiaries: TextView
    
    private val adapter = FirestoreBeneficiaryAdapter()
    private var allBeneficiaries: List<FirestoreBeneficiary> = listOf()
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_send_money)
        
        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)
        
        initializeViews()
        setupClickListeners()
        setupSearchFunctionality()
        loadBeneficiaries()
    }
    
    private fun initializeViews() {
        btnBack = findViewById<ImageView>(R.id.btnBack)
        ivHelp = findViewById<ImageView>(R.id.ivHelp)
        searchView = findViewById<SearchView>(R.id.searchView)
        llAddBeneficiary = findViewById<LinearLayout>(R.id.llAddBeneficiary)
        rvBeneficiaries = findViewById<RecyclerView>(R.id.recyclerViewBeneficiaries)
        tvEmptyBeneficiaries = findViewById<TextView>(R.id.tvNoBeneficiaries)
        
        rvBeneficiaries.layoutManager = LinearLayoutManager(this)
        rvBeneficiaries.adapter = adapter
        
        // Setup accessibility
        btnBack.contentDescription = "Go back"
        searchView.contentDescription = "Search beneficiaries"
        llAddBeneficiary.contentDescription = "Add new beneficiary"
    }
    
    private fun setupClickListeners() {
        btnBack.setOnClickListener {
            finish()
        }
        ivHelp.setOnClickListener {
            val helpBody = "Select a beneficiary to send money quickly. Use the search field to filter by name, nickname, bank, or account number. Tap Add Beneficiary to store a new recipient."
            ContextualHelpDialog.show(
                this,
                "Send money help",
                helpBody,
                voiceFeedback,
                hapticFeedback
            )
        }
        
        llAddBeneficiary.setOnClickListener {
            showAddBeneficiaryDialog()
        }
        
        // Handle beneficiary selection - navigate to Pay Beneficiary
        adapter.setOnItemClickListener { position ->
            val beneficiary = adapter.getItemAt(position)
            if (beneficiary != null) {
                voiceFeedback.speak("Selected beneficiary ${beneficiary.nickname}", checkSettings = true)
                hapticFeedback.vibrateButtonPress()
                val intent = Intent(this, PayBeneficiaryActivity::class.java).apply {
                    putExtra("beneficiary", beneficiary)
                }
                startActivity(intent)
            }
        }

        adapter.setOnEditClickListener { beneficiary ->
            showEditBeneficiaryDialog(beneficiary)
        }

        adapter.setOnDeleteClickListener { beneficiary ->
            confirmDeleteBeneficiary(beneficiary)
        }
    }
    
    private fun setupSearchFunctionality() {
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                filterBeneficiaries(query)
                return true
            }
            
            override fun onQueryTextChange(newText: String?): Boolean {
                filterBeneficiaries(newText)
                return true
            }
        })
    }
    
    private fun filterBeneficiaries(query: String?) {
        val searchQuery = query?.trim()?.lowercase()
        
        val filteredBeneficiaries = if (searchQuery.isNullOrEmpty()) {
            allBeneficiaries
        } else {
            allBeneficiaries.filter { beneficiary ->
                beneficiary.beneficiaryName.lowercase().contains(searchQuery) ||
                beneficiary.nickname.lowercase().contains(searchQuery) ||
                beneficiary.bankName.lowercase().contains(searchQuery) ||
                beneficiary.beneficiaryAccountNumber.contains(searchQuery)
            }
        }
        
        adapter.updateBeneficiaries(filteredBeneficiaries)
        
        // Show/hide empty state
        if (filteredBeneficiaries.isEmpty()) {
            rvBeneficiaries.visibility = RecyclerView.GONE
            tvEmptyBeneficiaries.visibility = TextView.VISIBLE
            
            if (searchQuery.isNullOrEmpty()) {
                tvEmptyBeneficiaries.text = "No beneficiaries found.\nAdd a beneficiary to start sending money."
            } else {
                tvEmptyBeneficiaries.text = "No beneficiaries match your search.\nTry a different search term."
            }
        } else {
            rvBeneficiaries.visibility = RecyclerView.VISIBLE
            tvEmptyBeneficiaries.visibility = TextView.GONE
        }
    }
    
    private fun loadBeneficiaries() {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"
        
        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                android.util.Log.d("SendMoneyActivity", "Starting to observe beneficiaries for user: $userId")
                beneficiaryRepo.observeBeneficiariesByUserId(userId).collect { beneficiaries ->
                    android.util.Log.d("SendMoneyActivity", "Received ${beneficiaries.size} beneficiaries")
                    withContext(Dispatchers.Main) {
                        allBeneficiaries = beneficiaries
                        filterBeneficiaries(searchView.query.toString())
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("SendMoneyActivity", "Error loading beneficiaries: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    rvBeneficiaries.visibility = RecyclerView.GONE
                    tvEmptyBeneficiaries.visibility = TextView.VISIBLE
                    tvEmptyBeneficiaries.text = "Failed to load beneficiaries: ${e.message}"
                    Toast.makeText(this@SendMoneyActivity, "Failed to load beneficiaries: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun showAddBeneficiaryDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_beneficiary_modern, null)
        
        // Try to find views with both possible ID sets (light mode and dark mode)
        val etBeneficiaryName = dialogView.findViewById<EditText>(R.id.etBeneficiaryName) 
            ?: dialogView.findViewById<EditText>(R.id.etFullName)
        val etAccountNumber = dialogView.findViewById<EditText>(R.id.etBeneficiaryAccountNumber)
            ?: dialogView.findViewById<EditText>(R.id.etAccountNumber)
        val etBankName = dialogView.findViewById<EditText>(R.id.etBankName)
        val etNickname = dialogView.findViewById<EditText>(R.id.etNickname)
        val btnAdd = dialogView.findViewById<Button>(R.id.btnAdd)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)
        
        // Check if any views are null
        if (etBeneficiaryName == null || etAccountNumber == null || etBankName == null || etNickname == null || btnAdd == null || btnCancel == null) {
            android.util.Log.e("SendMoneyActivity", "One or more dialog views are null!")
            Toast.makeText(this, "Error loading dialog", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        btnAdd.setOnClickListener {
            val name = etBeneficiaryName.text.toString()
            val accountNumber = etAccountNumber.text.toString()
            val bankName = etBankName.text.toString()
            val nickname = etNickname.text.toString()
            
            if (name.isBlank() || accountNumber.isBlank() || bankName.isBlank()) {
                Toast.makeText(this, "Please fill in all required fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            
            dialog.dismiss()
            addBeneficiary(name, accountNumber, bankName, nickname)
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }
    
    private fun addBeneficiary(name: String, accountNumber: String, bankName: String, nickname: String) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"
        
        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository
        val accountRepo = FirestoreServiceLocator.accountRepository
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                android.util.Log.d("SendMoneyActivity", "Adding beneficiary: $name, $accountNumber, $bankName, $nickname")
                
                // Check if user is trying to add their own account as beneficiary
                val userAccount = accountRepo.getAccountByUserId(userId)
                if (userAccount != null && userAccount.accountNumber == accountNumber) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@SendMoneyActivity,
                            "You cannot add your own account as a beneficiary.",
                            Toast.LENGTH_LONG
                        ).show()
                        voiceFeedback.speak("You cannot add your own account as a beneficiary", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                // Check for duplicate beneficiaries (same account number for this user)
                val existingBeneficiaries = beneficiaryRepo.getBeneficiariesByUserId(userId)
                val isDuplicate = existingBeneficiaries.any { it.beneficiaryAccountNumber == accountNumber }
                
                if (isDuplicate) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@SendMoneyActivity,
                            "A beneficiary with account number $accountNumber already exists.",
                            Toast.LENGTH_LONG
                        ).show()
                        voiceFeedback.speak("A beneficiary with this account number already exists", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }
                
                val beneficiary = FirestoreBeneficiary(
                    userId = userId,
                    beneficiaryName = name,
                    beneficiaryAccountNumber = accountNumber,
                    bankName = bankName,
                    nickname = nickname
                )
                
                android.util.Log.d("SendMoneyActivity", "Creating beneficiary in Firestore...")
                val beneficiaryId = beneficiaryRepo.createBeneficiary(beneficiary)
                android.util.Log.d("SendMoneyActivity", "Beneficiary created with ID: $beneficiaryId")
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@SendMoneyActivity, "Beneficiary added successfully!", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Beneficiary ${nickname.ifBlank { name }} added successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                android.util.Log.e("SendMoneyActivity", "Error adding beneficiary: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@SendMoneyActivity, "Failed to add beneficiary: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to add beneficiary. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun showEditBeneficiaryDialog(beneficiary: FirestoreBeneficiary) {
        if (DuressSecurityHelper.isAccountLocked(this)) {
            showLockedActionWarning("edit")
            return
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_beneficiary_modern, null)

        val etBeneficiaryName = dialogView.findViewById<EditText>(R.id.etBeneficiaryName)
            ?: dialogView.findViewById(R.id.etFullName)
        val etAccountNumber = dialogView.findViewById<EditText>(R.id.etBeneficiaryAccountNumber)
            ?: dialogView.findViewById(R.id.etAccountNumber)
        val etBankName = dialogView.findViewById<EditText>(R.id.etBankName)
        val etNickname = dialogView.findViewById<EditText>(R.id.etNickname)
        val btnUpdate = dialogView.findViewById<Button>(R.id.btnAdd)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)

        if (etBeneficiaryName == null || etAccountNumber == null || etBankName == null || etNickname == null || btnUpdate == null || btnCancel == null) {
            Toast.makeText(this, "Unable to edit beneficiary right now.", Toast.LENGTH_SHORT).show()
            return
        }

        etBeneficiaryName.setText(beneficiary.beneficiaryName)
        etAccountNumber.setText(beneficiary.beneficiaryAccountNumber)
        etBankName.setText(beneficiary.bankName)
        etNickname.setText(beneficiary.nickname)
        btnUpdate.text = "Update"

        val dialog = AlertDialog.Builder(this)
            .setTitle("Edit Beneficiary")
            .setView(dialogView)
            .create()

        btnUpdate.setOnClickListener {
            val name = etBeneficiaryName.text.toString()
            val accountNumber = etAccountNumber.text.toString()
            val bankName = etBankName.text.toString()
            val nicknameValue = etNickname.text.toString()

            if (name.isBlank() || accountNumber.isBlank() || bankName.isBlank()) {
                Toast.makeText(this, "Please fill in all required fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()
            updateBeneficiary(beneficiary, name, accountNumber, bankName, nicknameValue)
        }

        btnCancel.setOnClickListener { dialog.dismiss() }

        dialog.show()
    }

    private fun updateBeneficiary(
        originalBeneficiary: FirestoreBeneficiary,
        name: String,
        accountNumber: String,
        bankName: String,
        nickname: String
    ) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"
        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository
        val accountRepo = FirestoreServiceLocator.accountRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userAccount = accountRepo.getAccountByUserId(userId)
                if (userAccount != null && userAccount.accountNumber == accountNumber) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@SendMoneyActivity,
                            "You cannot add your own account as a beneficiary.",
                            Toast.LENGTH_LONG
                        ).show()
                        voiceFeedback.speak("You cannot add your own account as a beneficiary", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                val existingBeneficiaries = beneficiaryRepo.getBeneficiariesByUserId(userId)
                val isDuplicate = existingBeneficiaries.any {
                    it.beneficiaryAccountNumber == accountNumber &&
                        it.beneficiaryId != originalBeneficiary.beneficiaryId
                }

                if (isDuplicate) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@SendMoneyActivity,
                            "A beneficiary with account number $accountNumber already exists.",
                            Toast.LENGTH_LONG
                        ).show()
                        voiceFeedback.speak("A beneficiary with this account number already exists", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                val updatedBeneficiary = originalBeneficiary.copy(
                    beneficiaryName = name,
                    beneficiaryAccountNumber = accountNumber,
                    bankName = bankName,
                    nickname = nickname
                )

                beneficiaryRepo.updateBeneficiary(updatedBeneficiary)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@SendMoneyActivity, "Beneficiary updated successfully!", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Beneficiary ${nickname.ifBlank { name }} updated successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@SendMoneyActivity, "Failed to update beneficiary: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to update beneficiary. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun confirmDeleteBeneficiary(beneficiary: FirestoreBeneficiary) {
        if (DuressSecurityHelper.isAccountLocked(this)) {
            showLockedActionWarning("delete")
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Delete Beneficiary")
            .setMessage("Are you sure you want to delete ${beneficiary.beneficiaryName}? This action cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                performDeleteBeneficiary(beneficiary)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun performDeleteBeneficiary(beneficiary: FirestoreBeneficiary) {
        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                beneficiaryRepo.deleteBeneficiary(beneficiary.beneficiaryId)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@SendMoneyActivity, "Beneficiary deleted successfully!", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Beneficiary ${beneficiary.nickname.ifBlank { beneficiary.beneficiaryName }} deleted successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@SendMoneyActivity, "Failed to delete beneficiary: ${e.message}", Toast.LENGTH_SHORT).show()
                    voiceFeedback.speak("Failed to delete beneficiary. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun showLockedActionWarning(action: String) {
        Toast.makeText(this, "Cannot $action beneficiaries while the account is locked.", Toast.LENGTH_LONG).show()
        voiceFeedback.speak("Action unavailable while account is locked", checkSettings = true)
        hapticFeedback.vibrateError()
    }
}
