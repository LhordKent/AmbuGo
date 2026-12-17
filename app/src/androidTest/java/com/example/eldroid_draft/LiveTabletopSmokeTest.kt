package com.example.eldroid_draft

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.example.eldroid_draft.driver.TabletopDemoService
import com.example.eldroid_draft.enforcer.EnforcerActivity
import com.example.eldroid_draft.led.view.LedControlActivity
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LiveTabletopSmokeTest {
    private val manualDiagnostics get() =
        InstrumentationRegistry.getArguments().getString("manualDiagnostics") == "true"

    @Test
    fun liveAccountsAndPhysicalTabletopControls() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue(
            "Creates and removes temporary Firebase accounts and operates the tabletop ESP32.",
            InstrumentationRegistry.getArguments().getString("ambugoLiveTabletop") == "true"
        )
        val context = instrumentation.targetContext
        val auth = FirebaseAuth.getInstance()
        val database = FirebaseDatabase.getInstance()
        val node = database.getReference("devices/esp32_01")
        val initialPassword = "AmbuGoAudit123!"
        val changedPassword = "AmbuGoUpdated123!"
        val stamp = System.currentTimeMillis()
        val driverEmail = "ambugo-driver-$stamp@example.test"
        val enforcerEmail = "ambugo-enforcer-$stamp@example.test"
        val accounts = mutableMapOf<String, String>()
        var ranBoardControls = false
        var testFailure: Throwable? = null
        assertNull("Sign out of existing AmbuGo accounts before running the live test", auth.currentUser)

        fun <T> waitFor(task: Task<T>): T = Tasks.await(task, 12, TimeUnit.SECONDS)
        fun launch(type: Class<out Activity>) = instrumentation.startActivitySync(
            Intent(context, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        fun Activity.enter(id: Int, value: String) = findViewById<EditText>(id).setText(value)
        fun Activity.tap(id: Int) = findViewById<View>(id).performClick()
        fun Activity.waitUntilFinished() = await("screen finished") {
            var finished = false
            instrumentation.runOnMainSync { finished = isFinishing }
            finished
        }
        fun command() = waitFor(node.child("command").get()).getValue(String::class.java)
        fun clearPriority() = waitFor(node.updateChildren(mapOf("command" to "OFF", "emergencyActive" to false)))
        fun boardReports(color: String, active: Boolean) =
            waitFor(node.child("trafficSignal").get()).getValue(String::class.java).orEmpty().startsWith(color) &&
                waitFor(node.child("actualLedState").get()).value == active

        fun register(email: String, roleId: Int, role: String) {
            val signup = launch(SignUpActivity::class.java)
            accounts[email] = initialPassword
            instrumentation.runOnMainSync {
                signup.enter(R.id.etFirstName, "AmbuGo")
                signup.enter(R.id.etLastName, "Audit")
                signup.enter(R.id.etContactNumber, "09000000000")
                signup.enter(R.id.etEmail, email)
                signup.enter(R.id.etPassword, initialPassword)
                signup.enter(R.id.etConfirmPassword, initialPassword)
                signup.tap(roleId)
                signup.tap(R.id.btnSignUp)
            }
            signup.waitUntilFinished()
            assertNull(auth.currentUser)
            val user = requireNotNull(waitFor(auth.signInWithEmailAndPassword(email, initialPassword)).user)
            assertEquals(role, waitFor(database.getReference("users/${user.uid}/role").get()).value)
            auth.signOut()
        }

        fun signIn(email: String, password: String, dashboard: Class<out Activity>): Activity {
            val monitor = instrumentation.addMonitor(dashboard.name, null, false)
            try {
                val screen = launch(SignInActivity::class.java)
                instrumentation.runOnMainSync {
                    screen.enter(R.id.etEmail, email)
                    screen.enter(R.id.etPassword, password)
                    screen.tap(R.id.btnSignIn)
                }
                return checkNotNull(monitor.waitForActivityWithTimeout(15_000)) { "Sign-in did not open the expected dashboard" }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }

        try {
            register(driverEmail, R.id.rbDriver, "DRIVER")
            val signedInDriver = signIn(driverEmail, initialPassword, DriverActivity::class.java)
            val seenHeartbeat = waitFor(node.child("lastUpdate").get()).getValue(Long::class.java) ?: 0
            assertTrue("Board heartbeat is stale", System.currentTimeMillis() - seenHeartbeat in 0..45_000)
            assertTrue("Shared tabletop controller is busy", command() != "ON" && boardReports("RED", false) &&
                waitFor(node.child("vehicle/active").get()).value != true)
            ranBoardControls = true
            instrumentation.runOnMainSync { signedInDriver.finish() }
            if (!manualDiagnostics) ActivityScenario.launch(DriverActivity::class.java).use { driver ->
                await("driver sees the physical controller online") {
                    var online = false
                    driver.onActivity {
                        online = it.findViewById<TextView>(R.id.tvConnectionText).text.toString() == "Signal Online"
                    }
                    online
                }
                driver.onActivity {
                    it.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("demo_notification_requested", true).commit()
                    it.tap(R.id.btnSimulateApproach)
                }
                var lastStatus = ""
                var greenConfirmed = false
                val deadline = SystemClock.elapsedRealtime() + 33_000
                do {
                    driver.onActivity {
                        lastStatus = it.findViewById<TextView>(R.id.tvDemoStatus).text.toString()
                    }
                    if (lastStatus.startsWith("Green confirmed")) greenConfirmed = true
                    if (lastStatus == "Approach complete") break
                    SystemClock.sleep(150)
                } while (SystemClock.elapsedRealtime() < deadline)
                assertEquals("Live driver demo status", "Approach complete", lastStatus)
                assertTrue("Driver did not receive green feedback from the ESP32", greenConfirmed)
                assertEquals("OFF", command())
                assertTrue("Physical board did not return to red", boardReports("RED", false))
            }

            ActivityScenario.launch(LedControlActivity::class.java).use { led ->
                await("LED controls are online") {
                    var enabled = false
                    led.onActivity { enabled = it.findViewById<View>(R.id.btnLedOn).isEnabled }
                    enabled
                }
                led.onActivity { it.tap(R.id.btnLedOn) }
                await("manual LED ON reaches the physical node") { command() == "ON" && boardReports("GREEN", true) }
                led.onActivity { it.tap(R.id.btnLedOff) }
                await("manual LED OFF returns to red") { command() == "OFF" && boardReports("RED", false) }
            }
            val change = launch(ChangePasswordActivity::class.java)
            instrumentation.runOnMainSync {
                change.enter(R.id.etCurrentPassword, initialPassword)
                change.enter(R.id.etNewPassword, changedPassword)
                change.enter(R.id.etConfirmNewPassword, changedPassword)
                change.tap(R.id.btnUpdatePassword)
            }
            change.waitUntilFinished()
            accounts[driverEmail] = changedPassword
            auth.signOut()
            assertEquals(driverEmail, waitFor(auth.signInWithEmailAndPassword(driverEmail, changedPassword)).user?.email)
            auth.signOut()

            register(enforcerEmail, R.id.rbEnforcer, "ENFORCER")
            val enforcer = signIn(enforcerEmail, initialPassword, EnforcerActivity::class.java)
            instrumentation.runOnMainSync { enforcer.tap(R.id.btnOverride) }
            await("enforcer override reaches the physical node") { command() == "ON" && boardReports("GREEN", true) }
            val led = launch(LedControlActivity::class.java)
            await("LED Control can clear the enforcer override") {
                var enabled = false
                instrumentation.runOnMainSync { enabled = led.findViewById<View>(R.id.btnLedOff).isEnabled }
                enabled
            }
            instrumentation.runOnMainSync { led.tap(R.id.btnLedOff) }
            await("LED OFF clears the override and returns the board to red") {
                command() == "OFF" && boardReports("RED", false) &&
                    waitFor(node.child("emergencyActive").get()).value == false
            }
            instrumentation.runOnMainSync { led.finish() }
            await("enforcer shows red without an active emergency") {
                var cleared = false
                instrumentation.runOnMainSync {
                    cleared = enforcer.findViewById<TextView>(R.id.tvIncomingAlert).text.toString() !=
                        "EMERGENCY INBOUND" && enforcer.findViewById<TextView>(R.id.tvTrafficSignal)
                        .text.startsWith("RED")
                }
                cleared
            }
            instrumentation.runOnMainSync { enforcer.tap(R.id.ivSettings) }
            val signOut = onView(withText("Sign Out"))
            await("sign-out menu is fully visible") {
                runCatching { signOut.check(matches(isCompletelyDisplayed())) }.isSuccess
            }
            signOut.perform(click())
            await("enforcer signed out through settings") { auth.currentUser == null }
        } catch (error: Throwable) {
            testFailure = error
            throw error
        } finally {
            context.stopService(Intent(context, TabletopDemoService::class.java))
            var cleanupFailure: Throwable? = null
            fun cleanup(action: () -> Unit) {
                runCatching(action).exceptionOrNull()?.let {
                    val previous = cleanupFailure
                    if (previous == null) cleanupFailure = it else previous.addSuppressed(it)
                }
            }
            if (ranBoardControls && auth.currentUser != null) cleanup { clearPriority() }
            auth.signOut()
            accounts.forEach { (email, password) ->
                cleanup {
                    val user = requireNotNull(waitFor(auth.signInWithEmailAndPassword(email, password)).user)
                    if (ranBoardControls) clearPriority()
                    waitFor(database.getReference("users/${user.uid}").removeValue())
                    waitFor(user.delete())
                }
                auth.signOut()
            }
            cleanupFailure?.let {
                val primary = testFailure
                if (primary == null) throw it else primary.addSuppressed(it)
            }
        }
    }

    private fun await(description: String, timeout: Long = if (manualDiagnostics) 45000L else 16000L, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        do {
            if (condition()) {
                if (manualDiagnostics) android.util.Log.i("ManualDiagnostics",
                    "$description in ${SystemClock.elapsedRealtime() - deadline + timeout} ms")
                return
            }
            SystemClock.sleep(200)
        } while (SystemClock.elapsedRealtime() < deadline)
        assertTrue("Timed out waiting for $description", false)
    }
}
