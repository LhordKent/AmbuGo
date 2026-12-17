package com.example.eldroid_draft

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.example.eldroid_draft.driver.TabletopDemoService
import com.example.eldroid_draft.enforcer.EnforcerActivity
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabletopDemoConnectedTest {
    @Test fun verifiesPriorityCrossingCancellationAndHardwareRecovery() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val port = InstrumentationRegistry.getArguments().getString("ambugoLocalDatabasePort")?.toIntOrNull()
        val authPort = InstrumentationRegistry.getArguments().getString("ambugoLocalAuthPort")?.toIntOrNull()
        assumeTrue("This test requires isolated local Firebase emulators.", port != null && authPort != null)
        val localPort = requireNotNull(port)
        val context = instrumentation.targetContext
        val original = FirebaseApp.getInstance()
        val originalOptions = original.options
        val options = FirebaseOptions.Builder(originalOptions)
            .setProjectId("demo-ambugo-tests")
            .setApplicationId("1:1234567890:android:abcdef1234567890")
            .setDatabaseUrl("http://10.0.2.2:$localPort?ns=demo-ambugo-tests-default-rtdb")
            .build()
        original.delete()
        val app = FirebaseApp.initializeApp(context, options)
        val appDatabase = FirebaseDatabase.getInstance()
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("10.0.2.2", requireNotNull(authPort))
        val hardwareApp = FirebaseApp.initializeApp(context, options, "fake-intersection")
        val hardware = FirebaseDatabase.getInstance(hardwareApp)
        val node = appDatabase.getReference("devices/esp32_01")
        val reported = hardware.getReference("devices/esp32_01")

        fun report(signal: String) {
            Tasks.await(reported.child("trafficSignal").setValue(signal), 5, TimeUnit.SECONDS)
            Tasks.await(reported.child("status").setValue("online"), 5, TimeUnit.SECONDS)
            Tasks.await(reported.child("actualLedState").setValue(signal.startsWith("GREEN")), 5, TimeUnit.SECONDS)
            Tasks.await(reported.child("lastUpdate").setValue(ServerValue.TIMESTAMP), 5, TimeUnit.SECONDS)
        }
        fun read(): DataSnapshot = Tasks.await(node.get(), 4, TimeUnit.SECONDS)
        fun command(value: String) = await("command $value") {
            read().child("command").getValue(String::class.java) == value
        }
        fun distance(value: Int) = await("published distance $value") {
            read().child("vehicle/distanceMeters").getValue(Int::class.java) == value
        }
        val red = "RED - NORMAL TRAFFIC"
        val yellow = "YELLOW - CLEARING INTERSECTION"
        val green = "GREEN - EMERGENCY PRIORITY"

        try {
            val user = Tasks.await(auth.createUserWithEmailAndPassword(
                "enforcer-${System.currentTimeMillis()}@example.test", "local-test-password"
            ), 10, TimeUnit.SECONDS).user
            Tasks.await(appDatabase.getReference("users/${requireNotNull(user).uid}/role")
                .setValue("ENFORCER"), 5, TimeUnit.SECONDS)
            val monitor = instrumentation.addMonitor(EnforcerActivity::class.java.name, null, false)
            try {
                instrumentation.startActivitySync(Intent(context, SignInActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val dashboard = monitor.waitForActivityWithTimeout(8_000L)
                checkNotNull(dashboard) { "Saved enforcer session did not open the enforcer dashboard" }
                instrumentation.runOnMainSync { dashboard.finish() }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
            Tasks.await(node.setValue(mapOf(
                "command" to "OFF",
                "vehicle" to mapOf("latitude" to 1.0, "longitude" to 2.0)
            )), 5, TimeUnit.SECONDS)
            report(red)
            ActivityScenario.launch(DriverActivity::class.java).use { driver ->
                driver.onActivity {
                    it.getPreferences(Context.MODE_PRIVATE).edit()
                        .putBoolean("demo_notification_requested", true).commit()
                }
                fun tap() = driver.onActivity { it.findViewById<Button>(R.id.btnSimulateApproach).performClick() }
                fun status(text: String, timeout: Long = 5_000L) = await(text, timeout) {
                    var actual = ""
                    driver.onActivity { actual = it.findViewById<TextView>(R.id.tvDemoStatus).text.toString() }
                    actual.startsWith(text)
                }

                tap()
                status("Timed approach started")
                driver.onActivity {
                    assertEquals("Start Proximity Tracking", it.findViewById<Button>(R.id.btnRoom).text.toString())
                    assertEquals("Timed approach started", it.findViewById<TextView>(R.id.tvDemoStatus).text.toString())
                }
                distance(500)
                assertEquals("OFF", read().child("command").getValue(String::class.java))
                assertFalse(read().child("vehicle/latitude").exists())
                driver.onActivity { assertFalse(it.findViewById<android.view.View>(R.id.cvEmergencyToggle).isEnabled) }
                driver.recreate()
                distance(380)
                distance(250)
                command("ON")
                report(yellow)
                status("Waiting for green")
                assertEquals(250, read().child("vehicle/distanceMeters").getValue(Int::class.java))
                driver.moveToState(Lifecycle.State.CREATED)
                val crossingStart = SystemClock.elapsedRealtime()
                report(green)
                distance(120)
                distance(30)
                assertEquals("ON", read().child("command").getValue(String::class.java))
                await("automatic clear after the crossing", 8_000L) {
                    read().child("command").getValue(String::class.java) == "OFF"
                }
                assertTrue(SystemClock.elapsedRealtime() - crossingStart >= 8_000L)
                driver.moveToState(Lifecycle.State.RESUMED)
                status("Waiting for red.")
                Tasks.await(reported.child("trafficSignal").setValue(red), 5, TimeUnit.SECONDS)
                SystemClock.sleep(400)
                driver.onActivity {
                    assertTrue(it.findViewById<TextView>(R.id.tvDemoStatus).text.startsWith("Waiting for red."))
                }
                report(red)
                status("Approach complete")
                assertFalse(read().child("vehicle/active").getValue(Boolean::class.java) == true)

                tap()
                command("ON")
                report(yellow)
                status("Waiting for green")
                tap()
                command("OFF")
                report(green)
                status("Waiting for red")
                report(red)
                status("Approach stopped")
                assertEquals("OFF", read().child("command").getValue(String::class.java))

                tap()
                command("ON")
                report(green)
                status("Green confirmed")
                tap()
                command("OFF")
                report(red)
                status("Approach stopped")

                tap()
                command("ON")
                report(yellow)
                await("green timeout clears priority", 14_000L) {
                    read().child("command").getValue(String::class.java) == "OFF"
                }
                status("Reset not confirmed", 13_000L)
                driver.onActivity {
                    assertEquals("Retry Reset", it.findViewById<Button>(R.id.btnSimulateApproach).text.toString())
                }
                tap()
                status("Waiting for red")
                report(red)
                status("Green was not confirmed")
                assertEquals("OFF", read().child("command").getValue(String::class.java))

            }
            report(yellow)
            Tasks.await(node.updateChildren(mapOf(
                "command" to "ON", "emergencyActive" to true, "vehicle/active" to true,
                "vehicle/source" to "simulation", "vehicle/demoStage" to "waiting",
                "vehicle/distanceMeters" to 250
            )), 5, TimeUnit.SECONDS)
            ActivityScenario.launch(EnforcerActivity::class.java).use { ccto ->
                await("CCTO displays reported yellow and disables its override during an approach") {
                    var ready = false
                    ccto.onActivity {
                        ready = it.findViewById<TextView>(R.id.tvTrafficSignal).text.toString().startsWith("YELLOW") &&
                            it.findViewById<TextView>(R.id.tvTrackingSource).text.toString() == "TIMED APPROACH" &&
                            it.findViewById<TextView>(R.id.tvVehicleDistance).text.toString() == "—" &&
                            !it.findViewById<Button>(R.id.btnOverride).isEnabled
                    }
                    ready
                }
                Tasks.await(node.updateChildren(mapOf(
                    "command" to "OFF", "emergencyActive" to false, "vehicle/active" to false,
                    "vehicle/demoStage" to "complete"
                )), 5, TimeUnit.SECONDS)
                report(red)
                await("CCTO enables its override once the approach ends") {
                    var enabled = false
                    ccto.onActivity { enabled = it.findViewById<Button>(R.id.btnOverride).isEnabled }
                    enabled
                }
                ccto.onActivity { it.findViewById<Button>(R.id.btnOverride).performClick() }
                command("ON")
                assertEquals("ccto", read().child("requestedBy").getValue(String::class.java))

                for ((metres, arrival) in listOf(
                    200 to "Estimated arrival: under 1 minute",
                    75 to "Estimated arrival: under 30 seconds",
                    20 to "Ambulance is arriving now"
                )) {
                    Tasks.await(node.updateChildren(mapOf(
                        "vehicle/source" to "gps", "vehicle/active" to true,
                        "vehicle/latitude" to 14.6, "vehicle/longitude" to 120.99,
                        "vehicle/distanceMeters" to metres
                    )), 5, TimeUnit.SECONDS)
                    await("CCTO displays location and arrival estimate for $metres metres") {
                        var displayed = false
                        ccto.onActivity {
                            displayed = it.findViewById<TextView>(R.id.tvVehicleDistance).text.toString() == "$metres m" &&
                                it.findViewById<TextView>(R.id.tvEta).text.toString() == arrival &&
                                it.findViewById<TextView>(R.id.tvTrackingSource).text.toString() == "LIVE GPS TRACKING" &&
                                it.findViewById<TextView>(R.id.tvCoordinates).text.toString().contains("14.60000")
                        }
                        displayed
                    }
                }
                Tasks.await(node.child("lastUpdate").setValue(System.currentTimeMillis() - 60_000L),
                    5, TimeUnit.SECONDS)
                await("CCTO shows an expired heartbeat as offline") {
                    var offline = false
                    ccto.onActivity {
                        offline = it.findViewById<TextView>(R.id.tvDeviceStatus).text.toString() == "SIGNAL OFFLINE"
                    }
                    offline
                }
            }
        } finally {
            context.stopService(Intent(context, TabletopDemoService::class.java))
            instrumentation.waitForIdleSync()
            Tasks.await(node.removeValue(), 5, TimeUnit.SECONDS)
            hardware.goOffline()
            appDatabase.goOffline()
            hardwareApp.delete()
            app.delete()
            FirebaseApp.initializeApp(context, originalOptions)
        }
    }

    private fun await(description: String, timeoutMillis: Long = 7_000L, observed: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        do {
            if (observed()) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        assertTrue("Timed out waiting for $description", false)
    }
}
