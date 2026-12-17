package com.example.eldroid_draft.driver

import com.example.eldroid_draft.base.BasePresenter
import com.example.eldroid_draft.base.BaseView

interface DriverContract {
    interface View : BaseView<Presenter> {
        fun updateStatusHeader(isBroadcasting: Boolean)
        fun updateDistanceMetric(distance: Float)
        fun updateConnectionStatus(isConnected: Boolean)
        fun updateTrafficSignalStatus(signalState: String)
        fun performHapticFeedback()
        fun requestLocationPermissions()
    }

    interface Presenter : BasePresenter {
        fun toggleEmergencyMode()
        fun onLocationUpdated(lat: Double, lon: Double)
        fun onConnectionStateChanged(isConnected: Boolean)
    }

    interface Model {
        fun calculateDistanceToIntersection(lat: Double, lon: Double): Float
        fun setEmergencyOverride(enabled: Boolean)
        fun observeDeviceStatus(onUpdate: (trafficSignal: String, isOnline: Boolean) -> Unit)
        fun stopObserving()
    }
}
