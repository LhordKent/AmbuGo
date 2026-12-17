package com.example.eldroid_draft.driver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class DemoPhase(val label: String) {
    READY("Ready to request intersection priority."),
    CHECKING("Checking connection and signal status…"),
    APPROACHING("Timed approach started"),
    WAITING("Waiting for green"),
    CROSSING("Green confirmed"),
    RESETTING("Waiting for red"),
    COMPLETE("Approach complete"),
    STOPPED("Approach stopped"),
    UNAVAILABLE("Connect the signal controller and confirm red before starting."),
    GREEN_TIMEOUT("Green was not confirmed. The signal has returned to red."),
    RESET_FAILED("Reset not confirmed. Reconnect the signal controller and retry.")
}

internal data class DemoState(
    val phase: DemoPhase = DemoPhase.READY,
    val distance: Int? = null,
    val passed: Boolean = false
) {
    val canStop get() = phase in listOf(
        DemoPhase.CHECKING, DemoPhase.APPROACHING, DemoPhase.WAITING, DemoPhase.CROSSING
    )
    val blocksManual get() = canStop || phase == DemoPhase.RESETTING || phase == DemoPhase.RESET_FAILED
    val status get() = if (passed && phase == DemoPhase.RESETTING) "Waiting for red." else phase.label
}

class TabletopDemoService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val database by lazy { FirebaseDatabase.getInstance() }
    private val device by lazy { database.getReference("devices/esp32_01") }
    private val connection by lazy { database.getReference(".info/connected") }
    private val disconnect by lazy { device.onDisconnect() }
    private var connected = false
    private var snapshot: DataSnapshot? = null
    private var arming = false
    private var clearCommitted = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var resultAfterReset = DemoPhase.STOPPED
    private var finishing = false
    private var terminalPhase: DemoPhase? = null
    private val current get() = state.value

    private val connectionListener = watch { value ->
        connected = value.getValue(Boolean::class.java) == true
        if (connected) {
            checkReady()
            checkSignal()
        } else if (current.canStop && current.phase != DemoPhase.CHECKING) {
            reset(DemoPhase.STOPPED)
        }
    }
    private val deviceListener = watch { value ->
        snapshot = value
        checkReady()
        checkSignal()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_RETRY -> if (!current.canStop && !finishing && current.phase != DemoPhase.RESETTING) {
                val retry = intent.action == ACTION_RETRY
                publish(if (retry) DemoPhase.RESETTING else DemoPhase.CHECKING)
                promote()
                wakeLock = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AmbuGo:TimedApproach")
                    .apply { acquire(45_000L) }
                connection.addValueEventListener(connectionListener)
                device.addValueEventListener(deviceListener)
                if (retry) reset(retryResult) else later(10_000L) { finish(DemoPhase.UNAVAILABLE) }
            }
            ACTION_STOP -> if (!finishing) {
                when (current.phase) {
                    DemoPhase.CHECKING -> finish(DemoPhase.STOPPED)
                    DemoPhase.APPROACHING, DemoPhase.WAITING, DemoPhase.CROSSING -> reset(DemoPhase.STOPPED)
                    DemoPhase.RESETTING -> Unit
                    else -> stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun checkReady() {
        if (current.phase != DemoPhase.CHECKING || !connected || arming) return
        val data = snapshot ?: return
        val command = data.child("command").getValue(String::class.java)
        val simulation = data.child("vehicle/source").getValue(String::class.java) == "simulation"
        if (simulation && (command == "ON" || data.signal() != Signal.RED)) {
            if (resetHeartbeatBaseline == null) resetHeartbeatBaseline = data.heartbeat()
            finish(DemoPhase.RESET_FAILED)
            return
        }
        if (!data.isOnline() || data.signal() != Signal.RED || command == "ON") return
        arming = true
        disconnect.updateChildren(clearFields("stopped")).addOnCompleteListener { task ->
            if (current.phase != DemoPhase.CHECKING || finishing) return@addOnCompleteListener
            val latest = snapshot
            if (!task.isSuccessful || !connected || latest?.isOnline() != true ||
                latest.signal() != Signal.RED || latest.child("command").getValue(String::class.java) == "ON"
            ) {
                finish(DemoPhase.UNAVAILABLE)
                return@addOnCompleteListener
            }
            handler.removeCallbacksAndMessages(null)
            approaching()
        }
    }

    private fun approaching() {
        publishDistance(DemoPhase.APPROACHING, 500)
        later(2_000L) { publishDistance(DemoPhase.APPROACHING, 380) }
        later(4_000L) {
            resetHeartbeatBaseline = snapshot?.heartbeat()
            publishDistance(DemoPhase.WAITING, 250)
            device.updateChildren(
                mapOf("command" to "ON", "emergencyActive" to true)
            ).addOnFailureListener {
                if (current.phase == DemoPhase.WAITING && !finishing) reset(DemoPhase.GREEN_TIMEOUT)
            }
            later(10_000L) { reset(DemoPhase.GREEN_TIMEOUT) }
        }
    }

    private fun checkSignal() {
        val data = snapshot ?: return
        if (!connected || finishing || !data.isOnline()) return
        when (current.phase) {
            DemoPhase.WAITING -> if (data.signal() == Signal.GREEN && data.child("actualLedState").value == true) {
                handler.removeCallbacksAndMessages(null)
                publishDistance(DemoPhase.CROSSING, 120)
                later(4_000L) { publishDistance(DemoPhase.CROSSING, 30) }
                later(8_000L) { reset(DemoPhase.COMPLETE, passed = true) }
            }
            DemoPhase.RESETTING -> {
                // After sending ON, a cached pre-demo red is not an acknowledgement.
                val confirmed = isDemoResetConfirmed(
                    clearCommitted, data.signal() == Signal.RED, data.heartbeat(), resetHeartbeatBaseline,
                    data.child("actualLedState").value as? Boolean
                )
                if (confirmed) {
                    resetHeartbeatBaseline = null
                    val stage = resultAfterReset.name.lowercase()
                    device.updateChildren(mapOf("vehicle/demoStage" to stage))
                    finish(resultAfterReset)
                }
            }
            else -> Unit
        }
    }

    private fun publishDistance(phase: DemoPhase, distance: Int) {
        publish(phase, distance)
        device.updateChildren(
            mapOf<String, Any?>(
                "distance" to distance,
                "vehicle/distanceMeters" to distance,
                "vehicle/latitude" to null,
                "vehicle/longitude" to null,
                "vehicle/source" to "simulation",
                "vehicle/active" to true,
                "vehicle/demoStage" to phase.name.lowercase(),
                "vehicle/updatedAt" to ServerValue.TIMESTAMP
            )
        ).addOnFailureListener {
            if (current.canStop && !finishing) reset(DemoPhase.STOPPED)
        }
    }

    private fun reset(result: DemoPhase, passed: Boolean = false) {
        handler.removeCallbacksAndMessages(null)
        // The board writes color, green output and timestamp separately. Ignore a
        // heartbeat from the previous green phase when red first arrives.
        if (resetHeartbeatBaseline != null && current.phase != DemoPhase.RESETTING) {
            resetHeartbeatBaseline = snapshot?.heartbeat() ?: resetHeartbeatBaseline
        }
        clearCommitted = false
        resultAfterReset = result
        retryResult = result
        publish(DemoPhase.RESETTING, passed = passed)
        device.updateChildren(clearFields(if (passed) "passed" else "resetting"))
            .addOnCompleteListener {
                if (!finishing && current.phase == DemoPhase.RESETTING) {
                    clearCommitted = it.isSuccessful
                    checkSignal()
                }
            }
        later(10_000L) {
            device.updateChildren(mapOf("vehicle/demoStage" to "reset_failed"))
            finish(DemoPhase.RESET_FAILED)
        }
    }

    private fun clearFields(stage: String): Map<String, Any?> = mapOf(
        "command" to "OFF",
        "emergencyActive" to false,
        "distance" to null,
        "vehicle/distanceMeters" to null,
        "vehicle/active" to false,
        "vehicle/source" to "simulation",
        "vehicle/demoStage" to stage,
        "vehicle/updatedAt" to ServerValue.TIMESTAMP
    )

    private fun watch(onData: (DataSnapshot) -> Unit) = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            if (!finishing) onData(snapshot)
        }

        override fun onCancelled(error: DatabaseError) {
            if (finishing) return
            when (current.phase) {
                DemoPhase.CHECKING -> finish(DemoPhase.UNAVAILABLE)
                DemoPhase.RESETTING -> Unit
                else -> if (current.canStop) reset(DemoPhase.STOPPED)
            }
        }
    }

    private fun later(delayMs: Long, action: () -> Unit) {
        handler.postDelayed({ if (!finishing) action() }, delayMs)
    }

    private fun publish(phase: DemoPhase, distance: Int? = null, passed: Boolean = false) {
        mutableState.value = DemoState(phase, distance, passed)
    }

    private fun finish(phase: DemoPhase) {
        finishing = true
        handler.removeCallbacksAndMessages(null)
        if (phase != DemoPhase.RESET_FAILED) disconnect.cancel()
        terminalPhase = phase
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promote() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Intersection priority", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, DriverActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TabletopDemoService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("AmbuGo intersection priority")
            .setContentText("Timed approach in progress")
            .setContentIntent(open)
            .addAction(0, "Stop Approach", stop)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onTimeout(startId: Int) {
        device.updateChildren(clearFields("reset_failed"))
        finish(DemoPhase.RESET_FAILED)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        connection.removeEventListener(connectionListener)
        device.removeEventListener(deviceListener)
        if (!finishing && current.blocksManual) {
            device.updateChildren(clearFields("reset_failed"))
            publish(DemoPhase.RESET_FAILED)
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        terminalPhase?.let { publish(it) }
        super.onDestroy()
    }

    private fun DataSnapshot.heartbeat() = child("lastUpdate").getValue(Long::class.java)

    private fun DataSnapshot.isOnline(): Boolean {
        val timestamp = heartbeat() ?: return false
        return child("status").getValue(String::class.java) == "online" &&
            System.currentTimeMillis() - timestamp < 45_000L
    }

    private fun DataSnapshot.signal(): Signal? {
        val name = child("trafficSignal").getValue(String::class.java)?.substringBefore(' ')
        return Signal.entries.firstOrNull { it.name == name }
    }

    private enum class Signal { RED, YELLOW, GREEN }

    companion object {
        const val ACTION_START = "com.example.eldroid_draft.demo.START"
        const val ACTION_STOP = "com.example.eldroid_draft.demo.STOP"
        const val ACTION_RETRY = "com.example.eldroid_draft.demo.RETRY"
        private const val CHANNEL = "tabletop_demo"
        private const val NOTIFICATION_ID = 12346
        private val mutableState = MutableStateFlow(DemoState())
        internal val state = mutableState.asStateFlow()
        private var resetHeartbeatBaseline: Long? = null
        private var retryResult = DemoPhase.STOPPED
    }
}

internal fun isDemoResetConfirmed(
    clearCommitted: Boolean,
    reportedRed: Boolean,
    heartbeat: Long?,
    heartbeatBeforeReset: Long?,
    greenOutput: Boolean?
): Boolean = clearCommitted && reportedRed && greenOutput == false &&
    (heartbeatBeforeReset == null || (heartbeat != null && heartbeat > heartbeatBeforeReset))
