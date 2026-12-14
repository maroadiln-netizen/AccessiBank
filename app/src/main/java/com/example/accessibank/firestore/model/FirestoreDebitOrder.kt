package com.example.accessibank.firestore.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class FirestoreDebitOrder(
    @DocumentId
    val debitOrderId: String = "",
    val userId: String = "",
    val accountId: String = "",
    val companyName: String = "",
    val amountCents: Long = 0L,
    val frequency: String = "MONTHLY", // MONTHLY, WEEKLY, DAILY
    val nextPaymentDate: Date? = null,
    val status: String = "ACTIVE", // ACTIVE, STOPPED, PENDING_APPROVAL, REJECTED, REVERSED
    val requiresApproval: Boolean = false,
    @ServerTimestamp
    val createdAt: Date? = null,
    @ServerTimestamp
    val updatedAt: Date? = null
)


