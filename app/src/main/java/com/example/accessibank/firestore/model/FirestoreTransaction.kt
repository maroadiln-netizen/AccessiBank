package com.example.accessibank.firestore.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class FirestoreTransaction(
    @DocumentId
    val transactionId: String = "",
    val accountOwnerId: String = "",
    val type: String = "", // DEBIT or CREDIT
    val amountCents: Long = 0L,
    val description: String = "",
    val recipientUserId: String = "",
    val senderUserId: String = "",
    val cardId: String = "", // Optional: ID of card used for purchase
    @ServerTimestamp
    val dateUtcMillis: Date? = null,
    @ServerTimestamp
    val createdAt: Date? = null
)


