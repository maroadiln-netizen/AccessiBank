package com.example.accessibank.firestore.repository

import android.content.Context
import com.example.accessibank.firestore.model.FirestoreBeneficiary
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreBeneficiaryRepository(private val context: Context) {
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val beneficiariesCollection = db.collection("beneficiaries")

    /**
     * Create a new beneficiary
     */
    suspend fun createBeneficiary(beneficiary: FirestoreBeneficiary): String {
        val docRef = beneficiariesCollection.document()
        val beneficiaryWithId = beneficiary.copy(beneficiaryId = docRef.id)
        docRef.set(beneficiaryWithId).await()
        return docRef.id
    }

    /**
     * Get all beneficiaries for a user
     */
    suspend fun getBeneficiariesByUserId(userId: String): List<FirestoreBeneficiary> {
        val snapshot = beneficiariesCollection
            .whereEqualTo("userId", userId)
            .get()
            .await()
        return snapshot.toObjects(FirestoreBeneficiary::class.java)
    }

    /**
     * Observe beneficiaries for a user in real-time
     */
    fun observeBeneficiariesByUserId(userId: String): Flow<List<FirestoreBeneficiary>> = callbackFlow {
        val listener = beneficiariesCollection
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val beneficiaries = snapshot.toObjects(FirestoreBeneficiary::class.java)
                    trySend(beneficiaries)
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get a beneficiary by ID
     */
    suspend fun getBeneficiaryById(beneficiaryId: String): FirestoreBeneficiary? {
        val snapshot = beneficiariesCollection.document(beneficiaryId).get().await()
        return snapshot.toObject(FirestoreBeneficiary::class.java)
    }

    /**
     * Update beneficiary details
     */
    suspend fun updateBeneficiary(beneficiary: FirestoreBeneficiary) {
        beneficiariesCollection.document(beneficiary.beneficiaryId)
            .set(beneficiary)
            .await()
    }

    /**
     * Delete a beneficiary
     */
    suspend fun deleteBeneficiary(beneficiaryId: String) {
        beneficiariesCollection.document(beneficiaryId).delete().await()
    }
}

