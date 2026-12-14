package com.example.accessibank.firestore

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore

object FirebaseInitializer {
    private var isInitialized = false
    
    fun initialize(context: Context) {
        if (!isInitialized) {
            try {
                android.util.Log.d("FirebaseInitializer", "Starting Firebase initialization...")
                
                // Check if Firebase is already initialized
                val firebaseApp = try {
                    FirebaseApp.getInstance()
                } catch (e: Exception) {
                    null
                }
                
                if (firebaseApp == null) {
                    // Initialize Firebase
                    FirebaseApp.initializeApp(context)
                    android.util.Log.d("FirebaseInitializer", "Firebase app initialized")
                } else {
                    android.util.Log.d("FirebaseInitializer", "Firebase app already initialized")
                }
                
                // Get Firestore instance (this will initialize it)
                FirebaseFirestore.getInstance()
                android.util.Log.d("FirebaseInitializer", "Firestore instance obtained")
                
                isInitialized = true
                android.util.Log.d("FirebaseInitializer", "Firebase initialization completed successfully")
            } catch (e: Exception) {
                android.util.Log.e("FirebaseInitializer", "Firebase initialization failed: ${e.message}", e)
                // Don't throw the exception, just log it and continue
                // This allows the app to continue even if Firebase has issues
                android.util.Log.w("FirebaseInitializer", "Continuing without Firebase initialization")
            }
        }
    }
}