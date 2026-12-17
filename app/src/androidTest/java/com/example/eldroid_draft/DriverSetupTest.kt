package com.example.eldroid_draft

import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.eldroid_draft.driver.DriverActivity
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.tasks.Tasks
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Interactive check on a fresh emulator using only local Firebase services. */
class DriverSetupTest {
    @Test fun firstUse() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("firstUse") == "local")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = FirebaseApp.getInstance()
        val options = original.options
        original.delete()
        val local = FirebaseApp.initializeApp(context, FirebaseOptions.Builder(options)
            .setApplicationId("1:1234567890:android:abcd1234abcd1234")
            .setProjectId("demo-ambugo-tests")
            .setDatabaseUrl("http://10.0.2.2:9000?ns=demo-ambugo-tests-default-rtdb").build())
        val auth = FirebaseAuth.getInstance(local).apply { useEmulator("10.0.2.2", 9099) }
        try {
            Tasks.await(auth.createUserWithEmailAndPassword("setup-${UUID.randomUUID()}@example.test",
                UUID.randomUUID().toString()), 15, TimeUnit.SECONDS)
            ActivityScenario.launch(DriverActivity::class.java).use { screen ->
                screen.onActivity { it.findViewById<View>(R.id.btnRoom).performClick() }
                val deadline = SystemClock.elapsedRealtime() + 120000
                var scanning = false
                while (!scanning && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(300)
                    screen.onActivity {
                        scanning = it.findViewById<TextView>(R.id.btnRoom).text == "Stop Tracking"
                    }
                }
                assertTrue("Accept location and Nearby devices, then enable Bluetooth and Location", scanning)
            }
        } finally {
            auth.signOut()
            local.delete()
            FirebaseApp.initializeApp(context, options)
        }
    }
}
