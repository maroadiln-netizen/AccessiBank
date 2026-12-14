package com.example.accessibank.firestore.repository

import android.content.Context
import com.example.accessibank.firestore.model.FirestoreCard
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreCardRepository(private val context: Context) {
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val cardsCollection = db.collection("cards")

    /**
     * Create a new card
     */
    suspend fun createCard(card: FirestoreCard): String {
        val docRef = cardsCollection.document()
        val cardWithId = card.copy(cardId = docRef.id)
        docRef.set(cardWithId).await()
        return docRef.id
    }

    /**
     * Get all cards for a user
     */
    suspend fun getCardsByUserId(userId: String): List<FirestoreCard> {
        val snapshot = cardsCollection
            .whereEqualTo("userId", userId)
            .get()
            .await()
        return snapshot.toObjects(FirestoreCard::class.java)
    }

    /**
     * Observe cards for a user in real-time
     */
    fun observeCardsByUserId(userId: String): Flow<List<FirestoreCard>> = callbackFlow {
        val listener = cardsCollection
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val cards = snapshot.toObjects(FirestoreCard::class.java)
                    trySend(cards)
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get a card by ID
     */
    suspend fun getCardById(cardId: String): FirestoreCard? {
        val snapshot = cardsCollection.document(cardId).get().await()
        return snapshot.toObject(FirestoreCard::class.java)
    }

    /**
     * Update card status (freeze/unfreeze)
     */
    suspend fun updateCardStatus(cardId: String, status: String) {
        cardsCollection.document(cardId)
            .update("status", status)
            .await()
    }

    /**
     * Delete a card
     */
    suspend fun deleteCard(cardId: String) {
        cardsCollection.document(cardId).delete().await()
    }

    /**
     * Update card details
     */
    suspend fun updateCard(card: FirestoreCard) {
        cardsCollection.document(card.cardId)
            .set(card)
            .await()
    }
}