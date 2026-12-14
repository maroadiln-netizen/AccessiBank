package com.example.accessibank.session

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SessionManager(private val context: Context) {
    private fun prefs(): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "UserPrefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            context.getSharedPreferences("UserPrefs", Context.MODE_PRIVATE)
        }
    }

    fun setSessionUserId(userId: Long) {
        prefs().edit().putLong("sessionUserId", userId).apply()
    }

    fun getSessionUserId(): Long? {
        val id = prefs().getLong("sessionUserId", -1L)
        return if (id <= 0) null else id
    }
    
    // Firestore string-based user ID methods
    fun setSessionUserIdString(userId: String) {
        android.util.Log.d("SessionManager", "Saving userId: $userId")
        prefs().edit().putString("sessionUserIdString", userId).apply()
        android.util.Log.d("SessionManager", "UserId saved successfully")
    }

    fun getSessionUserIdString(): String? {
        val userId = prefs().getString("sessionUserIdString", null)
        android.util.Log.d("SessionManager", "Retrieved userId: $userId")
        return userId
    }
    
    // MFA verification status methods
    fun setMfaVerified(verified: Boolean) {
        android.util.Log.d("SessionManager", "Saving mfaVerified: $verified")
        prefs().edit().putBoolean("mfaVerified", verified).apply()
        android.util.Log.d("SessionManager", "MfaVerified saved successfully")
    }
    
    fun isMfaVerified(): Boolean {
        val verified = prefs().getBoolean("mfaVerified", false)
        android.util.Log.d("SessionManager", "Retrieved mfaVerified: $verified")
        return verified
    }
    
    fun setFirebaseEmail(email: String) {
        prefs().edit().putString("firebaseEmail", email).apply()
    }
    
    fun getFirebaseEmail(): String? {
        return prefs().getString("firebaseEmail", null)
    }
    
    // PIN authentication status methods
    fun setPinAuthenticated(authenticated: Boolean) {
        prefs().edit().putBoolean("pinAuthenticated", authenticated).apply()
    }
    
    fun isPinAuthenticated(): Boolean {
        return prefs().getBoolean("pinAuthenticated", false)
    }
    
    fun setPinSetupRequired(required: Boolean) {
        prefs().edit().putBoolean("pinSetupRequired", required).apply()
    }
    
    fun isPinSetupRequired(): Boolean {
        return prefs().getBoolean("pinSetupRequired", false)
    }
    
    // Biometric authentication preferences
    fun setBiometricEnabled(enabled: Boolean) {
        prefs().edit().putBoolean("biometricEnabled", enabled).apply()
    }
    
    fun isBiometricEnabled(): Boolean {
        return prefs().getBoolean("biometricEnabled", false)
    }
    
    fun setBiometricAuthenticated(authenticated: Boolean) {
        prefs().edit().putBoolean("biometricAuthenticated", authenticated).apply()
    }
    
    fun isBiometricAuthenticated(): Boolean {
        return prefs().getBoolean("biometricAuthenticated", false)
    }

    fun clearSession() {
        prefs().edit()
            .remove("sessionUserId")
            .remove("sessionUserIdString")
            .remove("mfaVerified")
            .remove("firebaseEmail")
            .remove("pinAuthenticated")
            .remove("pinSetupRequired")
            .remove("biometricEnabled")
            .remove("biometricAuthenticated")
            // TEMP-DURESS: reset duress flags during full sign out.
            .remove("accountLocked")
            .remove("duressModeActive")
            .apply()
    }
    
    // Clear only PIN authentication (for app resume scenarios)
    fun clearPinAuthentication() {
        val stackTrace = Thread.currentThread().stackTrace.take(6).joinToString("\n") { "  at ${it}" }
        android.util.Log.w("SessionManager", "clearPinAuthentication() called from:\n$stackTrace")
        prefs().edit()
            .remove("pinAuthenticated")
            .remove("biometricAuthenticated")
            // TEMP-DURESS: clear transient duress session flag when PIN auth is cleared.
            .remove("duressModeActive")
            .apply()
    }

    // TEMP-DURESS: Local cache of account lock so UI can reflect hidden lock state.
    fun setAccountLocked(locked: Boolean) {
        prefs().edit().putBoolean("accountLocked", locked).apply()
    }

    fun isAccountLocked(): Boolean {
        return prefs().getBoolean("accountLocked", false)
    }

    // TEMP-DURESS: Tracks whether current session was initiated with the duress PIN.
    fun setDuressModeActive(active: Boolean) {
        prefs().edit().putBoolean("duressModeActive", active).apply()
    }

    fun isDuressModeActive(): Boolean {
        return prefs().getBoolean("duressModeActive", false)
    }
}
