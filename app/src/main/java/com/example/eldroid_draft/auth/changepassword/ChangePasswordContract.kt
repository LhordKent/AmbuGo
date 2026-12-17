package com.example.eldroid_draft.auth.changepassword

import com.example.eldroid_draft.base.BasePresenter
import com.example.eldroid_draft.base.BaseView

interface ChangePasswordContract {
    interface View : BaseView<Presenter> {
        fun onSuccess()
        fun showCurrentPasswordError(msg: String)
        fun showNewPasswordError(msg: String)
        fun showConfirmPasswordError(msg: String)
        fun clearErrors()
    }

    interface Presenter : BasePresenter {
        fun changePassword(current: String, new: String, confirm: String)
    }

    interface Model {
        interface OnFinishedListener {
            fun onSuccess()
            fun onFailure(error: String)
        }
        fun updatePassword(current: String, new: String, listener: OnFinishedListener)
    }
}
