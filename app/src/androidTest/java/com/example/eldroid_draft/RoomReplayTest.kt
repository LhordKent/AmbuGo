package com.example.eldroid_draft

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.RoomSession
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Inject only at the scan callback. No test input path exists in the installed app. */
class RoomReplayTest {
    @Volatile private var strength: Int? = -80
    @Volatile private var status = ""
    @Volatile private var ended = ""
    @Volatile private var requests = 0
    @Volatile private var gpsStarts = 0
    private val handler = Handler(Looper.getMainLooper())

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    @Test fun replay() {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("roomReplay")
        assumeTrue(mode == "local" || mode == "usb" || mode == "live")
        val host = if (mode == "usb") "127.0.0.1" else "10.0.2.2"
        val live = mode == "live"
        val test = InstrumentationRegistry.getInstrumentation()
        val context = object : ContextWrapper(test.targetContext) {
            // Do not transmit GPS to the real board during replay.
            override fun startForegroundService(service: Intent): ComponentName? {
                check(service.getBooleanExtra("room", false))
                gpsStarts++
                return service.component
            }
            override fun stopService(service: Intent) = true
        }
        val original = FirebaseApp.getInstance()
        val options = original.options
        if (!live) {
            original.delete()
            FirebaseApp.initializeApp(context, FirebaseOptions.Builder(options)
                .setApplicationId("1:1234567890:android:abcd1234abcd1234")
                .setProjectId("demo-ambugo-tests")
                .setDatabaseUrl("http://$host:9000?ns=demo-ambugo-tests-default-rtdb")
                .build())
        }
        val auth = FirebaseAuth.getInstance()
        if (!live) auth.useEmulator(host, 9099)
        // Instrumentation may terminate before a previous test's sign-out reaches disk.
        if (auth.currentUser?.email?.matches(Regex("room-[0-9]+@example[.]test")) == true) auth.signOut()
        assertNull("Sign out before testing", auth.currentUser)
        val db = FirebaseDatabase.getInstance()
        val node = db.getReference("devices/esp32_01")
        fun <T> wait(task: Task<T>): T = Tasks.await(task, 15, TimeUnit.SECONDS)
        fun read() = wait(node.get())
        fun until(label: String, timeout: Long = 12000, check: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + timeout
            while (SystemClock.elapsedRealtime() < end) {
                if (check()) {
                    android.util.Log.i("RoomReplay", "PASS $label")
                    return
                }
                SystemClock.sleep(150)
            }
            fail("$label failed. Status=$status end=$ended requests=$requests")
        }
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val beacon = adapter.getRemoteDevice("02:00:00:00:00:01")
        lateinit var room: RoomSession
        var ownsRun = false
        val feed = object : Runnable {
            override fun run() {
                if (ended.isNotEmpty()) return
                strength?.let {
                    room.onScanResult(1, ScanResult(beacon, null, it, SystemClock.elapsedRealtimeNanos()))
                }
                handler.postDelayed(this, 180)
            }
        }
        fun start(initialStrength: Int = -80) {
            test.runOnMainSync {
                handler.removeCallbacks(feed)
                strength = initialStrength
                ended = ""
                status = ""
                room = RoomSession(context, { status = it }, { requests++ }, { ended = it })
                room.start()
                adapter.bluetoothLeScanner.stopScan(room)
                handler.post(feed)
            }
        }
        fun cleared(): Boolean {
            val data = read()
            return data.child("command").value == "OFF" && data.child("emergencyActive").value == false &&
                !data.child("vehicle/latitude").exists() && !data.child("vehicle/longitude").exists() &&
                data.child("vehicle/active").value == false && !data.child("vehicle/source").exists() &&
                data.child("trafficSignal").value.toString().startsWith("RED") &&
                data.child("actualLedState").value == false
        }
        val user = requireNotNull(wait(auth.createUserWithEmailAndPassword(
            "room-${System.currentTimeMillis()}@example.test", UUID.randomUUID().toString() + "A1!")).user)
        try {
            if (!live) wait(node.setValue(mapOf("command" to "OFF", "emergencyActive" to false,
                "trafficSignal" to "RED - NORMAL TRAFFIC", "lastUpdate" to ServerValue.TIMESTAMP,
                "status" to "online", "actualLedState" to false)))
            val initial = read()
            assertNotEquals("ON", initial.child("command").value)
            assertNotEquals(true, initial.child("vehicle/active").value)
            assertTrue(initial.child("trafficSignal").value.toString().startsWith("RED"))
            until("fresh controller heartbeat", 60000) {
                System.currentTimeMillis() - (read().child("lastUpdate").value as? Long ?: 0) in 0..20000
            }
            ownsRun = true
            start(-88)
            until("first weak beacon requests priority") {
                val data = read()
                data.child("command").value == "ON" && data.child("emergencyActive").value == true &&
                    data.child("vehicle/source").value == "room" && !data.child("distance").exists()
            }
            if (live) {
                until("physical yellow") { read().child("trafficSignal").value.toString().startsWith("YELLOW") }
                until("physical green", 25000) {
                    val data = read()
                    data.child("actualLedState").value == true &&
                        data.child("trafficSignal").value.toString().startsWith("GREEN")
                }
            }
            strength = -70
            SystemClock.sleep(2000)
            strength = -82
            SystemClock.sleep(1100)
            assertEquals("ON", read().child("command").value)
            until("departure cleared priority and returned red", 25000) { ended.startsWith("Out of range.") && cleared() }
            assertEquals(1, requests)
            assertEquals(1, gpsStarts)
            if (!live) {
                start(-62)
                until("already close at startup", 2900) { read().child("command").value == "ON" }
                strength = null
                until("beacon loss clears priority") { ended.startsWith("Bluetooth signal lost") && cleared() }
                wait(node.child("lastUpdate").setValue(System.currentTimeMillis() - 90000))
                start(-50)
                until("stale controller rejected") { ended == "Check your connection and wait for a red signal." && cleared() }
                assertEquals(2, requests)
            }
        } finally {
            handler.removeCallbacks(feed)
            if (ownsRun) test.runOnMainSync { room.stop("test cleanup") }
            try {
                if (ownsRun) wait(node.updateChildren(mapOf("command" to "OFF", "emergencyActive" to false)))
            } finally {
                wait(user.delete())
                auth.signOut()
                SystemClock.sleep(500)
                if (!live) {
                    db.goOffline()
                    FirebaseApp.getInstance().delete()
                    FirebaseApp.initializeApp(context, options)
                }
            }
        }
    }
}
