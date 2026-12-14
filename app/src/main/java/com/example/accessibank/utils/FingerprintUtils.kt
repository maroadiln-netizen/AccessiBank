package com.example.accessibank.utils

import android.content.Context
import android.hardware.fingerprint.FingerprintManager
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL

object FingerprintUtils {
    
    /**
     * Check if the device supports fingerprint authentication
     * @param context The application context
     * @return true if fingerprint is available and can be used
     */
    fun isFingerprintAvailable(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Use BiometricManager for Android 6.0+ (API 23+)
                val biometricManager = BiometricManager.from(context)
                val canAuthenticate = biometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                
                when (canAuthenticate) {
                    BiometricManager.BIOMETRIC_SUCCESS -> true
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> false
                    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> false
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> false
                    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> false
                    BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> false
                    BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> false
                    else -> false
                }
            } else {
                // For older Android versions, check if FingerprintManager is available
                val fingerprintManager = context.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager
                fingerprintManager?.isHardwareDetected == true && fingerprintManager.hasEnrolledFingerprints()
            }
        } catch (e: Exception) {
            android.util.Log.e("FingerprintUtils", "Error checking fingerprint availability", e)
            false
        }
    }
    
    /**
     * Get a user-friendly message about fingerprint availability
     * @param context The application context
     * @return A message explaining why fingerprint is not available
     */
    fun getFingerprintUnavailableMessage(context: Context): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val biometricManager = BiometricManager.from(context)
                val canAuthenticate = biometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                
                when (canAuthenticate) {
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "Fingerprint hardware not available on this device. This device doesn't have a fingerprint sensor."
                    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Fingerprint hardware is temporarily unavailable. Please try again later."
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "No fingerprints enrolled. Please go to Settings > Security > Fingerprint and add a fingerprint first."
                    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "Security update required for fingerprint authentication. Please update your device."
                    BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> "Fingerprint authentication not supported on this device."
                    BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> "Fingerprint status unknown. Please check your device settings."
                    else -> "Fingerprint authentication not available. Please check your device settings."
                }
            } else {
                "Fingerprint authentication requires Android 6.0 or higher. Please update your device."
            }
        } catch (e: Exception) {
            "Unable to check fingerprint availability. Please check your device settings."
        }
    }
    
    /**
     * Get detailed fingerprint status for debugging and user guidance
     * @param context The application context
     * @return A detailed status message
     */
    fun getFingerprintStatus(context: Context): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val biometricManager = BiometricManager.from(context)
                val canAuthenticate = biometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                
                when (canAuthenticate) {
                    BiometricManager.BIOMETRIC_SUCCESS -> "Fingerprint is available and ready to use"
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No fingerprint sensor detected on this device"
                    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Fingerprint sensor is temporarily unavailable"
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "No fingerprints are enrolled in device settings"
                    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "Device security update required"
                    BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> "Fingerprint authentication is not supported"
                    BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> "Fingerprint status could not be determined"
                    else -> "Unknown fingerprint status: $canAuthenticate"
                }
            } else {
                "Android version too old (${Build.VERSION.SDK_INT}). Requires API 23+ (Android 6.0+)"
            }
        } catch (e: Exception) {
            "Error checking fingerprint status: ${e.message}"
        }
    }
}







