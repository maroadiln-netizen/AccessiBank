package com.example.accessibank.security

import android.content.Context
import android.util.Log
import com.example.accessibank.firestore.FirestoreServiceLocator
import com.example.accessibank.firestore.model.FirestoreUser
import com.example.accessibank.session.SessionManager

/**
 * TEMP-DURESS: Central helper that keeps all duress related state in one place so
 * the experiment can be reverted cleanly in the future.
 */
object DuressSecurityHelper {

    private const val TAG = "TEMP-DURESS"

    suspend fun refreshUserSecuritySnapshot(context: Context, userId: String): FirestoreUser? {
        return try {
            val user = FirestoreServiceLocator.userRepository.getUserById(userId)
            if (user != null) {
                SessionManager(context).setAccountLocked(user.accountLocked)
            }
            user
        } catch (e: Exception) {
            Log.e(TAG, "Failed to refresh duress snapshot", e)
            null
        }
    }

    suspend fun lockAccount(
        context: Context,
        userId: String,
        source: String = "duress_pin"
    ) {
        updateAccountLockState(context, userId, true, source)
    }

    suspend fun unlockAccount(
        context: Context,
        userId: String,
        source: String = "manual"
    ) {
        updateAccountLockState(context, userId, false, source)
    }

    private suspend fun updateAccountLockState(
        context: Context,
        userId: String,
        locked: Boolean,
        source: String
    ) {
        try {
            FirestoreServiceLocator.userRepository.updateUserField(userId, "accountLocked", locked)
            SessionManager(context).setAccountLocked(locked)
            if (!locked) {
                SessionManager(context).setDuressModeActive(false)
            }
            Log.d(TAG, "Account lock state updated to $locked by $source")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update account lock flag from $source", e)
            throw e
        }
    }

    fun isAccountLocked(context: Context): Boolean = SessionManager(context).isAccountLocked()

    fun markDuressSession(context: Context, active: Boolean) {
        SessionManager(context).setDuressModeActive(active)
    }

    fun isDuressSession(context: Context): Boolean = SessionManager(context).isDuressModeActive()

    fun buildTransactionBlockedMessage(): String =
        "An error occurred with the transaction. Please contact support."
}


