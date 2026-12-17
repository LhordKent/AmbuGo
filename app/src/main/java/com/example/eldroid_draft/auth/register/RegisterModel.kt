package com.example.eldroid_draft.auth.register

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class RegisterModel(
    private val auth: FirebaseAuth,
    private val database: FirebaseDatabase
) : RegisterContract.Model {

    override fun createUser(
        firstName: String,
        lastName: String,
        contactNumber: String,
        email: String,
        password: CharSequence,
        role: String,
        listener: RegisterContract.Model.OnRegisterFinishedListener
    ) {
        auth.createUserWithEmailAndPassword(email, password.toString())
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val userId = task.result.user?.uid
                    if (userId != null) {
                        val userMap = mapOf(
                            "firstName" to firstName,
                            "lastName" to lastName,
                            "contactNumber" to contactNumber,
                            "email" to email,
                            "role" to role
                        )
                        database.reference.child("users").child(userId).setValue(userMap)
                            .addOnCompleteListener { dbTask ->
                                if (auth.currentUser?.uid == userId) auth.signOut()
                                if (dbTask.isSuccessful) {
                                    listener.onSuccess()
                                } else {
                                    listener.onFailure("Failed to save user role.")
                                }
                            }
                    } else {
                        listener.onFailure("No user ID was returned for the new account.")
                    }
                } else {
                    val errorMessage = task.exception?.message ?: "Registration failed."
                    listener.onFailure(errorMessage)
                }
            }
    }
}
