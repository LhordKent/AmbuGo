package com.example.eldroid_draft

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.example.eldroid_draft.driver.RoomSession
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class RealPhoneGpsTest {
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun checkRoom(dashboard: ActivityScenario<DriverActivity>, node: com.google.firebase.database.DatabaseReference) {
        val handler = Handler(Looper.getMainLooper())
        fun until(label: String, check: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 20000
            do {
                if (check()) return
                SystemClock.sleep(150)
            } while (SystemClock.elapsedRealtime() < deadline)
            error(label)
        }
        Tasks.await(node.updateChildren(mapOf("status" to "online", "lastUpdate" to ServerValue.TIMESTAMP,
            "trafficSignal" to "RED - NORMAL TRAFFIC", "actualLedState" to false)), 6, TimeUnit.SECONDS)
        dashboard.onActivity {
            it.findViewById<View>(R.id.btnRoom).performClick()
            assertTrue(!it.findViewById<View>(R.id.cvEmergencyToggle).isEnabled)
            assertTrue(!it.findViewById<View>(R.id.btnSimulateApproach).isEnabled)
        }
        until("No priority from real beacon") {
            var detected = false
            dashboard.onActivity {
                detected = it.findViewById<TextView>(R.id.tvRoom).text.startsWith("Priority requested.")
            }
            detected
        }
        // Keep the detected beacon alive while waiting for GPS.
        try {
            dashboard.onActivity { activity ->
                val field = DriverActivity::class.java.getDeclaredField("room").apply { isAccessible = true }
                val session = field.get(activity) as RoomSession
                val adapter = activity.getSystemService(BluetoothManager::class.java).adapter
                adapter.bluetoothLeScanner.stopScan(session)
                val beacon = adapter.getRemoteDevice("02:00:00:00:00:01")
                handler.post(object : Runnable {
                    override fun run() {
                        session.onScanResult(1, ScanResult(beacon, null, -25, SystemClock.elapsedRealtimeNanos()))
                        handler.postDelayed(this, 200)
                    }
                })
            }
            until("Room priority and GPS were not published together") {
                val data = Tasks.await(node.get(), 5, TimeUnit.SECONDS)
                data.child("command").value == "ON" && data.child("vehicle/source").value == "room" &&
                    data.child("vehicle/latitude").exists() && data.child("vehicle/longitude").exists() &&
                    !data.child("distance").exists() && !data.child("vehicle/distanceMeters").exists()
            }
            dashboard.onActivity { it.finish() }
            until("Leaving dashboard did not clear room priority") {
                val data = Tasks.await(node.get(), 5, TimeUnit.SECONDS)
                data.child("command").value == "OFF" && data.child("emergencyActive").value == false &&
                    !data.child("vehicle/latitude").exists() && !data.child("vehicle/longitude").exists()
            }
        } finally {
            handler.removeCallbacksAndMessages(null)
        }
    }
    @Test
    fun locationServicePublishesPhoneLocationAndClearsItOnStop() {
        val arguments = InstrumentationRegistry.getArguments()
        val authPort = arguments.getString("ambugoLocalAuthPort")?.toIntOrNull()
        val databasePort = arguments.getString("ambugoLocalDatabasePort")?.toIntOrNull()
        assumeTrue(
            "Requires a physical phone with USB port forwarding to local Firebase.",
            arguments.getString("ambugoRealGps") == "true" && authPort != null && databasePort != null
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val original = FirebaseApp.getInstance()
        val originalOptions = original.options
        val options = FirebaseOptions.Builder(originalOptions)
            .setApplicationId("1:1234567890:android:abac1234567890")
            .setProjectId("demo-ambugo-tests")
            .setDatabaseUrl("http://127.0.0.1:$databasePort?ns=demo-ambugo-tests-real-gps")
            .build()
        original.delete()
        val app = FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app).apply { useEmulator("127.0.0.1", requireNotNull(authPort)) }
        val database = FirebaseDatabase.getInstance(app)
        val node = database.getReference("devices/esp32_01")
        try {
            Tasks.await(auth.createUserWithEmailAndPassword(
                "gps-${System.currentTimeMillis()}@example.test", "LocalGpsAudit123!"
            ), 15, TimeUnit.SECONDS)
            Tasks.await(node.child("command").setValue("OFF"), 6, TimeUnit.SECONDS)
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
            ActivityScenario.launch(DriverActivity::class.java).use { dashboard ->
                dashboard.onActivity { it.findViewById<View>(R.id.cvEmergencyToggle).performClick() }
                assertEquals("ON", Tasks.await(node.child("command").get(), 6, TimeUnit.SECONDS).value)
                val deadline = SystemClock.elapsedRealtime() + 75_000
                var validFix = false
                while (!validFix && SystemClock.elapsedRealtime() < deadline) {
                    val tracked = Tasks.await(node.child("vehicle").get(), 6, TimeUnit.SECONDS)
                    val latitude = tracked.child("latitude").getValue(Double::class.java)
                    val longitude = tracked.child("longitude").getValue(Double::class.java)
                    validFix = tracked.child("source").value == "gps" &&
                        tracked.child("active").value == true &&
                        (tracked.child("distanceMeters").value as? Number)?.toDouble()?.isFinite() == true &&
                        latitude != null && latitude in -90.0..90.0 &&
                        longitude != null && longitude in -180.0..180.0
                    if (!validFix) SystemClock.sleep(750)
                }
                assertTrue("No real phone location reached the isolated database", validFix)
                dashboard.onActivity {
                    assertTrue(it.findViewById<TextView>(R.id.tvCoordinates).text.startsWith("GPS:"))
                    it.findViewById<View>(R.id.cvEmergencyToggle).performClick()
                }
                val stopped = Tasks.await(node.get(), 8, TimeUnit.SECONDS)
                assertEquals("OFF", stopped.child("command").value)
                assertEquals(false, stopped.child("vehicle/active").value)
                assertTrue("Coordinates remained after stopping", !stopped.child("vehicle/latitude").exists() &&
                    !stopped.child("vehicle/longitude").exists())
                if (arguments.getString("roomGps") == "true") checkRoom(dashboard, node)
            }
        } finally {
            try {
                if (auth.currentUser != null) Tasks.await(node.removeValue(), 6, TimeUnit.SECONDS)
            } finally {
                auth.signOut()
                database.goOffline()
                app.delete()
                FirebaseApp.initializeApp(context, originalOptions)
            }
        }
    }
}
