package com.example.accessibank.firestore.repository

import android.content.Context
import com.example.accessibank.firestore.model.FirestoreDebitOrder
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreDebitOrderRepository(private val context: Context) {
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val debitOrdersCollection = db.collection("debitOrders")

    /**
     * Create a new debit order
     */
    suspend fun createDebitOrder(debitOrder: FirestoreDebitOrder): String {
        val docRef = debitOrdersCollection.document()
        val debitOrderWithId = debitOrder.copy(debitOrderId = docRef.id)
        docRef.set(debitOrderWithId).await()
        return docRef.id
    }

    /**
     * Get all debit orders for a user
     */
    fun getDebitOrdersForUser(userId: String): Flow<List<FirestoreDebitOrder>> = callbackFlow {
        val listener = debitOrdersCollection
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val debitOrders = snapshot.toObjects(FirestoreDebitOrder::class.java)
                    trySend(debitOrders)
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get a debit order by ID
     */
    suspend fun getDebitOrderById(debitOrderId: String): FirestoreDebitOrder? {
        val snapshot = debitOrdersCollection.document(debitOrderId).get().await()
        return snapshot.toObject(FirestoreDebitOrder::class.java)
    }

    /**
     * Update debit order status (approve, reject, stop, reverse)
     */
    suspend fun updateDebitOrderStatus(debitOrderId: String, status: String) {
        debitOrdersCollection.document(debitOrderId)
            .update("status", status)
            .await()
    }

    /**
     * Delete a debit order
     */
    suspend fun deleteDebitOrder(debitOrderId: String) {
        debitOrdersCollection.document(debitOrderId).delete().await()
    }

    /**
     * Update debit order details
     */
    suspend fun updateDebitOrder(debitOrder: FirestoreDebitOrder) {
        debitOrdersCollection.document(debitOrder.debitOrderId)
            .set(debitOrder)
            .await()
    }
}

