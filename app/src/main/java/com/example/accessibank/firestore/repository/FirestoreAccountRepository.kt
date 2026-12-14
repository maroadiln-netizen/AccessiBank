package com.example.accessibank.firestore.repository

import com.example.accessibank.firestore.model.FirestoreAccount
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.awaitClose

class FirestoreAccountRepository {
    private val db = FirebaseFirestore.getInstance()
    private val accountsCollection = db.collection("accounts")

    suspend fun createAccount(account: FirestoreAccount): String {
        val docRef = accountsCollection.add(account).await()
        return docRef.id
    }

    suspend fun getAccountById(accountId: String): FirestoreAccount? {
        return try {
            accountsCollection.document(accountId).get().await().toObject(FirestoreAccount::class.java)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getAccountByUserId(userId: String): FirestoreAccount? {
        return try {
            val query = accountsCollection.whereEqualTo("userId", userId).limit(1)
            val snapshot = query.get().await()
            if (!snapshot.isEmpty) {
                snapshot.documents.first().toObject(FirestoreAccount::class.java)
            } else null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getAccountByAccountNumber(accountNumber: String): FirestoreAccount? {
        return try {
            android.util.Log.d("FirestoreAccountRepository", "Searching for account number: $accountNumber")
            val query = accountsCollection.whereEqualTo("accountNumber", accountNumber).limit(1)
            val snapshot = query.get().await()
            android.util.Log.d("FirestoreAccountRepository", "Account number query result: ${snapshot.size()} documents")
            if (!snapshot.isEmpty) {
                val account = snapshot.documents.first().toObject(FirestoreAccount::class.java)
                android.util.Log.d("FirestoreAccountRepository", "Found account: ${account?.accountId}")
                account
            } else {
                android.util.Log.d("FirestoreAccountRepository", "No account found with number: $accountNumber")
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("FirestoreAccountRepository", "Error searching by account number: ${e.message}")
            null
        }
    }

    suspend fun updateAccount(accountId: String, account: FirestoreAccount) {
        accountsCollection.document(accountId).set(account).await()
    }

    suspend fun ensurePrimaryAccount(userId: String, userName: String = "", userEmail: String = ""): FirestoreAccount {
        val existingAccount = getAccountByUserId(userId)
        if (existingAccount != null) {
            return existingAccount
        } else {
            // Create new account
            val newAccount = FirestoreAccount(
                userId = userId,
                userName = userName,
                userEmail = userEmail,
                balanceCents = 100000L, // R 1000.00 default balance
                accountType = "CURRENT",
                accountNumber = generateAccountNumber()
            )
            val accountId = createAccount(newAccount)
            return getAccountById(accountId) ?: throw Exception("Failed to create account")
        }
    }

    suspend fun updateBalance(accountId: String, newBalanceCents: Long) {
        accountsCollection.document(accountId).update("balanceCents", newBalanceCents).await()
    }

    suspend fun updateEapLimit(accountId: String, newEapLimitCents: Long) {
        accountsCollection.document(accountId).update("eapLimitCents", newEapLimitCents).await()
    }

    /**
     * Migrate old accounts from SAVINGS to CURRENT type and add missing fields
     */
    suspend fun migrateAccount(accountId: String, userName: String, userEmail: String) {
        val updates = hashMapOf<String, Any>(
            "accountType" to "CURRENT",
            "userName" to userName,
            "userEmail" to userEmail
        )
        accountsCollection.document(accountId)
            .update(updates)
            .await()
    }

    suspend fun deleteAccount(accountId: String) {
        try {
            android.util.Log.d("FirestoreAccountRepository", "Deleting account: $accountId")
            accountsCollection.document(accountId).delete().await()
            android.util.Log.d("FirestoreAccountRepository", "Account deleted successfully")
        } catch (e: Exception) {
            android.util.Log.e("FirestoreAccountRepository", "Error deleting account: ${e.message}")
            throw e
        }
    }

    fun observeAccount(userId: String): Flow<FirestoreAccount?> = callbackFlow {
        android.util.Log.d("FirestoreAccountRepository", "Setting up real-time listener for account, userId: $userId")
        
        val listener = accountsCollection
            .whereEqualTo("userId", userId)
            .limit(1)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("FirestoreAccountRepository", "Error in account listener: ${error.message}")
                    trySend(null)
                    return@addSnapshotListener
                }
                
                if (snapshot != null && !snapshot.isEmpty) {
                    val account = snapshot.documents.first().toObject(FirestoreAccount::class.java)
                    android.util.Log.d("FirestoreAccountRepository", "Real-time update: Account balance updated")
                    trySend(account)
                } else {
                    trySend(null)
                }
            }
        
        awaitClose {
            android.util.Log.d("FirestoreAccountRepository", "Removing account listener")
            listener.remove()
        }
    }

    private fun generateAccountNumber(): String {
        // Generate a realistic 10-digit account number
        val randomDigits = (1000000000..9999999999L).random()
        return randomDigits.toString()
    }
}















