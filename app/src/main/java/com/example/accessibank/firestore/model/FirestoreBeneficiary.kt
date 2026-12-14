package com.example.accessibank.firestore.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.io.Serializable
import java.util.Date

data class FirestoreBeneficiary(
    @DocumentId
    val beneficiaryId: String = "",
    val userId: String = "",
    val beneficiaryName: String = "",
    val beneficiaryAccountNumber: String = "",
    val bankName: String = "",
    val nickname: String = "", // Optional friendly name
    @ServerTimestamp
    val createdAt: Date? = null,
    @ServerTimestamp
    val updatedAt: Date? = null
) : Serializable

