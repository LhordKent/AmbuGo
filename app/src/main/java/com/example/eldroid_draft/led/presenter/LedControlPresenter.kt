package com.example.eldroid_draft.led.presenter

import com.example.eldroid_draft.led.contract.LedControlContract
import com.example.eldroid_draft.led.model.LedDeviceUpdate

/** Presenter layer: coordinates user actions and turns model results into view updates. */
class LedControlPresenter(
    private var view: LedControlContract.View?,
    private val model: LedControlContract.Model
) : LedControlContract.Presenter, LedControlContract.Model.StatusListener {

    override fun start() {
        view?.setControlsEnabled(false)
        view?.showLoading()
        model.observeDevice(this)
    }

    override fun stop() = model.stopObserving()

    override fun onDestroy() {
        stop()
        view = null
    }

    override fun requestLedState(turnOn: Boolean) {
        val command = if (turnOn) "ON" else "OFF"
        view?.showLoading()
        view?.setControlsEnabled(false)
        model.setRequestedCommand(command) { result ->
            view?.hideLoading()
            view?.setControlsEnabled(true)
            result.fold(
                onSuccess = {
                    view?.showRequestedCommand(command)
                    view?.showSuccess("Request sent. Waiting for signal confirmation.")
                },
                onFailure = { error -> view?.showError(error.message ?: "Unable to send LED command.") }
            )
        }
    }

    override fun onDeviceUpdate(update: LedDeviceUpdate) {
        view?.hideLoading()
        view?.setControlsEnabled(true)
        view?.showRequestedCommand(update.requestedCommand)
        view?.showActualLedState(update.actualLedState)
        view?.showDeviceStatus(update.status)
    }

    override fun onError(message: String) {
        view?.hideLoading()
        view?.setControlsEnabled(false)
        view?.showDeviceStatus("UNAVAILABLE")
        view?.showError("Unable to receive device status: $message")
    }
}
