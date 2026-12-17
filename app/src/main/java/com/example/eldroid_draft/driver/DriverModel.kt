package com.example.eldroid_draft.driver

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlin.math.*

class DriverModel(
    private val database: FirebaseDatabase = FirebaseDatabase.getInstance()
) : DriverContract.Model {

    // Demo intersection. Replace these with the real controlled intersection's
    // latitude/longitude before using live distance as an operational value.
    private val INTERSECTION_LAT = 14.5995
    private val INTERSECTION_LON = 120.9842

    private val deviceRef = database.reference.child("devices").child("esp32_01")
    private var statusListener: ValueEventListener? = null

    override fun calculateDistanceToIntersection(lat: Double, lon: Double): Float {
        return haversineDistance(lat, lon, INTERSECTION_LAT, INTERSECTION_LON)
    }

    override fun setEmergencyOverride(enabled: Boolean) {
        val updates = HashMap<String, Any?>()
        updates["command"] = if (enabled) "ON" else "OFF"
        updates["emergencyActive"] = enabled
        if (enabled) {
            updates["vehicle/demoStage"] = null
            updates["vehicle/source"] = null
        } else {
            updates["distance"] = null
            updates["vehicle/distanceMeters"] = null
            updates["vehicle/latitude"] = null
            updates["vehicle/longitude"] = null
            updates["vehicle/active"] = false
            updates["vehicle/updatedAt"] = com.google.firebase.database.ServerValue.TIMESTAMP
        }

        deviceRef.updateChildren(updates)
    }

    override fun observeDeviceStatus(onUpdate: (trafficSignal: String, isOnline: Boolean) -> Unit) {
        stopObserving()
        statusListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val signal = snapshot.child("trafficSignal").getValue(String::class.java)
                    ?: "Waiting for signal status"
                val status = snapshot.child("status").getValue(String::class.java)?.lowercase()
                val lastUpdate = snapshot.child("lastUpdate").getValue(Long::class.java)
                val isOnline = status == "online" && lastUpdate != null &&
                    System.currentTimeMillis() - lastUpdate < 45_000L
                onUpdate(signal, isOnline)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        deviceRef.addValueEventListener(requireNotNull(statusListener))
    }

    override fun stopObserving() {
        statusListener?.let {
            deviceRef.removeEventListener(it)
            statusListener = null
        }
    }

    private fun haversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val R = 6371e3 // Earth radius in meters
        val phi1 = lat1 * Math.PI / 180
        val phi2 = lat2 * Math.PI / 180
        val deltaPhi = (lat2 - lat1) * Math.PI / 180
        val deltaLambda = (lon2 - lon1) * Math.PI / 180

        val a = sin(deltaPhi / 2) * sin(deltaPhi / 2) +
                cos(phi1) * cos(phi2) *
                sin(deltaLambda / 2) * sin(deltaLambda / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))

        return (R * c).toFloat()
    }
}
