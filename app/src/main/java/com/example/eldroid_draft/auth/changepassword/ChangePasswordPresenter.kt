package com.example.eldroid_draft.auth.changepassword

import java.util.regex.Pattern

class ChangePasswordPresenter(
    private var view: ChangePasswordContract.View?,
    private val model: ChangePasswordContract.Model
) : ChangePasswordContract.Presenter, ChangePasswordContract.Model.OnFinishedListener {

    private val passwordPattern = Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@\$!%*?&])[A-Za-z\\d@\$!%*?&]{12,}\$")

    override fun start() {}

    override fun onDestroy() {
        view = null
    }

    override fun changePassword(current: String, new: String, confirm: String) {
        view?.clearErrors()

        var hasError = false
        if (current.isBlank()) {
            view?.showCurrentPasswordError("Current password is required")
            hasError = true
        }

        if (new.isBlank() || !passwordPattern.matcher(new).matches()) {
            view?.showNewPasswordError("Password must be at least 12 characters, with uppercase, lowercase, number, and special character.")
            hasError = true
        }

        if (new != confirm) {
            view?.showConfirmPasswordError("Passwords do not match")
            hasError = true
        }

        if (hasError) return

        view?.showLoading()
        model.updatePassword(current, new, this)
    }

    override fun onSuccess() {
        view?.hideLoading()
        view?.onSuccess()
    }

    override fun onFailure(error: String) {
        view?.hideLoading()
        view?.showError(error)
    }
}
