package com.example.eldroid_draft

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.google.firebase.database.FirebaseDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabletopDemoOfflineTest {
    @Test fun demoAllowsCancelAndReportsUnavailableWithoutHardware() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // Exercise the UI and service without writing to the shared demo database.
        FirebaseDatabase.getInstance().goOffline()
        val intent = Intent(instrumentation.targetContext, DriverActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as DriverActivity
        val button = activity.findViewById<Button>(R.id.btnSimulateApproach)
        val status = activity.findViewById<TextView>(R.id.tvDemoStatus)

        fun tap() = instrumentation.runOnMainSync { button.performClick() }
        fun awaitStatus(expected: String, timeoutMillis: Long = 5_000L) {
            val deadline = SystemClock.elapsedRealtime() + timeoutMillis
            var actual = ""
            do {
                instrumentation.runOnMainSync { actual = status.text.toString() }
                if (actual == expected) return
                SystemClock.sleep(100L)
            } while (SystemClock.elapsedRealtime() < deadline)
            assertEquals(expected, actual)
        }

        try {
            instrumentation.runOnMainSync {
                activity.getPreferences(Context.MODE_PRIVATE).edit()
                    .putBoolean("demo_notification_requested", true).commit()
                assertEquals("Start Timed Approach", button.text.toString())
            }
            tap()
            awaitStatus("Checking connection and signal status…")
            instrumentation.runOnMainSync { assertEquals("Stop Approach", button.text.toString()) }
            tap()
            awaitStatus("Approach stopped")
            tap()
            awaitStatus("Connect the signal controller and confirm red before starting.", 15_000L)
            instrumentation.runOnMainSync {
                assertTrue(button.isEnabled)
                assertEquals("Start Timed Approach", button.text.toString())
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            FirebaseDatabase.getInstance().goOnline()
        }
    }
}
