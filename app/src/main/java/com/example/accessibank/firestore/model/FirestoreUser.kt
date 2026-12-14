package com.example.accessibank.firestore.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class FirestoreUser(
    @DocumentId
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val passwordHash: String = "",
    val accessibilityPreferencesJson: String = "",
    val phone: String = "",
    val pinHash: String = "",  // Hashed 4-digit PIN for authentication
    // TEMP-DURESS: Duress PIN (hashed) used to silently lock the account under coercion.
    val duressPinHash: String = "",
    // TEMP-DURESS: Server-side flag that keeps the account locked until support unlocks it.
    val accountLocked: Boolean = false,
    val fcmToken: String = "",  // Firebase Cloud Messaging token for push notifications
    val fcmTokenUpdated: Long = 0L,  // Timestamp when FCM token was last updated
    @ServerTimestamp
    val createdAt: Date? = null,
    @ServerTimestamp
    val updatedAt: Date? = null
)


