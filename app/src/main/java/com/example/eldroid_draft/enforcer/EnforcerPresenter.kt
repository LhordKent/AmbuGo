package com.example.eldroid_draft.enforcer

class EnforcerPresenter(
    private var view: EnforcerContract.View?,
    private val model: EnforcerContract.Model
) : EnforcerContract.Presenter, EnforcerContract.Model.OnEmergencyListener {

    override fun start() {
        view?.showLoading()
        listenForEmergencies()
    }

    override fun onDestroy() {
        model.stopListening()
        view = null
    }

    override fun listenForEmergencies() {
        model.startListening(this)
    }

    override fun overrideTrafficLights() {
        view?.showLoading()
        model.triggerOverride { success ->
            view?.hideLoading()
            if (success) {
                view?.showTrafficOverrideSuccess()
            } else {
                view?.showError("Failed to override traffic lights.")
            }
        }
    }

    override fun onDashboardUpdated(state: CctoDashboardState) {
        view?.hideLoading()
        view?.renderDashboard(state)
    }

    override fun onError(message: String) {
        view?.hideLoading()
        view?.showError("Unable to load signal status. Check your connection.")
    }
}
