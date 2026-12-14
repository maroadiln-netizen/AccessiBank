package com.example.accessibank.firestore.repository

import com.example.accessibank.firestore.model.FirestoreTransaction
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.awaitClose
import java.util.Calendar
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

class FirestoreTransactionRepository {
    private val db = FirebaseFirestore.getInstance()
    private val transactionsCollection = db.collection("transactions")
    
    // Cache for EAP spending calculations (accountId -> Pair(spending, timestamp))
    private val eapSpendingCache = ConcurrentHashMap<String, Pair<Long, Long>>()
    private val cacheValidityMs = 60000L // 60 seconds cache validity - improved performance while maintaining accuracy

    suspend fun createTransaction(transaction: FirestoreTransaction): String {
        val docRef = transactionsCollection.add(transaction).await()
        
        // Clear EAP spending cache for the account owner since a new transaction affects their monthly spending
        clearEapSpendingCache(transaction.accountOwnerId)
        
        // No delay needed - real-time listeners will handle updates
        android.util.Log.d("FirestoreTransactionRepository", "Created transaction ${docRef.id} and cleared EAP cache for account: ${transaction.accountOwnerId}")
        
        return docRef.id
    }

    suspend fun getTransactionById(transactionId: String): FirestoreTransaction? {
        return try {
            transactionsCollection.document(transactionId).get().await().toObject(FirestoreTransaction::class.java)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getTransactionsByAccountOwner(accountOwnerId: String, limit: Int = 10): List<FirestoreTransaction> {
        return try {
            android.util.Log.d("FirestoreTransactionRepository", "Querying transactions for accountOwnerId: $accountOwnerId with limit: $limit")
            // Get all transactions for this account and sort in memory
            // Can't use .orderBy() with .whereEqualTo() on different fields without a composite index
            val query = transactionsCollection
                .whereEqualTo("accountOwnerId", accountOwnerId)
            val snapshot = query.get().await()
            val transactions = snapshot.documents.mapNotNull { it.toObject(FirestoreTransaction::class.java) }
                .sortedByDescending { it.dateUtcMillis?.time ?: 0L } // Sort by date in memory, handle nulls
                .take(limit) // Take only the number we need
            android.util.Log.d("FirestoreTransactionRepository", "Found ${transactions.size} transactions for account $accountOwnerId")
            transactions
        } catch (e: Exception) {
            android.util.Log.e("FirestoreTransactionRepository", "Error getting transactions: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getAllTransactionsByAccountOwner(accountOwnerId: String): List<FirestoreTransaction> {
        return try {
            android.util.Log.d("FirestoreTransactionRepository", "Querying ALL transactions for accountOwnerId: $accountOwnerId")
            // Get all transactions for this account and sort in memory
            // Can't use .orderBy() with .whereEqualTo() on different fields without a composite index
            val query = transactionsCollection
                .whereEqualTo("accountOwnerId", accountOwnerId)
            val snapshot = query.get().await()
            val transactions = snapshot.documents.mapNotNull { it.toObject(FirestoreTransaction::class.java) }
                .sortedByDescending { it.dateUtcMillis?.time ?: 0L } // Sort by date in memory, handle nulls
            android.util.Log.d("FirestoreTransactionRepository", "Found ${transactions.size} total transactions for account $accountOwnerId")
            transactions
        } catch (e: Exception) {
            android.util.Log.e("FirestoreTransactionRepository", "Error getting all transactions: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun deleteTransaction(transactionId: String) {
        transactionsCollection.document(transactionId).delete().await()
    }

    fun observeTransactions(accountOwnerId: String, limit: Int = 10): Flow<List<FirestoreTransaction>> = callbackFlow {
        android.util.Log.d("FirestoreTransactionRepository", "Setting up real-time listener for transactions, accountOwnerId: $accountOwnerId")
        
        val listener = transactionsCollection
            .whereEqualTo("accountOwnerId", accountOwnerId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("FirestoreTransactionRepository", "Error in transaction listener: ${error.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                
                if (snapshot != null) {
                    val transactions = snapshot.documents
                        .mapNotNull { it.toObject(FirestoreTransaction::class.java) }
                        .sortedByDescending { it.dateUtcMillis?.time ?: 0L }
                        .take(limit)
                    android.util.Log.d("FirestoreTransactionRepository", "Real-time update: ${transactions.size} transactions")
                    trySend(transactions)
                } else {
                    trySend(emptyList())
                }
            }
        
        awaitClose {
            android.util.Log.d("FirestoreTransactionRepository", "Removing transaction listener")
            listener.remove()
        }
    }

    fun observeAllTransactions(accountOwnerId: String): Flow<List<FirestoreTransaction>> = callbackFlow {
        android.util.Log.d("FirestoreTransactionRepository", "Setting up real-time listener for ALL transactions, accountOwnerId: $accountOwnerId")
        
        val listener = transactionsCollection
            .whereEqualTo("accountOwnerId", accountOwnerId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("FirestoreTransactionRepository", "Error in ALL transactions listener: ${error.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                
                if (snapshot != null) {
                    val transactions = snapshot.documents
                        .mapNotNull { it.toObject(FirestoreTransaction::class.java) }
                        .sortedByDescending { it.dateUtcMillis?.time ?: 0L }
                    android.util.Log.d("FirestoreTransactionRepository", "Real-time update: ${transactions.size} total transactions")
                    trySend(transactions)
                } else {
                    trySend(emptyList())
                }
            }
        
        awaitClose {
            android.util.Log.d("FirestoreTransactionRepository", "Removing ALL transactions listener")
            listener.remove()
        }
    }

    /**
     * Calculate monthly EAP spending for an account.
     * EAP spending includes:
     * - DEBIT transactions (money going out)
     * - Excludes internal transfers (same user transferring between their own accounts)
     * - Only counts transactions from the current month
     * @param accountId The account ID to calculate spending for
     */
    suspend fun getMonthlyEapSpending(accountId: String): Long {
        return try {
            val currentTime = System.currentTimeMillis()
            
            // Check cache first
            val cached = eapSpendingCache[accountId]
            if (cached != null && (currentTime - cached.second) < cacheValidityMs) {
                android.util.Log.d("FirestoreTransactionRepository", "Using cached EAP spending for account: $accountId = ${cached.first / 100} Rands (cached at ${cached.second})")
                return cached.first
            } else if (cached != null) {
                android.util.Log.d("FirestoreTransactionRepository", "EAP cache expired for account: $accountId, recalculating...")
            } else {
                android.util.Log.d("FirestoreTransactionRepository", "No EAP cache found for account: $accountId, calculating...")
            }
            
            // Get start of current month
            val calendar = Calendar.getInstance()
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            val startOfMonth = calendar.time

            android.util.Log.d("FirestoreTransactionRepository", "Getting monthly EAP spending for account: $accountId from $startOfMonth")

            // Get all transactions for this account (can't use multiple whereEqualTo with whereGreaterThanOrEqualTo without composite index)
            val query = transactionsCollection
                .whereEqualTo("accountOwnerId", accountId)
            
            val snapshot = query.get().await()
            val allTransactions = snapshot.documents.mapNotNull { it.toObject(FirestoreTransaction::class.java) }
            
            android.util.Log.d("FirestoreTransactionRepository", "Found ${allTransactions.size} total transactions for EAP calculation")
            
            // Filter for EAP spending: DEBIT transactions from current month, excluding internal transfers
            val eapTransactions = allTransactions.filter { transaction ->
                transaction.type == "DEBIT" && // Only DEBIT transactions
                transaction.dateUtcMillis != null && // Must have a valid date
                transaction.dateUtcMillis!!.time >= startOfMonth.time && // From current month
                transaction.senderUserId != transaction.recipientUserId // Exclude internal transfers
            }
            
            val totalSpending = eapTransactions.sumOf { it.amountCents }
            
            // Cache the result
            eapSpendingCache[accountId] = Pair(totalSpending, currentTime)
            
            android.util.Log.d("FirestoreTransactionRepository", "Found ${eapTransactions.size} EAP transactions totaling ${totalSpending / 100} Rands")
            
            // Log individual transactions for debugging
            eapTransactions.forEach { transaction ->
                android.util.Log.d("FirestoreTransactionRepository", "EAP Transaction: ${transaction.description} - ${transaction.amountCents / 100} Rands on ${transaction.dateUtcMillis}")
            }
            
            return totalSpending
        } catch (e: Exception) {
            android.util.Log.e("FirestoreTransactionRepository", "Error calculating monthly EAP spending: ${e.message}")
            0L
        }
    }
    
    /**
     * Clear the EAP spending cache for an account (call this after creating a new transaction)
     */
    fun clearEapSpendingCache(accountId: String) {
        val removed = eapSpendingCache.remove(accountId)
        if (removed != null) {
            android.util.Log.d("FirestoreTransactionRepository", "Cleared EAP spending cache for account: $accountId (was ${removed.first / 100} Rands)")
        } else {
            android.util.Log.d("FirestoreTransactionRepository", "No EAP cache to clear for account: $accountId")
        }
    }
    
    /**
     * Force refresh EAP spending calculation by clearing cache and recalculating
     */
    suspend fun forceRefreshEapSpending(accountId: String): Long {
        clearEapSpendingCache(accountId)
        return getMonthlyEapSpending(accountId)
    }
}