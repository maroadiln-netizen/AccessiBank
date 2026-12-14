package com.example.accessibank

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreAccount
import com.example.accessibank.firestore.model.FirestoreUser
import com.example.accessibank.security.DuressSecurityHelper
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UserProfileActivity : BaseActivity() {

    private lateinit var ivBack: ImageView
    private lateinit var llLogout: LinearLayout
    private lateinit var tvAccountName: TextView
    private lateinit var tvFullAccountNumber: TextView
    private lateinit var tvAccountType: TextView
    private lateinit var tvEmail: TextView
    private lateinit var tvPhone: TextView
    private lateinit var ivEditAccountName: ImageView
    private lateinit var ivEditEmail: ImageView
    private lateinit var ivEditPhone: ImageView
    private lateinit var ivCopyAccountNumber: ImageView
    private lateinit var btnDeleteAccount: Button
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper

    private var currentUser: FirestoreUser? = null
    private var currentAccount: FirestoreAccount? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_profile)

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        // Initialize views
        ivBack = findViewById(R.id.ivBack)
        llLogout = findViewById(R.id.llLogout)
        tvAccountName = findViewById(R.id.tvAccountName)
        tvFullAccountNumber = findViewById(R.id.tvFullAccountNumber)
        tvAccountType = findViewById(R.id.tvAccountType)
        tvEmail = findViewById(R.id.tvEmail)
        tvPhone = findViewById(R.id.tvPhone)
        ivEditAccountName = findViewById(R.id.ivEditAccountName)
        ivEditEmail = findViewById(R.id.ivEditEmail)
        ivEditPhone = findViewById(R.id.ivEditPhone)
        ivCopyAccountNumber = findViewById(R.id.ivCopyAccountNumber)
        btnDeleteAccount = findViewById(R.id.btnDeleteAccount)

        // Set up click listeners
        ivBack.setOnClickListener {
            finish()
        }

        llLogout.setOnClickListener {
            handleLogout()
        }

        ivEditAccountName.setOnClickListener {
            if (!ensureProfileChangeAllowed("update your account name")) return@setOnClickListener
            showEditFieldDialog("Account Name", "textPersonName") { newValue ->
                updateUserField("name", newValue)
            }
        }

        ivEditEmail.setOnClickListener {
            if (!ensureProfileChangeAllowed("update your email address")) return@setOnClickListener
            showEditFieldDialog("Email Address", "textEmailAddress") { newValue ->
                updateUserField("email", newValue)
            }
        }

        ivEditPhone.setOnClickListener {
            if (!ensureProfileChangeAllowed("update your phone number")) return@setOnClickListener
            showEditFieldDialog("Phone Number", "phone") { newValue ->
                updateUserField("phone", newValue)
            }
        }

        ivCopyAccountNumber.setOnClickListener {
            copyAccountNumberToClipboard()
        }

        btnDeleteAccount.setOnClickListener {
            if (!ensureProfileChangeAllowed("delete your account")) return@setOnClickListener
            showDeleteAccountDialog()
        }

        // Load user data
        loadUserData()
    }

    private fun loadUserData() {
        val session = SessionManager(this)
        val sessionUserId = session.getSessionUserIdString()
        val userId = sessionUserId ?: "default"

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userRepo = FirestoreServiceLocator.userRepository
                val accountRepo = FirestoreServiceLocator.accountRepository

                val user = userRepo.getUserById(userId)
                val account = accountRepo.getAccountByUserId(userId)

                // Migrate old accounts: update type and add missing user fields
                if (user != null && account != null && (account.accountType == "SAVINGS" || account.userName.isEmpty() || account.userEmail.isEmpty())) {
                    android.util.Log.d("UserProfileActivity", "Migrating account - updating type and user fields")
                    accountRepo.migrateAccount(
                        account.accountId,
                        userName = user.name,
                        userEmail = user.email
                    )
                }

                // Reload account to get potentially updated fields
                val finalAccount = if (account != null && (account.accountType == "SAVINGS" || account.userName.isEmpty())) {
                    accountRepo.getAccountByUserId(userId)
                } else {
                    account
                }

                withContext(Dispatchers.Main) {
                    if (user != null && finalAccount != null) {
                        currentUser = user
                        currentAccount = finalAccount
                        
                        tvAccountName.text = user.name
                        tvFullAccountNumber.text = finalAccount.accountNumber
                        tvAccountType.text = finalAccount.accountType
                        tvEmail.text = user.email
                        tvPhone.text = user.phone
                    } else {
                        Toast.makeText(this@UserProfileActivity, "Failed to load account details", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@UserProfileActivity, "Error loading account details: ${e.message}", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }

    private fun ensureProfileChangeAllowed(action: String): Boolean {
        if (DuressSecurityHelper.isAccountLocked(this)) {
            AlertDialog.Builder(this)
                .setTitle("Action unavailable")
                .setMessage("Your account is temporarily locked, so you cannot $action right now. Please contact support for assistance.")
                .setPositiveButton("OK", null)
                .show()
            voiceFeedback.speak("Action unavailable while the account is locked", checkSettings = true)
            hapticFeedback.vibrateNotification()
            return false
        }
        return true
    }

    private fun showEditFieldDialog(title: String, inputType: String, onSave: (String) -> Unit) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_single_field, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvDialogInstruction = dialogView.findViewById<TextView>(R.id.tvDialogInstruction)
        val etFieldValue = dialogView.findViewById<EditText>(R.id.etFieldValue)
        val btnSave = dialogView.findViewById<Button>(R.id.btnSave)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)
        
        // Set title and instruction
        tvDialogTitle.text = title
        tvDialogInstruction.text = "Please enter the new ${title.lowercase()}:"
        
        // Set input type
        when (inputType) {
            "textPersonName" -> etFieldValue.inputType = android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            "textEmailAddress" -> etFieldValue.inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            "phone" -> etFieldValue.inputType = android.text.InputType.TYPE_CLASS_PHONE
            else -> etFieldValue.inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        
        // Set hint and placeholder text
        etFieldValue.hint = "Enter new ${title.lowercase()}"
        // Don't pre-fill with current value - let user see the placeholder text

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        // Accessibility: Set focus to the input field when dialog opens
        dialog.setOnShowListener {
            etFieldValue.requestFocus()
            // Announce dialog purpose
            tvDialogTitle.announceForAccessibility("Edit $title dialog opened. Please enter the new $title")
            // Show keyboard
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(etFieldValue, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }

        btnSave.setOnClickListener {
            val newValue = etFieldValue.text.toString().trim()

            if (newValue.isBlank()) {
                Toast.makeText(this, "$title is required", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Email validation
            if (inputType == "textEmailAddress" && !android.util.Patterns.EMAIL_ADDRESS.matcher(newValue).matches()) {
                Toast.makeText(this, "Please enter a valid email address", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()
            onSave(newValue)
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun updateUserProfile(newName: String, newEmail: String, newPhone: String) {
        if (currentUser == null) {
            Toast.makeText(this, "User information not available", Toast.LENGTH_SHORT).show()
            return
        }

        val userRepo = FirestoreServiceLocator.userRepository
        val accountRepo = FirestoreServiceLocator.accountRepository

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val updatedUser = currentUser!!.copy(
                    name = newName,
                    email = newEmail.lowercase(),
                    phone = newPhone
                )

                // Update user document
                userRepo.updateUser(currentUser!!.userId, updatedUser)
                
                // Sync account document with updated user info
                val account = accountRepo.getAccountByUserId(currentUser!!.userId)
                if (account != null) {
                    android.util.Log.d("UserProfileActivity", "Syncing account document with updated profile")
                    accountRepo.migrateAccount(
                        account.accountId,
                        userName = newName,
                        userEmail = newEmail.lowercase()
                    )
                }

                withContext(Dispatchers.Main) {
                    currentUser = updatedUser
                    tvAccountName.text = newName
                    tvEmail.text = newEmail
                    tvPhone.text = newPhone
                    Toast.makeText(this@UserProfileActivity, "Profile updated successfully!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@UserProfileActivity, "Failed to update profile: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateUserField(fieldName: String, newValue: String) {
        if (currentUser == null) {
            Toast.makeText(this, "User information not available", Toast.LENGTH_SHORT).show()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userRepo = FirestoreServiceLocator.userRepository
                val accountRepo = FirestoreServiceLocator.accountRepository
                
                val updatedUser = when (fieldName) {
                    "name" -> currentUser!!.copy(name = newValue)
                    "email" -> currentUser!!.copy(email = newValue.lowercase())
                    "phone" -> currentUser!!.copy(phone = newValue)
                    else -> currentUser!!
                }
                
                // Update user document
                userRepo.updateUser(currentUser!!.userId, updatedUser)
                
                // Sync account document with updated user info (name and email only)
                if (fieldName == "name" || fieldName == "email") {
                    val account = accountRepo.getAccountByUserId(currentUser!!.userId)
                    if (account != null) {
                        android.util.Log.d("UserProfileActivity", "Syncing account document with updated ${fieldName}: ${newValue}")
                        accountRepo.migrateAccount(
                            account.accountId,
                            userName = if (fieldName == "name") newValue else updatedUser.name,
                            userEmail = if (fieldName == "email") newValue.lowercase() else updatedUser.email
                        )
                    }
                }

                withContext(Dispatchers.Main) {
                    currentUser = updatedUser
                    when (fieldName) {
                        "name" -> tvAccountName.text = newValue
                        "email" -> tvEmail.text = newValue
                        "phone" -> tvPhone.text = newValue
                    }
                    Toast.makeText(this@UserProfileActivity, "${fieldName.replaceFirstChar { it.uppercase() }} updated successfully!", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    val fieldDisplayName = when (fieldName) {
                        "name" -> "Account name"
                        "email" -> "Email address"
                        "phone" -> "Phone number"
                        else -> fieldName
                    }
                    voiceFeedback.speak("$fieldDisplayName updated to $newValue", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@UserProfileActivity, "Failed to update ${fieldName}: ${e.message}", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to update ${fieldName}. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun showDeleteAccountDialog() {
        if (currentAccount == null) {
            Toast.makeText(this, "Account information not available", Toast.LENGTH_SHORT).show()
            return
        }

        // Check if account has balance
        val balance = currentAccount!!.balanceCents
        if (balance > 0) {
            showBalanceWarningDialog(balance)
        } else {
            showPasswordConfirmationDialog()
        }
    }

    private fun showBalanceWarningDialog(balanceCents: Long) {
        val rands = balanceCents / 100
        val cents = balanceCents % 100
        val balanceText = "R ${rands}.${cents.toString().padStart(2, '0')}"

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_balance_warning_modern, null)
        val tvBalanceAmount = dialogView.findViewById<TextView>(R.id.tvBalanceAmount)
        val btnGoToTransfers = dialogView.findViewById<Button>(R.id.btnGoToTransfers)
        val btnContinueAnyway = dialogView.findViewById<Button>(R.id.btnContinueAnyway)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)

        tvBalanceAmount.text = balanceText

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        // Accessibility: Announce dialog and set focus
        dialog.setOnShowListener {
            tvBalanceAmount.announceForAccessibility("Warning: Your account has a balance of $balanceText. You cannot delete an account with a positive balance. Please transfer your funds first.")
            btnGoToTransfers.requestFocus()
        }

        btnGoToTransfers.setOnClickListener {
            dialog.dismiss()
            val intent = Intent(this, FirestoreTransferActivity::class.java)
            startActivity(intent)
        }

        btnContinueAnyway.setOnClickListener {
            dialog.dismiss()
            showPasswordConfirmationDialog()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showPasswordConfirmationDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_password_confirm_modern, null)
        val etPassword = dialogView.findViewById<EditText>(R.id.etPassword)
        val btnContinue = dialogView.findViewById<Button>(R.id.btnContinue)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        // Accessibility: Set focus to password field when dialog opens
        dialog.setOnShowListener {
            etPassword.requestFocus()
            etPassword.announceForAccessibility("Password confirmation required. Enter your password to delete your account.")
            // Show keyboard
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(etPassword, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }

        btnContinue.setOnClickListener {
            val enteredPassword = etPassword.text.toString()
            if (enteredPassword.isBlank()) {
                Toast.makeText(this, "Password is required", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dialog.dismiss()
            verifyPasswordAndDelete(enteredPassword)
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun verifyPasswordAndDelete(enteredPassword: String) {
        if (currentUser == null) {
            Toast.makeText(this, "User information not available", Toast.LENGTH_SHORT).show()
            return
        }

        val storedPasswordHash = currentUser!!.passwordHash
        val enteredPasswordHash = enteredPassword.hashCode().toString()

        if (storedPasswordHash == enteredPasswordHash) {
            showFinalConfirmationDialog()
        } else {
            Toast.makeText(this, "Incorrect password", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showFinalConfirmationDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_final_confirmation_modern, null)
        val btnDeleteAccount = dialogView.findViewById<Button>(R.id.btnDeleteAccount)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        btnDeleteAccount.setOnClickListener {
            dialog.dismiss()
            deleteAccount()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun deleteAccount() {
        if (currentUser == null || currentAccount == null) {
            Toast.makeText(this, "Account information not available", Toast.LENGTH_SHORT).show()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userRepo = FirestoreServiceLocator.userRepository
                val accountRepo = FirestoreServiceLocator.accountRepository

                // Delete user account
                accountRepo.deleteAccount(currentAccount!!.accountId)
                
                // Delete user
                userRepo.deleteUser(currentUser!!.userId)

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@UserProfileActivity, "Account deleted successfully", Toast.LENGTH_SHORT).show()
                    
                    // Voice and haptic feedback
                    voiceFeedback.speak("Account deleted successfully. Redirecting to login", checkSettings = true)
                    hapticFeedback.vibrateSuccess()
                    
                    // Clear session and return to login
                    SessionManager(this@UserProfileActivity).clearSession()
                    val intent = Intent(this@UserProfileActivity, FirestoreMainActivity::class.java)
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                    finish()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@UserProfileActivity, "Failed to delete account: ${e.message}", Toast.LENGTH_LONG).show()
                    
                    // Voice and haptic feedback for error
                    voiceFeedback.speak("Failed to delete account. ${e.message}", checkSettings = true)
                    hapticFeedback.vibrateError()
                }
            }
        }
    }

    private fun copyAccountNumberToClipboard() {
        val accountNumber = tvFullAccountNumber.text.toString()
        if (accountNumber.isNotEmpty()) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Account Number", accountNumber)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "Account number copied to clipboard", Toast.LENGTH_SHORT).show()
            
            // Voice and haptic feedback
            voiceFeedback.speak("Account number copied to clipboard", checkSettings = true)
            hapticFeedback.vibrateSuccess()
        } else {
            Toast.makeText(this, "Account number not available", Toast.LENGTH_SHORT).show()
            
            // Voice feedback for error
            voiceFeedback.speak("Account number not available", checkSettings = true)
            hapticFeedback.vibrateError()
        }
    }

    private fun handleLogout() {
        // Sign out from Firebase Auth
        com.example.accessibank.firestore.FirebaseAuthHelper.signOut()
        
        // Clear session
        val session = SessionManager(this)
        session.clearSession()
        
        val intent = Intent(this, FirestoreMainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        finish()
    }
}
