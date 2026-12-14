package com.example.accessibank.firestore

import android.content.Context
import com.example.accessibank.firestore.repository.FirestoreAccountRepository
import com.example.accessibank.firestore.repository.FirestoreBeneficiaryRepository
import com.example.accessibank.firestore.repository.FirestoreCardRepository
import com.example.accessibank.firestore.repository.FirestoreDebitOrderRepository
import com.example.accessibank.firestore.repository.FirestoreTransactionRepository
import com.example.accessibank.firestore.repository.FirestoreUserRepository

object FirestoreServiceLocator {
    private var _context: Context? = null
    private var _userRepository: FirestoreUserRepository? = null
    private var _accountRepository: FirestoreAccountRepository? = null
    private var _transactionRepository: FirestoreTransactionRepository? = null
    private var _cardRepository: FirestoreCardRepository? = null
    private var _debitOrderRepository: FirestoreDebitOrderRepository? = null
    private var _beneficiaryRepository: FirestoreBeneficiaryRepository? = null

    val userRepository: FirestoreUserRepository
        get() = _userRepository ?: FirestoreUserRepository().also { _userRepository = it }

    val accountRepository: FirestoreAccountRepository
        get() = _accountRepository ?: FirestoreAccountRepository().also { _accountRepository = it }

    val transactionRepository: FirestoreTransactionRepository
        get() = _transactionRepository ?: FirestoreTransactionRepository().also { _transactionRepository = it }

    val cardRepository: FirestoreCardRepository
        get() = _cardRepository ?: FirestoreCardRepository(_context!!).also { _cardRepository = it }

    val debitOrderRepository: FirestoreDebitOrderRepository
        get() = _debitOrderRepository ?: FirestoreDebitOrderRepository(_context!!).also { _debitOrderRepository = it }

    val beneficiaryRepository: FirestoreBeneficiaryRepository
        get() = _beneficiaryRepository ?: FirestoreBeneficiaryRepository(_context!!).also { _beneficiaryRepository = it }

    fun init(context: Context) {
        try {
            android.util.Log.d("FirestoreServiceLocator", "Initializing Firebase...")
            _context = context.applicationContext
            // Initialize Firebase
            FirebaseInitializer.initialize(context)
            // Initialize repositories
            _userRepository = FirestoreUserRepository()
            _accountRepository = FirestoreAccountRepository()
            _transactionRepository = FirestoreTransactionRepository()
            _cardRepository = FirestoreCardRepository(context)
            _debitOrderRepository = FirestoreDebitOrderRepository(context)
            _beneficiaryRepository = FirestoreBeneficiaryRepository(context)
            android.util.Log.d("FirestoreServiceLocator", "Firebase initialized successfully")
        } catch (e: Exception) {
            // Log error but don't crash
            android.util.Log.e("FirestoreServiceLocator", "Failed to initialize Firebase: ${e.message}")
        }
    }
}
