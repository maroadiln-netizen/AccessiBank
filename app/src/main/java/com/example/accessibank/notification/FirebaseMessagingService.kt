package com.example.accessibank.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.accessibank.FirestoreDashboardActivity
import com.example.accessibank.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AccessiBankMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TRANSACTION_CHANNEL_ID = "transaction_notifications"
        private const val SECURITY_CHANNEL_ID = "security_notifications"
        private const val TRANSACTION_CHANNEL_NAME = "Transaction Alerts"
        private const val SECURITY_CHANNEL_NAME = "Security Alerts"
        private const val TRANSACTION_CHANNEL_DESCRIPTION = "Notifications for money sent and received"
        private const val SECURITY_CHANNEL_DESCRIPTION = "Security and account alerts"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        android.util.Log.d("FCM", "=== onMessageReceived called ===")
        android.util.Log.d("FCM", "Has notification payload: ${remoteMessage.notification != null}")
        android.util.Log.d("FCM", "Data payload: ${remoteMessage.data}")
        android.util.Log.d("FCM", "App in foreground: ${isAppInForeground()}")

        // Check if push notifications are enabled in settings
        val pushNotificationsEnabled = com.example.accessibank.SettingsActivity.getPushNotificationsEnabled(this)
        if (!pushNotificationsEnabled) {
            android.util.Log.d("FCM", "Push notifications are disabled in settings - ignoring notification")
            return
        }

        // IMPORTANT: Only handle the notification if app is in background/closed
        // If app is in foreground, the direct notification is already being sent
        // This prevents duplicate notifications
        val isInForeground = isAppInForeground()
        if (isInForeground) {
            android.util.Log.d("FCM", "App in foreground - skipping FCM notification to prevent duplicates")
            return
        }

        // Handle different types of notifications
        when (remoteMessage.data["type"]) {
            "transaction" -> handleTransactionNotification(remoteMessage)
            "security" -> handleSecurityNotification(remoteMessage)
            else -> handleGeneralNotification(remoteMessage)
        }
    }

    private fun handleTransactionNotification(remoteMessage: RemoteMessage) {
        // Use notification payload if present, otherwise use data payload
        val title = remoteMessage.notification?.title ?: remoteMessage.data["title"] ?: "💰 Money Received"
        val body = remoteMessage.notification?.body ?: remoteMessage.data["body"] ?: "A transaction has occurred"
        val transactionType = remoteMessage.data["transaction_type"] ?: "received"
        val forceHeadsUp = remoteMessage.data["force_heads_up"] == "true"
        val isDebitOrder = remoteMessage.data["is_debit_order"] == "true"

        // Check if app is in foreground
        val isAppInForeground = isAppInForeground()
        
        // Suppress DEBIT notifications for debit orders when app is in foreground
        // This way users only see debit order notifications when app is closed/background
        // Only suppress for the SENDER (DEBIT transaction), not the recipient (CREDIT transaction)
        if (isAppInForeground && transactionType == "debit" && isDebitOrder) {
            android.util.Log.d("FCM", "Suppressing debit order DEBIT notification - app is in foreground")
            return
        }

        // Use truly unique notification ID with current nano time for uniqueness
        // This ensures Android treats each notification as completely different
        val notificationId = (System.currentTimeMillis() + System.nanoTime()).toInt()

        android.util.Log.d("FCM", "Handling transaction notification - ID: $notificationId, Type: $transactionType, ForceHeadsUp: $forceHeadsUp, IsDebitOrder: $isDebitOrder, AppInForeground: $isAppInForeground")

        // Add a tiny invisible character to title to make each notification unique to Android
        // This helps bypass Android's notification rate limiting
        val uniqueTitle = title + "\u200B".repeat(kotlin.math.abs(notificationId % 5) + 1) // Zero-width space
        
        showNotification(
            uniqueTitle,
            body,
            TRANSACTION_CHANNEL_ID,
            notificationId
        )
    }

    private fun handleSecurityNotification(remoteMessage: RemoteMessage) {
        val title = remoteMessage.data["title"] ?: "Security Alert"
        val body = remoteMessage.data["body"] ?: "A security event has occurred"
        
        showNotification(
            "🔒 $title",
            body,
            SECURITY_CHANNEL_ID,
            1002
        )
    }

    private fun handleGeneralNotification(remoteMessage: RemoteMessage) {
        val title = remoteMessage.notification?.title ?: remoteMessage.data["title"] ?: "AccessiBank"
        val body = remoteMessage.notification?.body ?: remoteMessage.data["body"] ?: "You have a new notification"
        
        showNotification(title, body, TRANSACTION_CHANNEL_ID, 1003)
    }

    private fun showNotification(title: String, body: String, channelId: String, notificationId: Int) {
        val intent = Intent(this, FirestoreDashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("notification_id", notificationId)
            putExtra("timestamp", System.currentTimeMillis())
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Create vibration pattern for heads-up (stronger pattern)
        val vibrationPattern = longArrayOf(0, 250, 100, 250, 100, 250)
        
        // Build the notification with MAXIMUM heads-up settings
        val notificationBuilder = NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSmallIcon(R.drawable.ic_bank_building)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX) // MAX priority
            .setCategory(NotificationCompat.CATEGORY_MESSAGE) // Message category for heads-up
            .setDefaults(0) // No defaults - we set everything explicitly
            .setVibrate(vibrationPattern) // Explicit vibration
            .setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI) // Explicit sound
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false) // NEVER suppress alerts
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setTimeoutAfter(60000) // Longer timeout
        
        // Add full screen intent for guaranteed heads-up
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+: Use high priority full screen intent
            notificationBuilder.setFullScreenIntent(pendingIntent, true)
        } else {
            // Older Android: Still use full screen intent
            notificationBuilder.setFullScreenIntent(pendingIntent, true)
        }
        
        val notification = notificationBuilder.build()
        
        // Add FLAG_INSISTENT to make notification repeat until dismissed
        notification.flags = notification.flags or Notification.FLAG_INSISTENT

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        // Use a unique tag for each notification to bypass Android's grouping
        val notificationTag = "transaction_$notificationId"
        notificationManager.notify(notificationTag, notificationId, notification)
        
        android.util.Log.d("FCM", "Heads-up notification displayed - ID: $notificationId, Tag: $notificationTag, Priority: MAX")
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Transaction notifications channel - MAXIMUM importance for heads-up
            val transactionChannel = NotificationChannel(
                TRANSACTION_CHANNEL_ID,
                TRANSACTION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_MAX
            ).apply {
                description = TRANSACTION_CHANNEL_DESCRIPTION
                enableVibration(true)
                setShowBadge(true)
                enableLights(true)
                lightColor = getColor(R.color.primary)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(false)
                setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, null)
            }

            // Security notifications channel
            val securityChannel = NotificationChannel(
                SECURITY_CHANNEL_ID,
                SECURITY_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = SECURITY_CHANNEL_DESCRIPTION
                enableVibration(true)
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(transactionChannel)
            notificationManager.createNotificationChannel(securityChannel)
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        android.util.Log.d("FCM", "New FCM token: $token")
        
        // Store the token for sending notifications to this device
        storeFCMToken(token)
    }

    private fun storeFCMToken(token: String) {
        // Store the FCM token in SharedPreferences for later use
        val prefs = getSharedPreferences("fcm_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("fcm_token", token).apply()
        android.util.Log.d("FCM", "FCM token stored locally")
        
        // Also store in Firestore for Cloud Functions to access
        uploadTokenToFirestore(token)
    }
    
    private fun uploadTokenToFirestore(token: String) {
        val sessionManager = com.example.accessibank.session.SessionManager(this)
        val userId = sessionManager.getSessionUserIdString()
        
        if (userId != null) {
            val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            val updates = hashMapOf<String, Any>(
                "fcmToken" to token,
                "fcmTokenUpdated" to System.currentTimeMillis()
            )
            
            db.collection("users").document(userId)
                .set(updates, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    android.util.Log.d("FCM", "FCM token uploaded to Firestore for user: $userId")
                }
                .addOnFailureListener { e ->
                    android.util.Log.e("FCM", "Failed to upload FCM token to Firestore for user $userId: ${e.message}", e)
                }
        } else {
            android.util.Log.w("FCM", "No user logged in, FCM token not uploaded to Firestore")
        }
    }
    
    private fun isAppInForeground(): Boolean {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val runningAppProcesses = activityManager.runningAppProcesses ?: return false
        
        return runningAppProcesses.any { processInfo ->
            processInfo.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND &&
            processInfo.processName == packageName
        }
    }
}

