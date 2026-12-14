package com.example.accessibank.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.accessibank.FirestoreDashboardActivity
import com.example.accessibank.R

object NotificationHelper {

    private const val TRANSACTION_CHANNEL_ID = "transaction_notifications"
    private const val SECURITY_CHANNEL_ID = "security_notifications"
    private const val TRANSACTION_CHANNEL_NAME = "Transaction Alerts"
    private const val SECURITY_CHANNEL_NAME = "Security Alerts"

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Transaction notifications channel
            val transactionChannel = NotificationChannel(
                TRANSACTION_CHANNEL_ID,
                TRANSACTION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for money sent and received"
                enableVibration(true)
                setShowBadge(true)
            }

            // Security notifications channel
            val securityChannel = NotificationChannel(
                SECURITY_CHANNEL_ID,
                SECURITY_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Security and account alerts"
                enableVibration(true)
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(transactionChannel)
            notificationManager.createNotificationChannel(securityChannel)
        }
    }

    fun showTransactionNotification(
        context: Context,
        title: String,
        message: String,
        transactionType: String = "transaction",
        newBalanceCents: Long? = null
    ) {
        android.util.Log.d("NotificationHelper", "showTransactionNotification called - title: $title, message: $message, type: $transactionType")
        
        // Check if push notifications are enabled in settings
        val pushNotificationsEnabled = com.example.accessibank.SettingsActivity.getPushNotificationsEnabled(context)
        if (!pushNotificationsEnabled) {
            android.util.Log.d("NotificationHelper", "Push notifications are disabled in settings - ignoring notification")
            return
        }
        
        // Create unique intent for each notification
        val notificationId = System.currentTimeMillis().toInt()
        val intent = Intent(context, FirestoreDashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("notification_id", notificationId) // Make intent unique
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId, // Use unique request code
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val icon = when (transactionType) {
            "received" -> R.drawable.ic_bank_building
            "sent" -> R.drawable.ic_bank_building
            else -> R.drawable.ic_bank_building
        }

        android.util.Log.d("NotificationHelper", "Creating notification with ID: $notificationId, channelId: $TRANSACTION_CHANNEL_ID")

        // Build notification message with balance if provided
        val fullMessage = if (newBalanceCents != null) {
            val balanceRands = newBalanceCents / 100
            val balanceCents = newBalanceCents % 100
            "$message\nNew Balance: R${balanceRands}.${balanceCents.toString().padStart(2, '0')}"
        } else {
            message
        }

        val notification = NotificationCompat.Builder(context, TRANSACTION_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(fullMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullMessage)) // Expand to show full message with balance
            .setSmallIcon(icon)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX) // Changed to MAX for heads-up
            .setCategory(NotificationCompat.CATEGORY_MESSAGE) // Treat as message for heads-up
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // Show on lock screen
            .setOnlyAlertOnce(false) // IMPORTANT: Always alert, even for similar notifications
            .setTimeoutAfter(30000) // Auto-dismiss after 30 seconds
            .setWhen(System.currentTimeMillis()) // Set timestamp
            .setShowWhen(true) // Show timestamp
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(notificationId, notification)
        android.util.Log.d("NotificationHelper", "Notification posted successfully with ID: $notificationId")
    }

    fun showSecurityNotification(
        context: Context,
        title: String,
        message: String
    ) {
        // Check if push notifications are enabled in settings
        val pushNotificationsEnabled = com.example.accessibank.SettingsActivity.getPushNotificationsEnabled(context)
        if (!pushNotificationsEnabled) {
            android.util.Log.d("NotificationHelper", "Push notifications are disabled in settings - ignoring security notification")
            return
        }
        
        val intent = Intent(context, FirestoreDashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, SECURITY_CHANNEL_ID)
            .setContentTitle("🔒 $title")
            .setContentText(message)
            .setSmallIcon(R.drawable.ic_bank_building)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    fun getFCMToken(context: Context): String? {
        val prefs = context.getSharedPreferences("fcm_prefs", Context.MODE_PRIVATE)
        return prefs.getString("fcm_token", null)
    }
}

