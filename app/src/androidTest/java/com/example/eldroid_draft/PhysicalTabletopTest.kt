package com.example.eldroid_draft

import android.content.Context
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PhysicalTabletopTest {
    @Test
    fun driverRequestsPriorityAndPhysicalNodeReportsCompletion() {
        val arguments = InstrumentationRegistry.getArguments()
        val authPort = arguments.getString("ambugoLocalAuthPort")?.toIntOrNull()
        val databasePort = arguments.getString("ambugoLocalDatabasePort")?.toIntOrNull()
        assumeTrue(
            "Requires the physical AmbuGo node configured to use the local emulator relay.",
            arguments.getString("ambugoPhysicalBoard") == "true" && authPort != null && databasePort != null
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = FirebaseApp.getInstance()
        val originalOptions = original.options
        val options = FirebaseOptions.Builder(originalOptions)
            .setApplicationId("1:1234567890:android:acab1234567890")
            .setProjectId("demo-ambugo-tests")
            .setDatabaseUrl("http://10.0.2.2:$databasePort?ns=demo-ambugo-tests-hardware")
            .build()
        original.delete()
        val app = FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app).apply { useEmulator("10.0.2.2", requireNotNull(authPort)) }
        val database = FirebaseDatabase.getInstance(app)
        val node = database.getReference("devices/esp32_01")
        try {
            Tasks.await(auth.createUserWithEmailAndPassword(
                "hardware-${System.currentTimeMillis()}@example.test", "LocalHardware123!"
            ), 12, TimeUnit.SECONDS)
            val ready = Tasks.await(node.get(), 6, TimeUnit.SECONDS)
            assertEquals("OFF", ready.child("command").value)
            assertEquals("online", ready.child("status").value)
            assertTrue(ready.child("trafficSignal").getValue(String::class.java).orEmpty().startsWith("RED"))
            ActivityScenario.launch(DriverActivity::class.java).use { driver ->
                driver.onActivity {
                    it.getPreferences(Context.MODE_PRIVATE).edit()
                        .putBoolean("demo_notification_requested", true).commit()
                    it.findViewById<Button>(R.id.btnSimulateApproach).performClick()
                }
                val deadline = SystemClock.elapsedRealtime() + 32_000
                var status = ""
                var greenConfirmed = false
                do {
                    driver.onActivity {
                        status = it.findViewById<TextView>(R.id.tvDemoStatus).text.toString()
                    }
                    if (status.startsWith("Green confirmed")) greenConfirmed = true
                    if (status == "Approach complete") break
                    SystemClock.sleep(100)
                } while (SystemClock.elapsedRealtime() < deadline)
                assertTrue("The physical controller never confirmed green", greenConfirmed)
                assertEquals("Approach complete", status)
                val cleared = Tasks.await(node.get(), 6, TimeUnit.SECONDS)
                assertEquals("OFF", cleared.child("command").value)
                assertEquals(false, cleared.child("actualLedState").value)
                assertTrue(cleared.child("trafficSignal").getValue(String::class.java).orEmpty().startsWith("RED"))
            }
        } finally {
            if (auth.currentUser != null) {
                Tasks.await(node.child("command").setValue("OFF"), 6, TimeUnit.SECONDS)
            }
            auth.signOut()
            database.goOffline()
            app.delete()
            FirebaseApp.initializeApp(context, originalOptions)
        }
    }
}
