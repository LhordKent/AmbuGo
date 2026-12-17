package com.example.eldroid_draft.auth.register

import com.example.eldroid_draft.base.BasePresenter
import com.example.eldroid_draft.base.BaseView

interface RegisterContract {
    interface View : BaseView<Presenter> {
        fun navigateToLogin()
        fun showPasswordValidationError(errorMsg: String)
    }

    interface Presenter : BasePresenter {
        fun register(firstName: String, lastName: String, contactNumber: String, email: String, password: CharSequence, confirmPassword: CharSequence, role: String)
        fun isPasswordValid(password: CharSequence): Boolean
    }

    interface Model {
        interface OnRegisterFinishedListener {
            fun onSuccess()
            fun onFailure(error: String)
        }
        fun createUser(firstName: String, lastName: String, contactNumber: String, email: String, password: CharSequence, role: String, listener: OnRegisterFinishedListener)
    }
}
