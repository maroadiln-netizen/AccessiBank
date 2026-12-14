package com.example.accessibank.firestore.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class FirestoreCard(
    @DocumentId
    val cardId: String = "",
    val userId: String = "",
    val accountId: String = "",
    val cardNumber: String = "",
    val cardType: String = "VIRTUAL",
    val cardName: String = "",
    val status: String = "ACTIVE",
    val expiryMonth: Int = 12,
    val expiryYear: Int = 2025,
    val cvv: String = "",
    @ServerTimestamp
    val createdAt: Date? = null,
    @ServerTimestamp
    val updatedAt: Date? = null
) {
    // function to get last 4 digits for display
    fun getLastFourDigits(): String {
        return if (cardNumber.length >= 4) {
            cardNumber.takeLast(4)
        } else {
            cardNumber
        }
    }
    // function to get masked card number for list view
    fun getMaskedCardNumber(): String {
        return "**** **** **** ${getLastFourDigits()}"
    }
    // function to get formatted full card number
    fun getFormattedCardNumber(): String {
        return if (cardNumber.length == 16) {
            "${cardNumber.substring(0, 4)} ${cardNumber.substring(4, 8)} ${cardNumber.substring(8, 12)} ${cardNumber.substring(12, 16)}"
        } else {
            cardNumber
        }
    }
}

