package com.example.eldroid_draft.driver

/** One approach per scan. RSSI is a signal strength, never converted to meters. */
internal class RoomProximity {
    private companion object {
        // TECNO / ESP32 tuning. A strong starting signal may never rise another 5 dB.
        const val STRONG_DBM = -77
        const val RELEASE_DBM = -79
    }
    enum class Phase { CALIBRATING, FAR, NEAR, LEFT }
    var phase = Phase.CALIBRATING
        private set
    var signal = 0
        private set
    var baseline = 0
        private set
    private val samples = mutableListOf<Int>()
    private var started = -1L
    private var departureSince = -1L
    private var previous = -1L
    private var releaseThreshold = RELEASE_DBM

    fun sample(rssi: Int, now: Long): Phase {
        if (rssi !in -120..-1 || phase == Phase.LEFT) return phase
        if (previous < 0 || now - previous > 1500) {
            started = now
            samples.clear()
            departureSince = -1
        }
        previous = now
        samples.add(rssi)
        if (samples.size > 7) samples.removeAt(0)
        signal = samples.sorted()[samples.size / 2]
        if (samples.size < 5) return phase
        if (phase == Phase.CALIBRATING || phase == Phase.FAR) {
            val relative = phase == Phase.FAR && baseline + 5 <= STRONG_DBM
            val threshold = if (relative) baseline + 5 else STRONG_DBM
            if (rssi >= threshold && samples.takeLast(5).count { it >= threshold } >= 4) {
                releaseThreshold = if (relative) baseline + 3 else RELEASE_DBM
                phase = Phase.NEAR
                return phase
            }
        }
        if (phase == Phase.CALIBRATING) {
            if (now - started >= 3000) {
                baseline = signal
                phase = Phase.FAR
                samples.clear()
            }
            return phase
        }
        if (phase == Phase.FAR) return phase
        if (signal > releaseThreshold) departureSince = -1
        else if (departureSince < 0) departureSince = now
        else if (now - departureSince >= 2500L) phase = Phase.LEFT
        return phase
    }
}
