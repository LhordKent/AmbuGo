package com.example.eldroid_draft.auth.login

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class LoginModel(
    private val auth: FirebaseAuth,
    private val database: FirebaseDatabase
) : LoginContract.Model {

    override fun restoreSession(listener: LoginContract.Model.OnLoginFinishedListener): Boolean {
        val userId = auth.currentUser?.uid ?: return false
        fetchRole(userId, listener)
        return true
    }

    override fun authenticateUser(
        email: String,
        password: CharSequence,
        listener: LoginContract.Model.OnLoginFinishedListener
    ) {
        auth.signInWithEmailAndPassword(email, password.toString())
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val userId = task.result.user?.uid
                    if (userId != null) {
                        fetchRole(userId, listener)
                    } else {
                        listener.onFailure("User ID is null after login.")
                    }
                } else {
                    val exception = task.exception
                    val errorMessage = when (exception) {
                        is com.google.firebase.auth.FirebaseAuthInvalidUserException -> "Invalid email or password. Please try again."
                        is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException -> "Invalid email or password. Please try again."
                        else -> "Authentication failed. Please check your network or try again."
                    }
                    listener.onFailure(errorMessage)
                }
            }
    }

    private fun fetchRole(userId: String, listener: LoginContract.Model.OnLoginFinishedListener) {
        database.reference.child("users").child(userId).get()
            .addOnCompleteListener { task ->
                if (auth.currentUser?.uid != userId) return@addOnCompleteListener
                val role = if (task.isSuccessful) task.result.child("role").value as? String else null
                if (role.equals("ENFORCER", ignoreCase = true) ||
                    role.equals("DRIVER", ignoreCase = true)
                ) {
                    listener.onSuccess(requireNotNull(role))
                } else {
                    auth.signOut()
                    listener.onFailure(
                        if (task.isSuccessful) "No valid role was found for this account."
                        else "Failed to retrieve user role. Please try again."
                    )
                }
            }
    }
}
