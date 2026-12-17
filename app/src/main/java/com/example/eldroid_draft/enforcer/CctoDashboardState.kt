package com.example.eldroid_draft.enforcer

/**
 * The single read-model rendered by the CCTO screen. Every field comes from
 * /devices/esp32_01, so operators, the driver app, and the ESP32 share one
 * source of truth in Firebase.
 */
data class CctoDashboardState(
    val emergencyActive: Boolean,
    val distanceMeters: Double?,
    val trafficSignal: String,
    val deviceOnline: Boolean,
    val latitude: Double?,
    val longitude: Double?,
    val trackingSource: String?,
    val vehicleActive: Boolean,
    val demoStage: String?
)
