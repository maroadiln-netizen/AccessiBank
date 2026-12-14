package com.example.accessibank.firestore.ui

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreAccount
import com.example.accessibank.firestore.model.FirestoreTransaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FirestoreDashboardViewModel : ViewModel() {
    private val accountRepo = FirestoreServiceLocator.accountRepository
    private val transactionRepo = FirestoreServiceLocator.transactionRepository

    private val _primaryAccount = MutableLiveData<FirestoreAccount?>()
    val primaryAccount: LiveData<FirestoreAccount?> = _primaryAccount

    private val _recentTransactions = MutableLiveData<List<FirestoreTransaction>>()
    val recentTransactions: LiveData<List<FirestoreTransaction>> = _recentTransactions
    
    private var currentUserId: String? = null
    private var isObserving = false

    fun loadForUser(userId: String) {
        // Prevent redundant loads for the same user
        if (currentUserId == userId && isObserving) {
            android.util.Log.d("FirestoreDashboardViewModel", "Already observing user: $userId, skipping reload")
            return
        }
        
        currentUserId = userId
        viewModelScope.launch {
            try {
                android.util.Log.d("FirestoreDashboardViewModel", "Loading data for user: $userId")
                
                // Get user info first
                val userRepo = FirestoreServiceLocator.userRepository
                val user = userRepo.getUserById(userId)
                
                // Ensure account exists first
                val account = accountRepo.ensurePrimaryAccount(
                    userId, 
                    userName = user?.name ?: "", 
                    userEmail = user?.email ?: ""
                )
                android.util.Log.d("FirestoreDashboardViewModel", "Account ensured: ${account.accountId}")

                // Migrate old accounts: update type and add missing user fields
                if (account.accountType == "SAVINGS" || account.userName.isEmpty() || account.userEmail.isEmpty()) {
                    android.util.Log.d("FirestoreDashboardViewModel", "Migrating account - updating type and user fields")
                    accountRepo.migrateAccount(
                        account.accountId,
                        userName = user?.name ?: "",
                        userEmail = user?.email ?: ""
                    )
                }

                // Start real-time listeners
                isObserving = true
                observeAccount(userId)
                observeRecentTransactions(account.accountId)
            } catch (e: Exception) {
                android.util.Log.e("FirestoreDashboardViewModel", "Error loading data: ${e.message}", e)
                _primaryAccount.value = null
                _recentTransactions.value = emptyList()
            }
        }
    }

    private fun observeAccount(userId: String) {
        viewModelScope.launch {
            try {
                accountRepo.observeAccount(userId).collect { account ->
                    _primaryAccount.value = account
                }
            } catch (e: Exception) {
                android.util.Log.e("FirestoreDashboardViewModel", "Error observing account: ${e.message}")
            }
        }
    }

    private fun observeRecentTransactions(accountId: String) {
        viewModelScope.launch {
            try {
                transactionRepo.observeTransactions(accountId, 5).collect { transactions ->
                    _recentTransactions.value = transactions
                }
            } catch (e: Exception) {
                android.util.Log.e("FirestoreDashboardViewModel", "Error observing transactions: ${e.message}")
            }
        }
    }
    
    override fun onCleared() {
        super.onCleared()
        android.util.Log.d("FirestoreDashboardViewModel", "ViewModel cleared - coroutines will be cancelled automatically")
    }
}