package com.example.eldroid_draft.led.model

/** Immutable device data delivered by the model to the presenter. */
data class LedDeviceUpdate(
    val requestedCommand: String,
    val actualLedState: String,
    val status: String
)
