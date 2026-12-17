package com.example.eldroid_draft.auth.login

import com.example.eldroid_draft.base.BasePresenter
import com.example.eldroid_draft.base.BaseView

interface LoginContract {
    interface View : BaseView<Presenter> {
        fun navigateToDriverDashboard()
        fun navigateToEnforcerDashboard()
        fun clearPasswordFields()
    }

    interface Presenter : BasePresenter {
        fun login(email: String, password: CharSequence)
        fun validateCredentials(email: String, password: CharSequence): Boolean
    }

    interface Model {
        interface OnLoginFinishedListener {
            fun onSuccess(role: String)
            fun onFailure(error: String)
        }
        fun restoreSession(listener: OnLoginFinishedListener): Boolean
        fun authenticateUser(email: String, password: CharSequence, listener: OnLoginFinishedListener)
    }
}
