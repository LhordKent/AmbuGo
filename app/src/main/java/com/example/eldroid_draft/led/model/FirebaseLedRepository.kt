package com.example.eldroid_draft.led.model

import com.example.eldroid_draft.led.contract.LedControlContract
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

/**
 * Model layer. This is the only class in the feature that knows Firebase paths
 * or performs Firebase Authentication and Realtime Database operations.
 */
class FirebaseLedRepository(
    database: FirebaseDatabase = FirebaseDatabase.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : LedControlContract.Model {

    private val deviceReference: DatabaseReference = database.reference
        .child(DEVICES_PATH)
        .child(DEVICE_ID)
    private var valueListener: ValueEventListener? = null

    override fun observeDevice(listener: LedControlContract.Model.StatusListener) {
        stopObserving()
        valueListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                listener.onDeviceUpdate(
                    LedDeviceUpdate(
                        requestedCommand = snapshot.child(COMMAND_FIELD).getValue(String::class.java)
                            ?.uppercase() ?: UNKNOWN,
                        actualLedState = readLedState(snapshot),
                        status = snapshot.child(STATUS_FIELD).getValue(String::class.java)
                            ?.uppercase() ?: UNAVAILABLE
                    )
                )
            }

            override fun onCancelled(error: DatabaseError) = listener.onError(error.message)
        }
        deviceReference.addValueEventListener(requireNotNull(valueListener))
    }

    override fun stopObserving() {
        valueListener?.let(deviceReference::removeEventListener)
        valueListener = null
    }

    override fun setRequestedCommand(command: String, onComplete: (Result<Unit>) -> Unit) {
        if (auth.currentUser == null) {
            onComplete(Result.failure(IllegalStateException("Sign in is required to control the LED.")))
            return
        }
        deviceReference.updateChildren(
            mapOf(COMMAND_FIELD to command, "emergencyActive" to (command == "ON"))
        )
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { error -> onComplete(Result.failure(error)) }
    }

    private fun readLedState(snapshot: DataSnapshot): String {
        return when (val value = snapshot.child(ACTUAL_STATE_FIELD).value) {
            is Boolean -> if (value) "ON" else "OFF"
            is String -> value.uppercase()
            else -> UNKNOWN
        }
    }

    companion object {
        // Must match esp32/AmbuGo_Traffic_Node/AmbuGo_Traffic_Node.ino.
        const val DEVICES_PATH = "devices"
        const val DEVICE_ID = "esp32_01"
        const val COMMAND_FIELD = "command"
        const val ACTUAL_STATE_FIELD = "actualLedState"
        const val STATUS_FIELD = "status"
        const val UNKNOWN = "UNKNOWN"
        const val UNAVAILABLE = "UNAVAILABLE"
    }
}
