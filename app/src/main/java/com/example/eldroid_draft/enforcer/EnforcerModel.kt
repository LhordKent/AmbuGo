package com.example.eldroid_draft.enforcer

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener

class EnforcerModel(
    private val database: FirebaseDatabase = FirebaseDatabase.getInstance()
) : EnforcerContract.Model {

    private val deviceRef = database.reference.child("devices").child("esp32_01")
    private var listener: ValueEventListener? = null

    override fun startListening(listener: EnforcerContract.Model.OnEmergencyListener) {
        stopListening()
        this.listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val command = snapshot.child("command").getValue(String::class.java)
                val vehicle = snapshot.child("vehicle")
                val distanceValue = vehicle.child("distanceMeters").asDouble()
                    ?: snapshot.child("distance").asDouble()
                val lastUpdate = snapshot.child("lastUpdate").asLong()
                val status = snapshot.child("status").getValue(String::class.java)?.lowercase()
                val isOnline = status == "online" && lastUpdate != null &&
                    System.currentTimeMillis() - lastUpdate < DEVICE_STALE_AFTER_MS
                val trafficSignal = snapshot.child("trafficSignal").getValue(String::class.java)
                    ?: "Waiting for signal status"

                listener.onDashboardUpdated(
                    CctoDashboardState(
                        emergencyActive = snapshot.child("emergencyActive").getValue(Boolean::class.java) == true || command == "ON",
                        distanceMeters = distanceValue,
                        trafficSignal = trafficSignal,
                        deviceOnline = isOnline,
                        latitude = vehicle.child("latitude").asDouble(),
                        longitude = vehicle.child("longitude").asDouble(),
                        trackingSource = vehicle.child("source").getValue(String::class.java),
                        vehicleActive = vehicle.child("active").getValue(Boolean::class.java) == true,
                        demoStage = vehicle.child("demoStage").getValue(String::class.java)
                    )
                )
            }

            override fun onCancelled(error: DatabaseError) {
                listener.onError(error.message)
            }
        }
        deviceRef.addValueEventListener(requireNotNull(this.listener))
    }

    override fun stopListening() {
        listener?.let {
            deviceRef.removeEventListener(it)
            listener = null
        }
    }

    override fun triggerOverride(callback: (Boolean) -> Unit) {
        val updates = hashMapOf<String, Any>(
            "command" to "ON",
            "emergencyActive" to true,
            "requestedBy" to "ccto",
            "requestedAt" to ServerValue.TIMESTAMP
        )
        deviceRef.updateChildren(updates)
            .addOnSuccessListener {
                callback(true)
            }
            .addOnFailureListener {
                callback(false)
            }
    }

    private fun DataSnapshot.asDouble(): Double? {
        return getValue(Double::class.java) ?: getValue(Long::class.java)?.toDouble()
    }

    private fun DataSnapshot.asLong(): Long? {
        return getValue(Long::class.java) ?: getValue(Double::class.java)?.toLong()
    }

    private companion object {
        const val DEVICE_STALE_AFTER_MS = 45_000L
    }
}
