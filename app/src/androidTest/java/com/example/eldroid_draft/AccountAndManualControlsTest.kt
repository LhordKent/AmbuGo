package com.example.eldroid_draft

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.location.Location
import android.os.SystemClock
import android.widget.EditText
import android.widget.TextView
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.example.eldroid_draft.led.view.LedControlActivity
import com.google.android.material.textfield.TextInputLayout
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AccountAndManualControlsTest {
    @Test
    fun registersSignsInChangesAndResetsPasswordAndExercisesManualControls() {
        val authPort = InstrumentationRegistry.getArguments().getString("ambugoLocalAuthPort")?.toIntOrNull()
        val databasePort = InstrumentationRegistry.getArguments().getString("ambugoLocalDatabasePort")?.toIntOrNull()
        assumeTrue("This test requires isolated local Firebase emulators.", authPort != null && databasePort != null)
        val original = FirebaseApp.getInstance()
        val originalOptions = original.options
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val options = FirebaseOptions.Builder(originalOptions)
            .setApplicationId("1:1234567890:android:feddcbaa1234567890")
            .setProjectId("demo-ambugo-tests")
            .setDatabaseUrl("http://10.0.2.2:$databasePort?ns=demo-ambugo-tests-default-rtdb")
            .build()
        original.delete()
        val app = FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("10.0.2.2", requireNotNull(authPort))
        val database = FirebaseDatabase.getInstance(app)
        val node = database.getReference("devices/esp32_01")
        val email = "driver-${System.currentTimeMillis()}@example.test"
        val originalPassword = "DriverTest123!"
        val changedPassword = "ChangedTest123!"
        val resetPassword = "RecoveryTest123!"

        fun <T> waitFor(task: Task<T>): T = Tasks.await(task, 12, TimeUnit.SECONDS)
        fun Activity.enter(id: Int, value: String) = findViewById<EditText>(id).setText(value)
        fun Activity.tap(id: Int) = findViewById<View>(id).performClick()
        fun launch(type: Class<out Activity>): Activity = instrumentation.startActivitySync(
            Intent(context, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        fun onUi(action: () -> Unit) = instrumentation.runOnMainSync(action)
        fun finished(activity: Activity) = await("finished ${activity.localClassName}") {
            var finished = false
            onUi { finished = activity.isFinishing }
            finished
        }

        try {
            val signup = launch(SignUpActivity::class.java)
            onUi {
                signup.enter(R.id.etFirstName, "Demo")
                signup.enter(R.id.etLastName, "Driver")
                signup.enter(R.id.etContactNumber, "09123456789")
                signup.enter(R.id.etEmail, email)
                signup.enter(R.id.etPassword, originalPassword)
                signup.tap(R.id.rbDriver)
                signup.enter(R.id.etConfirmPassword, "DifferentTest123!")
                signup.tap(R.id.btnSignUp)
                assertEquals("Passwords do not match.",
                    signup.findViewById<TextInputLayout>(R.id.tilPassword).error.toString())
                signup.enter(R.id.etConfirmPassword, originalPassword)
                signup.tap(R.id.btnSignUp)
            }
            finished(signup)
            assertEquals(null, auth.currentUser)

            val signIn = launch(SignInActivity::class.java)
            val driverMonitor = instrumentation.addMonitor(DriverActivity::class.java.name, null, false)
            val driver = try {
                onUi {
                    signIn.enter(R.id.etEmail, email)
                    signIn.enter(R.id.etPassword, "Invalid123!")
                    signIn.tap(R.id.btnSignIn)
                }
                await("rejected credentials") {
                    var ready = false
                    onUi { ready = signIn.findViewById<View>(R.id.progressBar).visibility != View.VISIBLE }
                    ready
                }
                assertEquals(null, auth.currentUser)
                onUi {
                    signIn.enter(R.id.etPassword, originalPassword)
                    signIn.tap(R.id.btnSignIn)
                }
                checkNotNull(driverMonitor.waitForActivityWithTimeout(12_000L)) { "Driver dashboard did not open" }
            } finally {
                instrumentation.removeMonitor(driverMonitor)
            }
            val uid = requireNotNull(auth.currentUser).uid
            assertEquals("DRIVER", waitFor(database.getReference("users/$uid/role").get()).value)
            onUi { driver.finish() }

            waitFor(node.setValue(mapOf("command" to "OFF", "status" to "online", "actualLedState" to false)))
            ActivityScenario.launch(LedControlActivity::class.java).use { led ->
                led.onActivity { it.tap(R.id.btnLedOn) }
                await("LED command ON") { waitFor(node.child("command").get()).value == "ON" }
                waitFor(node.child("actualLedState").setValue(true))
                await("LED feedback ON") {
                    var matching = false
                    led.onActivity {
                        matching = it.findViewById<TextView>(R.id.tvActualLedState).text.toString() == "ON"
                    }
                    matching
                }
                led.onActivity { it.tap(R.id.btnLedOff) }
                await("LED OFF clears the command and emergency flag") {
                    val current = waitFor(node.get())
                    current.child("command").value == "OFF" && current.child("emergencyActive").value == false
                }
                waitFor(node.child("actualLedState").setValue(false))
            }

            val automation = instrumentation.uiAutomation
            automation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
            automation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
            automation.executeShellCommand("appops set ${context.packageName} android:mock_location allow")
                .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
            val locationClient = LocationServices.getFusedLocationProviderClient(context)
            ActivityScenario.launch(DriverActivity::class.java).use { dashboard ->
                waitFor(locationClient.setMockMode(true))
                try {
                    dashboard.onActivity { it.tap(R.id.cvEmergencyToggle) }
                    await("driver requested manual priority") { waitFor(node.child("command").get()).value == "ON" }
                    val mock = Location("fused").apply {
                        latitude = 14.6
                        longitude = 120.99
                        accuracy = 5f
                    }
                    await("foreground service sent the test GPS location") {
                        mock.time = System.currentTimeMillis()
                        mock.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                        waitFor(locationClient.setMockLocation(mock))
                        val latitude = waitFor(node.child("vehicle/latitude").get()).value as? Number
                        latitude != null && kotlin.math.abs(latitude.toDouble() - mock.latitude) < 0.00001
                    }
                    val tracked = waitFor(node.child("vehicle").get())
                    assertEquals("gps", tracked.child("source").value)
                    assertEquals(true, tracked.child("active").value)
                    assertTrue((tracked.child("distanceMeters").value as Number).toDouble() > 0)
                    dashboard.onActivity { it.tap(R.id.cvEmergencyToggle) }
                    await("driver stopping clears the priority and GPS location") {
                        val current = waitFor(node.get())
                        current.child("command").value == "OFF" &&
                            current.child("vehicle/active").value == false &&
                            !current.child("vehicle/latitude").exists() &&
                            !current.child("vehicle/longitude").exists()
                    }
                } finally {
                    waitFor(locationClient.setMockMode(false))
                }
            }

            val change = launch(ChangePasswordActivity::class.java)
            onUi {
                change.enter(R.id.etCurrentPassword, "Invalid123!")
                change.enter(R.id.etNewPassword, changedPassword)
                change.enter(R.id.etConfirmNewPassword, changedPassword)
                change.tap(R.id.btnUpdatePassword)
            }
            await("rejected incorrect current password") {
                var ready = false
                onUi {
                    ready = !change.isFinishing &&
                        change.findViewById<View>(R.id.progressBar).visibility != View.VISIBLE
                }
                ready
            }
            onUi {
                change.enter(R.id.etCurrentPassword, originalPassword)
                change.tap(R.id.btnUpdatePassword)
            }
            finished(change)
            auth.signOut()
            waitFor(auth.signInWithEmailAndPassword(email, changedPassword))
            waitFor(node.removeValue())
            auth.signOut()

            val forgot = launch(ForgotPasswordActivity::class.java)
            onUi {
                forgot.enter(R.id.etEmail, email)
                forgot.tap(R.id.btnReset)
            }
            finished(forgot)
            val endpoint = URL("http://10.0.2.2:$authPort/emulator/v1/projects/demo-ambugo-tests/oobCodes")
            val request = endpoint.openConnection() as HttpURLConnection
            request.connectTimeout = 5_000
            request.readTimeout = 5_000
            val codes = try {
                JSONObject(request.inputStream.bufferedReader().use { it.readText() }).getJSONArray("oobCodes")
            } finally {
                request.disconnect()
            }
            val resetCode = (0 until codes.length()).asSequence()
                .map(codes::getJSONObject)
                .first { it.getString("email") == email }
                .getString("oobCode")
            waitFor(auth.confirmPasswordReset(resetCode, resetPassword))
            assertNotNull(waitFor(auth.signInWithEmailAndPassword(email, resetPassword)).user)
            waitFor(database.getReference("users/$uid").removeValue())
            val missingProfile = launch(SignInActivity::class.java)
            await("session without a profile returns to signed-out state") { auth.currentUser == null }
            onUi {
                assertTrue(!missingProfile.isFinishing)
                missingProfile.finish()
            }
        } finally {
            auth.signOut()
            database.goOffline()
            app.delete()
            FirebaseApp.initializeApp(context, originalOptions)
        }
    }

    private fun await(description: String, condition: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + 12_000
        do {
            if (condition()) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < until)
        assertTrue("Timed out waiting for $description", false)
    }
}
