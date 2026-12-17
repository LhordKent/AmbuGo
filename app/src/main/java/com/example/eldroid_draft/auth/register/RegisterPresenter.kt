package com.example.eldroid_draft.auth.register

import java.util.regex.Pattern

class RegisterPresenter(
    private var view: RegisterContract.View?,
    private val model: RegisterContract.Model
) : RegisterContract.Presenter, RegisterContract.Model.OnRegisterFinishedListener {

    // Regex for: at least 12 chars, 1 uppercase, 1 lowercase, 1 number, 1 special character
    private val passwordPattern = Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@\$!%*?&])[A-Za-z\\d@\$!%*?&]{12,}\$")

    override fun start() {
        // Init
    }

    override fun onDestroy() {
        view = null
    }

    override fun register(firstName: String, lastName: String, contactNumber: String, email: String, password: CharSequence, confirmPassword: CharSequence, role: String) {
        if (firstName.isBlank()) {
            view?.showError("First Name cannot be empty.")
            return
        }

        if (lastName.isBlank()) {
            view?.showError("Last Name cannot be empty.")
            return
        }

        if (contactNumber.isBlank()) {
            view?.showError("Contact Number cannot be empty.")
            return
        }

        if (email.isBlank()) {
            view?.showError("Email cannot be empty.")
            return
        }
        
        // Let's add basic email validation regex
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            view?.showError("Please enter a valid email address.")
            return
        }

        if (password.toString() != confirmPassword.toString()) {
            view?.showPasswordValidationError("Passwords do not match.")
            return
        }

        if (!isPasswordValid(password)) {
            view?.showPasswordValidationError("Password must be at least 12 characters long and contain at least one uppercase letter, one lowercase letter, one number, and one special character.")
            return
        }

        view?.showLoading()
        model.createUser(firstName, lastName, contactNumber, email, password, role, this)
    }

    override fun isPasswordValid(password: CharSequence): Boolean {
        return passwordPattern.matcher(password).matches()
    }

    override fun onSuccess() {
        view?.hideLoading()
        view?.navigateToLogin()
    }

    override fun onFailure(error: String) {
        view?.hideLoading()
        view?.showError(error)
    }
}
