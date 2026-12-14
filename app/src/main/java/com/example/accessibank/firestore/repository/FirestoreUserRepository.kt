package com.example.accessibank.firestore.repository

import com.example.accessibank.firestore.model.FirestoreUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.callbackFlow

class FirestoreUserRepository {
    private val db = FirebaseFirestore.getInstance()
    private val usersCollection = db.collection("users")

    suspend fun createUser(user: FirestoreUser): String {
        android.util.Log.d("FirestoreUserRepository", "Creating user: ${user.name}, ${user.email}")
        android.util.Log.d("FirestoreUserRepository", "User data: $user")
        try {
            val docRef = usersCollection.add(user).await()
            android.util.Log.d("FirestoreUserRepository", "User created with ID: ${docRef.id}")
            android.util.Log.d("FirestoreUserRepository", "Document path: ${docRef.path}")
            return docRef.id
        } catch (e: Exception) {
            android.util.Log.e("FirestoreUserRepository", "Failed to create user: ${e.message}", e)
            throw e
        }
    }

    suspend fun getUserById(userId: String): FirestoreUser? {
        return try {
            usersCollection.document(userId).get().await().toObject(FirestoreUser::class.java)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getUserByEmail(email: String): FirestoreUser? {
        return try {
            // Always search with lowercase email for case-insensitive lookup
            val lowercaseEmail = email.lowercase()
            android.util.Log.d("FirestoreUserRepository", "Searching for email: $lowercaseEmail")
            val query = usersCollection.whereEqualTo("email", lowercaseEmail).limit(1)
            val snapshot = query.get().await()
            android.util.Log.d("FirestoreUserRepository", "Email query result: ${snapshot.size()} documents")
            if (!snapshot.isEmpty) {
                val user = snapshot.documents.first().toObject(FirestoreUser::class.java)
                android.util.Log.d("FirestoreUserRepository", "Found user by email: ${user?.name}")
                user
            } else {
                android.util.Log.d("FirestoreUserRepository", "No user found with email: $lowercaseEmail")
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("FirestoreUserRepository", "Error searching by email: ${e.message}")
            null
        }
    }

    suspend fun getUserByName(name: String): FirestoreUser? {
        return try {
            android.util.Log.d("FirestoreUserRepository", "Searching for user by name: $name")
            val query = usersCollection.whereEqualTo("name", name).limit(1)
            val snapshot = query.get().await()
            android.util.Log.d("FirestoreUserRepository", "Name query result: ${snapshot.size()} documents")
            if (!snapshot.isEmpty) {
                val user = snapshot.documents.first().toObject(FirestoreUser::class.java)
                android.util.Log.d("FirestoreUserRepository", "Found user by name: ${user?.name}")
                user
            } else {
                android.util.Log.d("FirestoreUserRepository", "No user found with name: $name")
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("FirestoreUserRepository", "Error searching by name: ${e.message}")
            null
        }
    }

    suspend fun updateUser(userId: String, user: FirestoreUser) {
        usersCollection.document(userId).set(user).await()
    }

    suspend fun updateUserField(userId: String, field: String, value: Any) {
        try {
            usersCollection.document(userId).update(field, value).await()
            android.util.Log.d("FirestoreUserRepository", "Updated user $userId field $field to $value")
        } catch (e: Exception) {
            android.util.Log.e("FirestoreUserRepository", "Failed to update user field: ${e.message}", e)
            throw e
        }
    }

    suspend fun deleteUser(userId: String) {
        try {
            android.util.Log.d("FirestoreUserRepository", "Deleting user: $userId")
            usersCollection.document(userId).delete().await()
            android.util.Log.d("FirestoreUserRepository", "User deleted successfully")
        } catch (e: Exception) {
            android.util.Log.e("FirestoreUserRepository", "Error deleting user: ${e.message}")
            throw e
        }
    }

    suspend fun getAllUsers(): List<FirestoreUser> {
        return try {
            android.util.Log.d("FirestoreUserRepository", "Getting all users...")
            val snapshot = usersCollection.get().await()
            val users = snapshot.documents.mapNotNull { it.toObject(FirestoreUser::class.java) }
            android.util.Log.d("FirestoreUserRepository", "Found ${users.size} users: ${users.map { "${it.name} (${it.email})" }}")
            users
        } catch (e: Exception) {
            android.util.Log.e("FirestoreUserRepository", "Error getting all users: ${e.message}")
            emptyList()
        }
    }

    fun getOrCreateUserByEmail(email: String, name: String, passwordHash: String): Flow<FirestoreUser> = flow {
        val existingUser = getUserByEmail(email)
        if (existingUser != null) {
            emit(existingUser)
        } else {
            val newUser = FirestoreUser(
                name = name,
                email = email,
                passwordHash = passwordHash
            )
            val userId = createUser(newUser)
            val createdUser = getUserById(userId)
            if (createdUser != null) {
                emit(createdUser)
            } else {
                throw Exception("Failed to create user")
            }
        }
    }

    fun observeUser(userId: String): Flow<FirestoreUser?> = callbackFlow {
        try {
            usersCollection.document(userId).addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(null)
                    return@addSnapshotListener
                }
                val user = snapshot?.toObject(FirestoreUser::class.java)
                trySend(user)
            }
            // Note: Listener will be cleaned up when the flow is cancelled
        } catch (e: Exception) {
            trySend(null)
        }
    }
}
