package com.example.eldroid_draft.driver

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import com.google.firebase.database.*

/** Foreground, single-driver demonstration. Permissions are checked by DriverActivity. */
@SuppressLint("MissingPermission")
internal class RoomSession(
    private val context: Context,
    private val display: (String) -> Unit,
    private val onPriority: () -> Unit,
    private val finished: (String) -> Unit
) : ScanCallback() {
    private val db = FirebaseDatabase.getInstance()
    private val device = db.getReference("devices/esp32_01")
    private val connection = db.getReference(".info/connected")
    private val handler = Handler(Looper.getMainLooper())
    private val proximity = RoomProximity()
    private var scanner: BluetoothLeScanner? = null
    private var closed = false
    private var pending = false
    private var requested = false
    private var connected = false
    private var lastSeen = 0L
    private var latest: DataSnapshot? = null
    private val clear = mapOf<String, Any?>(
        "command" to "OFF", "emergencyActive" to false,
        "vehicle/active" to false, "vehicle/source" to null,
        "vehicle/latitude" to null, "vehicle/longitude" to null,
        "vehicle/distanceMeters" to null, "distance" to null,
        "vehicle/updatedAt" to ServerValue.TIMESTAMP
    )

    private val listener = object : ValueEventListener {
        override fun onDataChange(data: DataSnapshot) {
            if (closed) return
            if (data.ref == connection) {
                val online = data.value == true
                if (connected && !online) stop("Connection lost. Check the signal.")
                connected = online
            } else {
                latest = data
                if (!requested && data.child("command").value == "ON") stop("Priority already in use.")
                if (requested && data.child("command").value == "OFF") stop("Priority cleared.")
            }
            requestIfReady()
        }
        override fun onCancelled(error: DatabaseError) = stop("Cannot read the controller.")
    }

    fun start() {
        if (!context.getSystemService(LocationManager::class.java).isLocationEnabled) {
            return stop("Turn on phone location and try again.")
        }
        try {
            val ble = context.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner
                ?: return stop("Enable Bluetooth on a phone with BLE support.")
            scanner = ble
            val id = ParcelUuid.fromString("4eec9001-46d5-48ae-b631-30b999df3101")
            ble.startScan(listOf(ScanFilter.Builder().setServiceUuid(id).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), this)
        } catch (e: RuntimeException) {
            return stop("Cannot scan. Check Bluetooth and permissions.")
        }
        connection.addValueEventListener(listener)
        device.addValueEventListener(listener)
        display("Searching for the intersection beacon.")
        handler.postDelayed({ if (lastSeen == 0L) stop("No beacon detected. Check Bluetooth and controller power.") }, 15000)
        handler.postDelayed({ stop("Proximity tracking timed out.") }, 180000)
        handler.postDelayed(::checkHealth, 1000)
    }

    private fun checkHealth() {
        if (closed) return
        if (lastSeen != 0L && SystemClock.elapsedRealtime() - lastSeen > 6000) {
            return stop("Bluetooth signal lost.")
        }
        if (requested && !boardOnline()) return stop("Controller offline.")
        handler.postDelayed(::checkHealth, 1000)
    }

    private fun boardOnline(): Boolean {
        val data = latest ?: return false
        val timestamp = data.child("lastUpdate").getValue(Long::class.java) ?: return false
        return connected && data.child("status").value == "online" &&
            System.currentTimeMillis() - timestamp < 45000
    }

    override fun onScanFailed(errorCode: Int) = stop("Scan failed ($errorCode). Retry in 30 seconds.")

    override fun onScanResult(callbackType: Int, result: ScanResult) {
        if (closed || result.rssi !in -120..-1) return
        val now = result.timestampNanos / 1000000
        if (now <= lastSeen || SystemClock.elapsedRealtime() - now > 1500) return
        lastSeen = now
        val phase = proximity.sample(result.rssi, now)
        if (Log.isLoggable("AmbuGoBLE", Log.DEBUG)) {
            Log.d("AmbuGoBLE", "rssi=${result.rssi} median=${proximity.signal} phase=$phase")
        }
        // The UUID-filtered beacon starts priority. Use signal trends only for departure.
        if (phase == RoomProximity.Phase.LEFT) return stop("Out of range. Tracking ended.")
        requestIfReady()
        if (!closed) display(if (requested) "Priority requested. Check the signal." else "Checking controller")
    }

    private fun requestIfReady() {
        if (closed || pending || !connected || latest == null || lastSeen == 0L) return
        if (SystemClock.elapsedRealtime() - lastSeen !in 0L..1500L) return
        requestPriority()
    }

    private fun ready() = boardOnline() && latest?.child("command")?.value != "ON" &&
        latest?.child("trafficSignal")?.value?.toString()?.startsWith("RED") == true

    private fun requestPriority() {
        if (!ready()) return stop("Check your connection and wait for a red signal.")
        pending = true
        device.onDisconnect().updateChildren(clear).addOnCompleteListener { task ->
            if (closed) return@addOnCompleteListener
            if (!task.isSuccessful || !ready()) return@addOnCompleteListener stop("Controller unavailable.")
            requested = true
            display("Priority requested. Check the signal.")
            onPriority()
            val updates = clear + mapOf("command" to "ON", "emergencyActive" to true,
                "vehicle/source" to "room", "vehicle/demoStage" to null)
            device.updateChildren(updates).addOnFailureListener { stop("Priority request failed.") }
            try {
                context.startForegroundService(Intent(context, LocationService::class.java).putExtra("room", true))
            } catch (e: RuntimeException) {
                stop("Cannot start GPS. Check permissions.")
            }
        }
        handler.postDelayed({ stop("Priority time limit reached.") }, 60000)
    }

    fun stop(reason: String) {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        runCatching { scanner?.stopScan(this) }
        connection.removeEventListener(listener)
        device.removeEventListener(listener)
        if (requested) {
            context.stopService(Intent(context, LocationService::class.java))
            device.updateChildren(clear)
        }
        if (pending) device.onDisconnect().cancel()
        finished(if (requested) "$reason Check for red." else reason)
    }
}
