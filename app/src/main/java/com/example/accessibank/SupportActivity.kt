package com.example.accessibank

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.session.SessionManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.*

class SupportActivity : BaseActivity() {
    
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    private lateinit var sessionManager: SessionManager
    
    private lateinit var spinnerIssueType: Spinner
    private lateinit var etSubject: EditText
    private lateinit var etDescription: EditText
    private lateinit var etContactEmail: EditText
    private lateinit var btnSubmit: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    
    private val issueTypes = arrayOf(
        "Bug Report",
        "Feature Request", 
        "General Question",
        "Account Issue",
        "Transaction Problem",
        "App Performance",
        "Other"
    )
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            setContentView(R.layout.activity_support)
            
            // Initialize helpers
            voiceFeedback = VoiceFeedbackHelper.getInstance(this)
            hapticFeedback = HapticFeedbackHelper(this)
            sessionManager = SessionManager(this)
            
            // Initialize views
            initializeViews()
            
            // Setup issue type spinner
            setupIssueTypeSpinner()
            
            // Auto-fill contact email if user is logged in
            autoFillContactEmail()
            
            // Setup click listeners
            setupClickListeners()
            
        } catch (e: Exception) {
            android.util.Log.e("SupportActivity", "Error in onCreate", e)
            Toast.makeText(this, "Error loading support form: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }
    
    private fun initializeViews() {
        spinnerIssueType = findViewById(R.id.spinnerIssueType)
        etSubject = findViewById(R.id.etSubject)
        etDescription = findViewById(R.id.etDescription)
        etContactEmail = findViewById(R.id.etContactEmail)
        btnSubmit = findViewById(R.id.btnSubmit)
        progressBar = findViewById(R.id.progressBar)
        tvStatus = findViewById(R.id.tvStatus)
    }
    
    private fun setupIssueTypeSpinner() {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, issueTypes)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerIssueType.adapter = adapter
    }
    
    private fun autoFillContactEmail() {
        // Try to get user's email from Firestore
        val userId = sessionManager.getSessionUserIdString()
        if (!userId.isNullOrEmpty()) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val userRepo = FirestoreServiceLocator.userRepository
                    val user = userRepo.getUserById(userId)
                    user?.email?.let { email ->
                        withContext(Dispatchers.Main) {
                            etContactEmail.setText(email)
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("SupportActivity", "Error getting user email", e)
                }
            }
        }
    }
    
    private fun setupClickListeners() {
        findViewById<ImageView>(R.id.ivBack).setOnClickListener {
            finish()
        }
        
        btnSubmit.setOnClickListener {
            submitSupportRequest()
        }
    }
    
    private fun submitSupportRequest() {
        // Validate form
        if (!validateForm()) {
            return
        }
        
        // Show loading state
        setLoadingState(true)
        
        // Create support ticket
        val ticketData = createSupportTicketData()
        
        // Submit to Firestore
        submitToFirestore(ticketData)
    }
    
    private fun validateForm(): Boolean {
        val subject = etSubject.text.toString().trim()
        val description = etDescription.text.toString().trim()
        val contactEmail = etContactEmail.text.toString().trim()
        
        if (subject.isEmpty()) {
            etSubject.error = "Please enter a subject"
            etSubject.requestFocus()
            voiceFeedback.speak("Please enter a subject for your support request", checkSettings = true)
            return false
        }
        
        if (description.isEmpty()) {
            etDescription.error = "Please describe the issue"
            etDescription.requestFocus()
            voiceFeedback.speak("Please describe the issue you're experiencing", checkSettings = true)
            return false
        }
        
        if (contactEmail.isEmpty()) {
            etContactEmail.error = "Please enter your email address"
            etContactEmail.requestFocus()
            voiceFeedback.speak("Please enter your email address", checkSettings = true)
            return false
        }
        
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(contactEmail).matches()) {
            etContactEmail.error = "Please enter a valid email address"
            etContactEmail.requestFocus()
            voiceFeedback.speak("Please enter a valid email address", checkSettings = true)
            return false
        }
        
        return true
    }
    
    private fun createSupportTicketData(): Map<String, Any> {
        val issueType = issueTypes[spinnerIssueType.selectedItemPosition]
        val subject = etSubject.text.toString().trim()
        val description = etDescription.text.toString().trim()
        val contactEmail = etContactEmail.text.toString().trim()
        val userId = sessionManager.getSessionUserIdString()
        
        // Generate unique ticket ID
        val ticketId = "TKT-${System.currentTimeMillis()}"
        
        return mapOf(
            "ticketId" to ticketId,
            "userId" to (userId ?: "anonymous"),
            "userEmail" to contactEmail,
            "issueType" to issueType,
            "subject" to subject,
            "description" to description,
            "status" to "open",
            "priority" to "medium",
            "createdAt" to Timestamp.now(),
            "updatedAt" to Timestamp.now(),
            "appVersion" to getAppVersion(),
            "deviceInfo" to getDeviceInfo()
        )
    }
    
    private fun submitToFirestore(ticketData: Map<String, Any>) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = FirebaseFirestore.getInstance()
                val ticketId = ticketData["ticketId"] as String
                
                // Save to Firestore
                db.collection("supportTickets")
                    .document(ticketId)
                    .set(ticketData)
                    .addOnSuccessListener {
                        // Success - callbacks are already on main thread
                        showSuccessMessage(ticketId)
                        hapticFeedback.vibrateSuccess()
                        voiceFeedback.speak("Support request submitted successfully. Your ticket number is $ticketId", checkSettings = true)
                    }
                    .addOnFailureListener { e ->
                        // Error - fallback to email - callbacks are already on main thread
                        android.util.Log.e("SupportActivity", "Firestore submission failed, falling back to email", e)
                        fallbackToEmail(ticketData)
                    }
                
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    // Error - fallback to email
                    android.util.Log.e("SupportActivity", "Firestore submission failed, falling back to email", e)
                    fallbackToEmail(ticketData)
                }
            }
        }
    }
    
    private fun fallbackToEmail(ticketData: Map<String, Any>) {
        try {
            val emailSubject = "AccessiBank Support - ${ticketData["issueType"]} - ${ticketData["subject"]}"
            val emailBody = createEmailBody(ticketData)
            
            // Try ACTION_SENDTO with mailto: first (most reliable for email)
            val mailtoIntent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
                data = android.net.Uri.parse("mailto:serotemohale@gmail.com")
                putExtra(android.content.Intent.EXTRA_SUBJECT, emailSubject)
                putExtra(android.content.Intent.EXTRA_TEXT, emailBody)
            }
            
            if (mailtoIntent.resolveActivity(packageManager) != null) {
                startActivity(mailtoIntent)
                setLoadingState(false)
                tvStatus.text = "Email client opened. Please send the email to complete your support request."
                tvStatus.setTextColor(getColor(android.R.color.holo_blue_dark))
                tvStatus.visibility = View.VISIBLE
                Toast.makeText(this, "Failed to submit to Firestore. Opening email client.", Toast.LENGTH_LONG).show()
                voiceFeedback.speak("Failed to submit support request to our system. Opening your email client to send manually.", checkSettings = true)
            } else {
                // Fallback to ACTION_SEND with specific email type
                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "message/rfc822"
                    putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf("serotemohale@gmail.com"))
                    putExtra(android.content.Intent.EXTRA_SUBJECT, emailSubject)
                    putExtra(android.content.Intent.EXTRA_TEXT, emailBody)
                }
                
                if (sendIntent.resolveActivity(packageManager) != null) {
                    startActivity(android.content.Intent.createChooser(sendIntent, "Send support request via email"))
                    setLoadingState(false)
                    tvStatus.text = "Email client opened. Please send the email to complete your support request."
                    tvStatus.setTextColor(getColor(android.R.color.holo_blue_dark))
                    tvStatus.visibility = View.VISIBLE
                    Toast.makeText(this, "Failed to submit to Firestore. Opening email client.", Toast.LENGTH_LONG).show()
                    voiceFeedback.speak("Failed to submit support request to our system. Opening your email client to send manually.", checkSettings = true)
                } else {
                    showErrorMessage("No email client available. Please contact support directly at serotemohale@gmail.com")
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("SupportActivity", "Error falling back to email", e)
            showErrorMessage("Failed to open email client. Please contact support directly at serotemohale@gmail.com")
        }
    }
    
    private fun createEmailBody(ticketData: Map<String, Any>): String {
        return """
            Support Request Details:
            
            Ticket ID: ${ticketData["ticketId"]}
            Issue Type: ${ticketData["issueType"]}
            Subject: ${ticketData["subject"]}
            Description: ${ticketData["description"]}
            Contact Email: ${ticketData["userEmail"]}
            App Version: ${ticketData["appVersion"]}
            Device Info: ${ticketData["deviceInfo"]}
            Submitted: ${ticketData["createdAt"]}
            
            Please respond to this email to provide support.
        """.trimIndent()
    }
    
    private fun showSuccessMessage(ticketId: String) {
        setLoadingState(false)
        tvStatus.text = "Support request submitted successfully!\nTicket ID: $ticketId\nWe'll get back to you within 24 hours."
        tvStatus.setTextColor(getColor(android.R.color.holo_green_dark))
        tvStatus.visibility = View.VISIBLE
        
        // Clear form
        clearForm()
    }
    
    private fun showErrorMessage(message: String) {
        setLoadingState(false)
        tvStatus.text = message
        tvStatus.setTextColor(getColor(android.R.color.holo_red_dark))
        tvStatus.visibility = View.VISIBLE
    }
    
    private fun setLoadingState(loading: Boolean) {
        btnSubmit.isEnabled = !loading
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        tvStatus.visibility = View.GONE
        
        if (loading) {
            btnSubmit.text = "Submitting..."
        } else {
            btnSubmit.text = "Submit Support Request"
        }
    }
    
    private fun clearForm() {
        etSubject.text.clear()
        etDescription.text.clear()
        // Keep contact email filled
    }
    
    private fun getAppVersion(): String {
        return try {
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            packageInfo.versionName ?: "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }
    }
    
    private fun getDeviceInfo(): String {
        return "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE})"
    }
}
