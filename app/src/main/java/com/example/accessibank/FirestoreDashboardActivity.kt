package com.example.accessibank

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.viewModels
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.accessibank.accessibility.ContextualHelpDialog
import com.example.accessibank.accessibility.HapticFeedbackHelper
import com.example.accessibank.accessibility.SkipNavigationHelper
import com.example.accessibank.accessibility.StatusAnnouncer
import com.example.accessibank.accessibility.VoiceFeedbackHelper
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreAccount
import com.example.accessibank.firestore.model.FirestoreTransaction
import com.example.accessibank.firestore.ui.FirestoreDashboardViewModel
import com.example.accessibank.firestore.ui.FirestoreTransactionAdapter
import com.example.accessibank.notification.NotificationHelper
import com.example.accessibank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FirestoreDashboardActivity : BaseActivity() {

    private lateinit var tvBalance: TextView
    private lateinit var tvAccountNumber: TextView
    private lateinit var ivProfile: ImageView
    private lateinit var ivSettings: ImageView
    private lateinit var btnTransfer: Button
    private lateinit var btnPayBills: Button
    private lateinit var btnCards: Button
    private lateinit var btnDebitOrders: Button
    private lateinit var tvViewAll: TextView
    private val viewModel: FirestoreDashboardViewModel by viewModels()
    private lateinit var rv: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private val adapter = FirestoreTransactionAdapter()
    private var lastTransactionIds = mutableSetOf<String>()
    private var isFirstTransactionLoad = true
    private lateinit var voiceFeedback: VoiceFeedbackHelper
    private lateinit var hapticFeedback: HapticFeedbackHelper
    
    private val beneficiariesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val paymentMade = result.data?.getBooleanExtra("payment_made", false) ?: false
            if (paymentMade) {
                val amount = result.data?.getDoubleExtra("payment_amount", 0.0) ?: 0.0
                val recipient = result.data?.getStringExtra("payment_recipient") ?: ""
                
                // Refresh the dashboard data
                refreshDashboardData()
                
                accessibleToast("Dashboard refreshed after payment of R${String.format("%.2f", amount)} to $recipient")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)
        SkipNavigationHelper.setup(this, R.id.tvBalance) // T2

        // Request notification permissions for Android 13+
        requestNotificationPermissions()

        // Configure status bar to avoid overlap
        setupStatusBar()

        // Initialize Firestore
        FirestoreServiceLocator.init(this)
        
        // Initialize accessibility helpers
        voiceFeedback = VoiceFeedbackHelper.getInstance(this)
        hapticFeedback = HapticFeedbackHelper(this)

        tvBalance = findViewById(R.id.tvBalance)
        tvAccountNumber = findViewById(R.id.tvAccountNumber)
        ivProfile = findViewById<ImageView>(R.id.ivProfile)
        ivSettings = findViewById<ImageView>(R.id.ivSettings)
        val ivHelp = findViewById<ImageView>(R.id.ivHelp) // T7
        btnTransfer = findViewById(R.id.btnTransfer)
        btnPayBills = findViewById(R.id.btnPayBills)
        btnCards = findViewById(R.id.btnCards)
        btnDebitOrders = findViewById(R.id.btnDebitOrders)
        tvViewAll = findViewById(R.id.tvViewAll)
        rv = findViewById(R.id.rvTransactions)
        emptyView = findViewById(R.id.tvEmpty)
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayout)

        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        // Resolve session user
        val session = SessionManager(this)
        val sessionUserId = session.getSessionUserIdString()
        val userId = sessionUserId ?: "default"
        

        // Load account for session user
        viewModel.loadForUser(userId)
        
        // Upload FCM token to Firestore for this user
        uploadFCMTokenToFirestore(userId)

        // Enhanced accessibility setup
        setupAccessibility()

        // Set up click listeners
        ivProfile.setOnClickListener {
            voiceFeedback.speak("Opening profile", checkSettings = true)
            startActivity(Intent(this, UserProfileActivity::class.java))
        }

        ivSettings.setOnClickListener {
            voiceFeedback.speak("Opening settings menu", checkSettings = true)
            showSettingsDropdown()
        }
        ivHelp.setOnClickListener {
            val helpBody = "This dashboard shows your current balance at the top. Use the quick action buttons to send money, pay bills, manage cards, or manage your debit orders. Swipe down to refresh transactions."
            ContextualHelpDialog.show(
                this,
                "Dashboard help",
                helpBody,
                voiceFeedback,
                hapticFeedback
            )
        }

        btnTransfer.setOnClickListener {
            voiceFeedback.speak("Opening transfer screen", checkSettings = true)
            startActivity(Intent(this, SendMoneyActivity::class.java))
        }

        btnPayBills.setOnClickListener {
            voiceFeedback.speak("Select a beneficiary to pay bills", checkSettings = true)
            beneficiariesLauncher.launch(Intent(this, BeneficiariesActivity::class.java))
            accessibleToast("Select a beneficiary to pay bills")
        }

        btnCards.setOnClickListener {
            voiceFeedback.speak("Opening card management", checkSettings = true)
            startActivity(Intent(this, CardManagementActivity::class.java))
        }

        btnDebitOrders.setOnClickListener {
            voiceFeedback.speak("Opening debit orders", checkSettings = true)
            startActivity(Intent(this, DebitOrdersActivity::class.java))
        }


        tvViewAll.setOnClickListener {
            voiceFeedback.speak("Opening all transactions", checkSettings = true)
            startActivity(Intent(this, FirestoreTransactionsActivity::class.java))
        }

        // Configure SwipeRefreshLayout with custom colors
        swipeRefreshLayout.setOnRefreshListener {
            refreshDashboard()
        }
        
        // Set custom colors to match app theme
        swipeRefreshLayout.setColorSchemeResources(
            R.color.primary,           // Main blue color
            R.color.teal_700,          // Accent teal
            R.color.green              // Success green
        )
        swipeRefreshLayout.setProgressBackgroundColorSchemeResource(R.color.white)

        // Observe primary account and update UI
        viewModel.primaryAccount.observe(this, Observer { account ->
            if (account != null) {
                val rands = account.balanceCents / 100
                val cents = account.balanceCents % 100
                val formattedBalance = "R ${rands}.${cents.toString().padStart(2, '0')}"
                tvBalance.text = formattedBalance
                tvBalance.contentDescription = "Current balance $formattedBalance"
                
                // Display semi-censored account number
                val accountNumber = account.accountNumber
                val accountText = if (accountNumber.isNotEmpty() && accountNumber.length >= 4) {
                    val lastFour = accountNumber.takeLast(4)
                    "Current Account - ****$lastFour"
                } else {
                    "Current Account - ****0000"
                }
                tvAccountNumber.text = accountText
                tvAccountNumber.contentDescription = "Primary account $accountText"
            } else {
                // Show loading state when account is null
                tvBalance.text = "Loading..."
                tvBalance.contentDescription = "Current balance loading"
                tvAccountNumber.text = "Loading account..."
                tvAccountNumber.contentDescription = "Account number loading"
            }
        })

        // Observe recent transactions
        viewModel.recentTransactions.observe(this, Observer { transactions ->
            if (transactions.isNotEmpty()) {
                // On first load, populate lastTransactionIds without showing notifications
                if (isFirstTransactionLoad) {
                    lastTransactionIds = transactions.map { it.transactionId }.toMutableSet()
                    isFirstTransactionLoad = false
                    android.util.Log.d("FirestoreDashboardActivity", "First load: Populated ${lastTransactionIds.size} existing transaction IDs")
                } else {
                    // Check for new incoming transactions
                    transactions.forEach { transaction ->
                        if (transaction.transactionId.isNotEmpty() && !lastTransactionIds.contains(transaction.transactionId)) {
                            // This is a genuinely new transaction we haven't seen before
                            if (transaction.type == "CREDIT") {
                                // Only show notification for transactions from OTHER users, not self-created transactions
                                val currentUserId = SessionManager(this).getSessionUserIdString()
                                val isFromOtherUser = transaction.senderUserId != null && transaction.senderUserId != currentUserId
                                
                                if (isFromOtherUser) {
                                    try {
                                        // New incoming money from someone else - show notification
                                        val amountRands = transaction.amountCents / 100.0
                                        val senderInfo = try {
                                            if (transaction.description.contains("from")) {
                                                transaction.description.substringAfter("from ").substringBefore(" -").trim()
                                            } else {
                                                "someone"
                                            }
                                        } catch (e: Exception) {
                                            "someone"
                                        }
                                        
                                        android.util.Log.d("FirestoreDashboardActivity", "New incoming transaction from other user detected: ${transaction.transactionId}, amount: R$amountRands from $senderInfo")
                                        
                                        // Get current balance from the observed account
                                        val currentBalance = viewModel.primaryAccount.value?.balanceCents
                                        
                                        NotificationHelper.showTransactionNotification(
                                            this,
                                            "💰 Money Received",
                                            "You received R${String.format("%.2f", amountRands)} from $senderInfo",
                                            "received",
                                            currentBalance
                                        )
                                        
                                        // Voice feedback for new money received
                                        val statusMessage = "You received R${String.format("%.2f", amountRands)} from $senderInfo"
                                        voiceFeedback.speak(statusMessage, checkSettings = true, allowSensitive = true)
                                        StatusAnnouncer.announce(this, statusMessage)
                                        hapticFeedback.vibrateSuccess()
                                    } catch (e: Exception) {
                                        android.util.Log.e("FirestoreDashboardActivity", "Error processing incoming transaction notification: ${e.message}")
                                    }
                                } else {
                                    android.util.Log.d("FirestoreDashboardActivity", "Skipping notification for self-created transaction: ${transaction.transactionId}")
                                }
                            }
                            lastTransactionIds.add(transaction.transactionId)
                        }
                    }
                }
                
                // Keep only the last 20 transaction IDs to prevent memory growth
                if (lastTransactionIds.size > 20) {
                    val sortedTransactions = transactions.sortedByDescending { it.dateUtcMillis?.time ?: 0L }
                    lastTransactionIds = sortedTransactions.take(20).map { it.transactionId }.toMutableSet()
                }
                
                adapter.updateTransactions(transactions)
                rv.visibility = RecyclerView.VISIBLE
                emptyView.visibility = TextView.GONE
                val countDescription = if (transactions.size == 1) {
                    "1 transaction"
                } else {
                    "${transactions.size} transactions"
                }
                rv.contentDescription = "List of recent transactions, $countDescription"
            } else {
                rv.visibility = RecyclerView.GONE
                adapter.updateTransactions(emptyList())
                emptyView.visibility = TextView.VISIBLE
                emptyView.contentDescription = "No transactions to display"
            }
        })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001) {
            // Refresh data when returning from transfer
            val sessionUserId = SessionManager(this).getSessionUserIdString()
            val userId = sessionUserId ?: "default"
            viewModel.loadForUser(userId)
        }
    }

    private fun showSettingsDropdown() {
        try {
            // Use custom dialog styled as a dropdown menu for better compatibility
            val inflater = LayoutInflater.from(this)
            val highContrast = AccessibilityActivity.getHighContrast(this)
            val layoutRes = if (highContrast) R.layout.dropdown_menu_high_contrast else R.layout.dropdown_menu
            val dialogView = inflater.inflate(layoutRes, null)
            
            val dialog = android.app.AlertDialog.Builder(this)
                .setView(dialogView)
                .create()
            
            // Set up menu items
            val menuSettings = dialogView.findViewById<TextView>(R.id.menuSettings)
            val menuEapLimits = dialogView.findViewById<TextView>(R.id.menuEapLimits)
            val menuDebitOrders = dialogView.findViewById<TextView>(R.id.menuDebitOrders)
            
            menuSettings?.setOnClickListener {
                dialog.dismiss()
                startActivity(Intent(this, SettingsActivity::class.java))
            }

            menuEapLimits?.setOnClickListener {
                dialog.dismiss()
                startActivity(Intent(this, EapLimitsActivity::class.java))
            }

            menuDebitOrders?.setOnClickListener {
                dialog.dismiss()
                startActivity(Intent(this, DebitOrdersActivity::class.java))
            }
            
            // Show dialog first, then try to position it
            dialog.show()
            
            // Try to position at top-right (gracefully fail if not supported)
            try {
                dialog.window?.setGravity(Gravity.TOP or Gravity.END)
                dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
                
                // Add some margin from the top
                val params = dialog.window?.attributes
                params?.y = 100 // pixels from top
                params?.x = 16 // pixels from right edge
                dialog.window?.attributes = params
            } catch (e: Exception) {
                android.util.Log.e("Dashboard", "Error positioning dialog, using default position", e)
                // Dialog will show in default center position - still works fine
            }
        } catch (e: Exception) {
            android.util.Log.e("Dashboard", "Error showing dropdown menu", e)
            accessibleToast("Error showing menu: ${e.message}")
        }
    }

    private fun accessibleToast(message: String, duration: Int = Toast.LENGTH_SHORT) { // T3
        Toast.makeText(this, message, duration).show()
        StatusAnnouncer.announce(this, message)
    }

    private fun setupStatusBar() {
        // Enable edge-to-edge display
        WindowCompat.setDecorFitsSystemWindows(window, false)
        
        // Get the window insets controller
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        
        // Set status bar appearance
        windowInsetsController.isAppearanceLightStatusBars = false // Dark status bar icons for dark header
        
        // Handle system bars
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
    
    private fun refreshDashboard() {
        // Show refresh indicator
        swipeRefreshLayout.isRefreshing = true
        
        // Refresh the dashboard data
        refreshDashboardData()
        
        // Hide refresh indicator after a short delay to show the loading effect
        swipeRefreshLayout.postDelayed({
            swipeRefreshLayout.isRefreshing = false
        }, 1000)
    }
    
    private fun refreshDashboardData() {
        val session = SessionManager(this)
        val sessionUserId = session.getSessionUserIdString()
        val userId = sessionUserId ?: "default"
        
        android.util.Log.d("FirestoreDashboardActivity", "Refreshing dashboard data for user: $userId")
        
        // Reload the user data
        viewModel.loadForUser(userId)
    }
    
    private fun requestNotificationPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) 
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }
    }
    
    private fun uploadFCMTokenToFirestore(userId: String) {
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    android.util.Log.d("FirestoreDashboardActivity", "Got FCM token: $token")
                    
                    // Upload to Firestore
                    val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    val updates = hashMapOf<String, Any>(
                        "fcmToken" to token,
                        "fcmTokenUpdated" to System.currentTimeMillis()
                    )
                    
                    db.collection("users").document(userId)
                        .set(updates, com.google.firebase.firestore.SetOptions.merge())
                        .addOnSuccessListener {
                            android.util.Log.d("FirestoreDashboardActivity", "FCM token uploaded to Firestore successfully for user: $userId")
                        }
                        .addOnFailureListener { e ->
                            android.util.Log.e("FirestoreDashboardActivity", "Failed to upload FCM token for user $userId: ${e.message}", e)
                        }
                } else {
                    android.util.Log.e("FirestoreDashboardActivity", "Failed to get FCM token", task.exception)
                }
            }
    }
    
    private fun setupAccessibility() {
        // Enhanced content descriptions for dashboard elements
        ivProfile.contentDescription = "User profile, tap to view account details"
        ivSettings.contentDescription = "Settings menu, tap to access app settings"
        btnTransfer.contentDescription = "Send money, tap to transfer funds to another account"
        btnPayBills.contentDescription = "Pay bills, tap to pay beneficiaries"
        btnCards.contentDescription = "Card management, tap to manage virtual cards"
        btnDebitOrders.contentDescription = "Debit orders, tap to manage debit orders"
        tvViewAll.contentDescription = "View all transactions, tap to see complete transaction history"
        
        // Set up focus order for keyboard navigation
        ivProfile.nextFocusDownId = btnTransfer.id
        btnTransfer.nextFocusDownId = btnPayBills.id
        btnPayBills.nextFocusDownId = btnCards.id
        btnCards.nextFocusDownId = btnDebitOrders.id
        btnDebitOrders.nextFocusDownId = tvViewAll.id
        
        // Announce dashboard load for screen readers (T4 responds to theme change)
        val pendingThemeMessage = AccessibilityActivity.consumePendingThemeAnnouncement(this)
        if (pendingThemeMessage != null) {
            voiceFeedback.speak(pendingThemeMessage, checkSettings = true)
        } else {
        voiceFeedback.speak("Dashboard loaded. Your account balance and recent transactions are displayed.", checkSettings = true)
        }
    }
    
}
