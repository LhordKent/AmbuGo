package com.example.eldroid_draft

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Opt-in bench test. Time from command submission to a new board report on the phone. */
class BoardTimingTest {
    @Test fun timedCyclesAndYellowCancellation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveBoardTiming") == "true")
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser?.email?.matches(Regex("(room|timing)-[0-9]+@example[.]test")) == true) auth.signOut()
        assertNull(auth.currentUser)
        val device = FirebaseDatabase.getInstance().getReference("devices/esp32_01")
        val events = LinkedBlockingQueue<Pair<String, Long>>()
        val observer = object : ValueEventListener {
            override fun onDataChange(data: DataSnapshot) {
                val signal = data.child("trafficSignal").value.toString().substringBefore(' ')
                val active = data.child("actualLedState").value
                if (active == (signal == "GREEN")) events.offer(signal to SystemClock.elapsedRealtime())
            }
            override fun onCancelled(error: DatabaseError) { events.offer("ERROR" to SystemClock.elapsedRealtime()) }
        }
        fun <T> wait(task: Task<T>): T = Tasks.await(task, 12, TimeUnit.SECONDS)
        fun send(on: Boolean): Long {
            events.clear()
            val at = SystemClock.elapsedRealtime()
            wait(device.updateChildren(mapOf("command" to if (on) "ON" else "OFF", "emergencyActive" to on)))
            return at
        }
        fun expect(color: String, reject: String): Long {
            val end = SystemClock.elapsedRealtime() + 10000
            while (SystemClock.elapsedRealtime() < end) {
                val (seen, time) = events.poll(250, TimeUnit.MILLISECONDS) ?: continue
                check(seen != reject && seen != "ERROR") { "Unexpected $seen waiting for $color" }
                if (seen == color) return time
            }
            error("No $color feedback within 10 s")
        }
        val user = requireNotNull(wait(auth.createUserWithEmailAndPassword(
            "timing-${System.currentTimeMillis()}@example.test", UUID.randomUUID().toString() + "A1!")).user)
        var armed = false
        try {
            val initial = wait(device.get())
            assertNotEquals("ON", initial.child("command").value)
            assertNotEquals(true, initial.child("vehicle/active").value)
            assertTrue(initial.child("trafficSignal").value.toString().startsWith("RED"))
            assertTrue(System.currentTimeMillis() - (initial.child("lastUpdate").value as? Long ?: 0) in 0..45000)
            wait(device.onDisconnect().updateChildren(mapOf("command" to "OFF", "emergencyActive" to false)))
            armed = true
            device.addValueEventListener(observer)
            expect("RED", "GREEN")
            repeat(10) { i ->
                SystemClock.sleep(500L + i * 29)
                val on = send(true)
                val yellow = expect("YELLOW", "GREEN")
                val green = expect("GREEN", "RED")
                val off = send(false)
                val red = expect("RED", "YELLOW")
                Log.i("BoardTiming", "cycle=${i+1} yellow=${yellow-on} green=${green-on} red=${red-off} ms")
                assertTrue("Premature green", green - on >= 2500)
            }
            SystemClock.sleep(650)
            send(true)
            expect("YELLOW", "GREEN")
            send(false)
            expect("RED", "GREEN")
            SystemClock.sleep(3000)
            assertFalse(events.any { it.first == "GREEN" })
            assertEquals(false, wait(device.child("actualLedState").get()).value)
            Log.i("BoardTiming", "PASS cancelled during yellow")
        } finally {
            device.removeEventListener(observer)
            try {
                if (armed) {
                    send(false)
                    wait(device.onDisconnect().cancel())
                }
            } finally {
                wait(user.delete())
                auth.signOut()
                SystemClock.sleep(500)
            }
        }
    }
}
