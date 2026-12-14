package com.example.accessibank

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreBeneficiary
import com.example.accessibank.firestore.ui.FirestoreBeneficiaryAdapter
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BeneficiariesActivity : BaseActivity() {

    private lateinit var btnAddBeneficiary: Button
    private lateinit var rvBeneficiaries: RecyclerView
    private lateinit var tvEmptyBeneficiaries: TextView
    private lateinit var ivBack: ImageView
    private val adapter = FirestoreBeneficiaryAdapter()
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_beneficiaries)

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        btnAddBeneficiary = findViewById(R.id.btnAddBeneficiary)
        rvBeneficiaries = findViewById(R.id.rvBeneficiaries)
        tvEmptyBeneficiaries = findViewById(R.id.tvEmptyBeneficiaries)
        ivBack = findViewById(R.id.ivBack)

        rvBeneficiaries.layoutManager = LinearLayoutManager(this)
        rvBeneficiaries.adapter = adapter

        btnAddBeneficiary.setOnClickListener {
            showAddBeneficiaryDialog()
        }

        ivBack.setOnClickListener {
            finish()
        }

        adapter.setOnItemClickListener { position ->
            val beneficiary = adapter.getItemAt(position)
            if (beneficiary != null) {
                payBeneficiary(beneficiary)
            }
        }

        adapter.setOnEditClickListener { beneficiary ->
            android.util.Log.d("BeneficiariesActivity", "Edit listener called for: ${beneficiary.beneficiaryName}")
            editBeneficiary(beneficiary)
        }

        adapter.setOnDeleteClickListener { beneficiary ->
            android.util.Log.d("BeneficiariesActivity", "Delete listener called for: ${beneficiary.beneficiaryName}")
            deleteBeneficiary(beneficiary)
        }
        
        android.util.Log.d("BeneficiariesActivity", "Listeners set on adapter")

        // Load beneficiaries for current user
        loadBeneficiaries()
    }

    private fun loadBeneficiaries() {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                beneficiaryRepo.observeBeneficiariesByUserId(userId).collect { beneficiaries ->
                    withContext(Dispatchers.Main) {
                        if (beneficiaries.isNotEmpty()) {
                            adapter.updateBeneficiaries(beneficiaries)
                            rvBeneficiaries.visibility = RecyclerView.VISIBLE
                            tvEmptyBeneficiaries.visibility = TextView.GONE
                        } else {
                            rvBeneficiaries.visibility = RecyclerView.GONE
                            tvEmptyBeneficiaries.visibility = TextView.VISIBLE
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    rvBeneficiaries.visibility = RecyclerView.GONE
                    tvEmptyBeneficiaries.visibility = TextView.VISIBLE
                    Toast.makeText(this@BeneficiariesActivity, "Failed to load beneficiaries: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showAddBeneficiaryDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_beneficiary_modern, null)
        
        // Debug: Check if dialogView is null
        if (dialogView == null) {
            android.util.Log.e("BeneficiariesActivity", "Dialog view is null!")
            Toast.makeText(this, "Error loading dialog", Toast.LENGTH_SHORT).show()
            return
        }
        
        // Try to find views with both possible ID sets (light mode and dark mode)
        val etBeneficiaryName = dialogView.findViewById<EditText>(R.id.etBeneficiaryName) 
            ?: dialogView.findViewById<EditText>(R.id.etFullName)
        val etAccountNumber = dialogView.findViewById<EditText>(R.id.etBeneficiaryAccountNumber)
            ?: dialogView.findViewById<EditText>(R.id.etAccountNumber)
        val etBankName = dialogView.findViewById<EditText>(R.id.etBankName)
        val etNickname = dialogView.findViewById<EditText>(R.id.etNickname)
        val btnAdd = dialogView.findViewById<Button>(R.id.btnAdd)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)
        
        // Debug: Check if any EditText is null
        android.util.Log.d("BeneficiariesActivity", "etBeneficiaryName: $etBeneficiaryName")
        android.util.Log.d("BeneficiariesActivity", "etAccountNumber: $etAccountNumber")
        android.util.Log.d("BeneficiariesActivity", "etBankName: $etBankName")
        android.util.Log.d("BeneficiariesActivity", "etNickname: $etNickname")
        android.util.Log.d("BeneficiariesActivity", "btnAdd: $btnAdd")
        android.util.Log.d("BeneficiariesActivity", "btnCancel: $btnCancel")
        
        if (etBeneficiaryName == null || etAccountNumber == null || etBankName == null || etNickname == null || btnAdd == null || btnCancel == null) {
            android.util.Log.e("BeneficiariesActivity", "One or more views are null!")
            Toast.makeText(this, "Error loading dialog views", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(this, "Name, account number, and bank name are required", Toast.LENGTH_SHORT).show()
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
                // Check if user is trying to add their own account as beneficiary
                val userAccount = accountRepo.getAccountByUserId(userId)
                if (userAccount != null && userAccount.accountNumber == accountNumber) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@BeneficiariesActivity,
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
                            this@BeneficiariesActivity,
                            "A beneficiary with account number $accountNumber already exists.",
                            Toast.LENGTH_LONG
                        ).show()
                        voiceFeedback.speak("A beneficiary with this account number already exists", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                val newBeneficiary = FirestoreBeneficiary(
                    userId = userId,
                    beneficiaryName = name,
                    beneficiaryAccountNumber = accountNumber,
                    bankName = bankName,
                    nickname = nickname
                )

                beneficiaryRepo.createBeneficiary(newBeneficiary)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@BeneficiariesActivity, "Beneficiary added successfully!", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    voiceFeedback.speak("Beneficiary $nickname added successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@BeneficiariesActivity, "Failed to add beneficiary: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to add beneficiary. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }


    private fun payBeneficiary(beneficiary: FirestoreBeneficiary) {
        val intent = Intent(this, PayBeneficiaryActivity::class.java).apply {
            putExtra("beneficiary", beneficiary)
        }
        payBeneficiaryLauncher.launch(intent)
    }

    private val payBeneficiaryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val paymentSuccess = result.data?.getBooleanExtra("payment_success", false) ?: false
            val beneficiaryName = result.data?.getStringExtra("beneficiary_name") ?: ""
            val amount = result.data?.getDoubleExtra("amount", 0.0) ?: 0.0
            
            if (paymentSuccess) {
                Toast.makeText(this, "Payment of R${String.format("%.2f", amount)} to $beneficiaryName successful!", Toast.LENGTH_LONG).show()
                
                // Set result to indicate payment was made - this will trigger dashboard refresh
                val returnIntent = Intent().apply {
                    putExtra("payment_made", true)
                    putExtra("payment_amount", amount)
                    putExtra("payment_recipient", beneficiaryName)
                }
                setResult(RESULT_OK, returnIntent)
            }
        }
    }

    private fun editBeneficiary(beneficiary: FirestoreBeneficiary) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_beneficiary_modern, null)
        val etBeneficiaryName = dialogView.findViewById<EditText>(R.id.etBeneficiaryName)
        val etAccountNumber = dialogView.findViewById<EditText>(R.id.etBeneficiaryAccountNumber)
        val etBankName = dialogView.findViewById<EditText>(R.id.etBankName)
        val etNickname = dialogView.findViewById<EditText>(R.id.etNickname)
        val btnAdd = dialogView.findViewById<Button>(R.id.btnAdd)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)

        // Pre-fill with existing data
        etBeneficiaryName.setText(beneficiary.beneficiaryName)
        etAccountNumber.setText(beneficiary.beneficiaryAccountNumber)
        etBankName.setText(beneficiary.bankName)
        etNickname.setText(beneficiary.nickname)
        btnAdd.text = "Update"

        val dialog = AlertDialog.Builder(this)
            .setTitle("Edit Beneficiary")
            .setView(dialogView)
            .create()

        btnAdd.setOnClickListener {
            val name = etBeneficiaryName.text.toString()
            val accountNumber = etAccountNumber.text.toString()
            val bankName = etBankName.text.toString()
            val nickname = etNickname.text.toString()

            if (name.isBlank() || accountNumber.isBlank() || bankName.isBlank()) {
                Toast.makeText(this, "Name, account number, and bank name are required", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()
            updateBeneficiary(beneficiary, name, accountNumber, bankName, nickname)
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun updateBeneficiary(originalBeneficiary: FirestoreBeneficiary, name: String, accountNumber: String, bankName: String, nickname: String) {
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository
        val accountRepo = FirestoreServiceLocator.accountRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Check if user is trying to add their own account as beneficiary
                val userAccount = accountRepo.getAccountByUserId(userId)
                if (userAccount != null && userAccount.accountNumber == accountNumber) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@BeneficiariesActivity,
                            "You cannot add your own account as a beneficiary.",
                            Toast.LENGTH_LONG
                        ).show()
                        voiceFeedback.speak("You cannot add your own account as a beneficiary", checkSettings = true)
                        hapticFeedback.vibrateError()
                    }
                    return@launch
                }

                // Check for duplicate beneficiaries (same account number for this user, excluding current beneficiary)
                val existingBeneficiaries = beneficiaryRepo.getBeneficiariesByUserId(userId)
                val isDuplicate = existingBeneficiaries.any { 
                    it.beneficiaryAccountNumber == accountNumber && it.beneficiaryId != originalBeneficiary.beneficiaryId 
                }
                
                if (isDuplicate) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@BeneficiariesActivity,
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
                    Toast.makeText(this@BeneficiariesActivity, "Beneficiary updated successfully!", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    voiceFeedback.speak("Beneficiary $nickname updated successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@BeneficiariesActivity, "Failed to update beneficiary: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to update beneficiary. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun deleteBeneficiary(beneficiary: FirestoreBeneficiary) {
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
        val session = SessionManager(this)
        val userId = session.getSessionUserIdString() ?: "default"

        val beneficiaryRepo = FirestoreServiceLocator.beneficiaryRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                beneficiaryRepo.deleteBeneficiary(beneficiary.beneficiaryId)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@BeneficiariesActivity, "Beneficiary deleted successfully!", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    voiceFeedback.speak("Beneficiary ${beneficiary.beneficiaryName} deleted successfully", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@BeneficiariesActivity, "Failed to delete beneficiary: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to delete beneficiary. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }
}