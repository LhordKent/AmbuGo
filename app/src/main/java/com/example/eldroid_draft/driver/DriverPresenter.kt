package com.example.eldroid_draft.driver

class DriverPresenter(
    private var view: DriverContract.View?,
    private val model: DriverContract.Model
) : DriverContract.Presenter {
    val isBroadcasting: Boolean get() = manualEmergencyActive

    override fun start() {
        view?.updateStatusHeader(isBroadcasting)
        model.observeDeviceStatus { signal, isOnline ->
            view?.updateTrafficSignalStatus(signal)
            view?.updateConnectionStatus(isOnline)
        }
    }

    override fun onDestroy() {
        model.stopObserving()
        view = null
    }

    override fun toggleEmergencyMode() {
        if (TabletopDemoService.state.value.blocksManual) return
        manualEmergencyActive = !manualEmergencyActive
        view?.performHapticFeedback()
        view?.updateStatusHeader(isBroadcasting)
        model.setEmergencyOverride(isBroadcasting)
        view?.updateDistanceMetric(-1f)
        if (isBroadcasting) view?.requestLocationPermissions()
    }

    override fun onLocationUpdated(lat: Double, lon: Double) {
        if (isBroadcasting) view?.updateDistanceMetric(model.calculateDistanceToIntersection(lat, lon))
    }

    override fun onConnectionStateChanged(isConnected: Boolean) {
        view?.updateConnectionStatus(isConnected)
    }

    fun stopManualEmergency() {
        if (!isBroadcasting) return
        manualEmergencyActive = false
        model.setEmergencyOverride(false)
        view?.updateStatusHeader(false)
    }

    private companion object {
        var manualEmergencyActive = false
    }
}
