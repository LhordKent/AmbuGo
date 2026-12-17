package com.example.eldroid_draft.auth.login

class LoginPresenter(
    private var view: LoginContract.View?,
    private val model: LoginContract.Model
) : LoginContract.Presenter, LoginContract.Model.OnLoginFinishedListener {

    override fun start() {
        if (model.restoreSession(this)) view?.showLoading()
    }

    override fun onDestroy() {
        view = null
    }

    override fun login(email: String, password: CharSequence) {
        if (!validateCredentials(email, password)) {
            view?.showError("Please enter a valid Email and Password.")
            return
        }

        view?.showLoading()
        model.authenticateUser(email, password, this)
    }

    override fun validateCredentials(email: String, password: CharSequence): Boolean {
        if (email.isBlank() || password.isBlank()) return false
        return android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()
    }

    override fun onSuccess(role: String) {
        view?.hideLoading()
        view?.clearPasswordFields()
        if (role.equals("ENFORCER", ignoreCase = true)) {
            view?.navigateToEnforcerDashboard()
        } else {
            view?.navigateToDriverDashboard()
        }
    }

    override fun onFailure(error: String) {
        view?.hideLoading()
        view?.showError(error)
    }
}
