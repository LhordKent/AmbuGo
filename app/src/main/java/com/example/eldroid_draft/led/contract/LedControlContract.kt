package com.example.eldroid_draft.led.contract

import com.example.eldroid_draft.base.BasePresenter
import com.example.eldroid_draft.base.BaseView
import com.example.eldroid_draft.led.model.LedDeviceUpdate

/** Defines the communication boundary between the LED MVP layers. */
interface LedControlContract {
    interface View : BaseView<Presenter> {
        fun showRequestedCommand(command: String)
        fun showActualLedState(state: String)
        fun showDeviceStatus(status: String)
        fun setControlsEnabled(enabled: Boolean)
        fun showSuccess(message: String)
    }

    interface Presenter : BasePresenter {
        fun requestLedState(turnOn: Boolean)
        fun stop()
    }

    interface Model {
        interface StatusListener {
            fun onDeviceUpdate(update: LedDeviceUpdate)
            fun onError(message: String)
        }

        fun observeDevice(listener: StatusListener)
        fun stopObserving()
        fun setRequestedCommand(command: String, onComplete: (Result<Unit>) -> Unit)
    }
}
