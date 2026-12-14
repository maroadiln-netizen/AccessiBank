package com.example.accessibank.firestore.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class FirestoreAccount(
    @DocumentId
    val accountId: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val balanceCents: Long = 0L,
    val accountType: String = "CURRENT",
    val accountNumber: String = "",
    val eapLimitCents: Long = 50000000L, // Default R500,000 monthly limit
    @ServerTimestamp
    val createdAt: Date? = null,
    @ServerTimestamp
    val updatedAt: Date? = null
)

