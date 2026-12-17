package com.example.eldroid_draft.auth.changepassword

import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth

class ChangePasswordModel(private val auth: FirebaseAuth) : ChangePasswordContract.Model {
    override fun updatePassword(current: String, new: String, listener: ChangePasswordContract.Model.OnFinishedListener) {
        val user = auth.currentUser
        if (user != null && user.email != null) {
            val credential = EmailAuthProvider.getCredential(user.email!!, current)
            user.reauthenticate(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    user.updatePassword(new).addOnCompleteListener { updateTask ->
                        if (updateTask.isSuccessful) {
                            listener.onSuccess()
                        } else {
                            listener.onFailure(updateTask.exception?.message ?: "Failed to update password")
                        }
                    }
                } else {
                    listener.onFailure("Authentication failed. Check your current password.")
                }
            }
        } else {
            listener.onFailure("User not logged in.")
        }
    }
}
