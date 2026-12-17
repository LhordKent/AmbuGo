package com.example.eldroid_draft.enforcer

import com.example.eldroid_draft.base.BasePresenter
import com.example.eldroid_draft.base.BaseView

interface EnforcerContract {
    interface View : BaseView<Presenter> {
        fun renderDashboard(state: CctoDashboardState)
        fun showTrafficOverrideSuccess()
    }

    interface Presenter : BasePresenter {
        fun listenForEmergencies()
        fun overrideTrafficLights()
    }

    interface Model {
        interface OnEmergencyListener {
            fun onDashboardUpdated(state: CctoDashboardState)
            fun onError(message: String)
        }
        fun startListening(listener: OnEmergencyListener)
        fun stopListening()
        fun triggerOverride(callback: (Boolean) -> Unit)
    }
}
