package com.example.eldroid_draft.driver

import com.example.eldroid_draft.driver.RoomProximity.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class RoomProximityTest {
    @Test fun repeatNoisyApproachesAndDepartures() {
        val random = kotlin.random.Random(817)
        repeat(1000) {
            val detector = RoomProximity()
            // Even the strongest +2 dB noise must stay below the close threshold.
            val far = random.nextInt(-100, -79)
            var ms = 0L
            fun samples(level: Int, count: Int) {
                repeat(count) {
                    ms += random.nextLong(150, 351)
                    detector.sample(level + random.nextInt(-2, 3), ms)
                }
            }
            samples(far, 25)
            samples(far + 22, 2)
            samples(far, 15)
            assertEquals(Phase.FAR, detector.phase)
            samples(far + 16, 20)
            assertEquals(Phase.NEAR, detector.phase)
            samples(minOf(far - 2, -81), 25)
            assertEquals(Phase.LEFT, detector.phase)
        }
    }
    private val room = RoomProximity()
    private var time = 0L
    private fun feed(db: Int, count: Int): Phase {
        repeat(count) { room.sample(db, time); time += 200 }
        return room.phase
    }

    @Test fun alreadyCloseWithOneDropRequestsBeforeCalibrationEnds() {
        feed(-62, 2)
        feed(-73, 1)
        assertEquals(Phase.CALIBRATING, feed(-62, 1))
        assertEquals(Phase.NEAR, feed(-62, 1))
        assertEquals(Phase.NEAR, feed(-78, 30))
        assertEquals(Phase.LEFT, feed(-79, 20))
    }

    @Test fun strongBaselineDoesNotRequireAnotherFiveDecibels() {
        assertEquals(Phase.FAR, feed(-79, 25))
        assertEquals(Phase.FAR, feed(-77, 3))
        assertEquals(Phase.NEAR, feed(-77, 1))
    }

    @Test fun threeStrongReadingsAtStartupDoNotTrigger() {
        feed(-50, 3)
        assertEquals(Phase.FAR, feed(-78, 25))
    }

    @Test fun singleSpikeAndInvalidReadingsDoNotTrigger() {
        assertEquals(Phase.FAR, feed(-85, 20))
        feed(-40, 1)
        feed(127, 10)
        assertEquals(Phase.FAR, feed(-82, 20))
    }

    @Test fun approachHoldExitAndNoRetrigger() {
        feed(-80, 20)
        assertEquals(Phase.NEAR, feed(-59, 15))
        assertEquals(Phase.NEAR, feed(-65, 20))
        assertEquals(Phase.NEAR, feed(-84, 8))
        assertEquals(Phase.LEFT, feed(-84, 20))
        assertEquals(Phase.LEFT, feed(-40, 20))
    }

    @Test fun gapsCannotFinishPendingApproach() {
        feed(-80, 20)
        feed(-55, 3)
        time += 2500
        assertEquals(Phase.FAR, feed(-55, 3))
        assertEquals(Phase.NEAR, feed(-55, 2))
    }

    @Test fun requestsDuringApproachBeforeStrongestSignal() {
        feed(-85, 20)
        val start = time
        val readings = listOf(-83, -81, -80, -79, -81, -78, -77) + List(15) { -66 }
        val triggered = readings.indexOfFirst { feed(it, 1) == Phase.NEAR }
        assertEquals("Request time in ms from first movement", 1200, time - start - 200)
        assertEquals(6, triggered)
    }

    @Test fun shortBurstAndSmallDriftDoNotRequestPriority() {
        feed(-85, 20)
        feed(-45, 3)
        assertEquals(Phase.FAR, feed(-81, 20))
        assertEquals(Phase.NEAR, feed(-80, 4))
    }

    @Test fun recordedTecnoSeparationThenCloseReadings() {
        val far = listOf(-82,-83,-83,-88,-88,-82,-80,-79,-79,-78,-82,-80,-79,-79,-79,-88,-83,-89,-87,-79,-82,-81,-82,-81,-80,-79,-84,-85,-88,-81)
        far.forEach { feed(it, 1) }
        assertEquals(Phase.FAR, room.phase)
        listOf(-76,-77,-77,-73,-72).forEach { feed(it, 1) }
        assertEquals(Phase.NEAR, room.phase)
        far.forEach { feed(it, 1) }
        assertEquals(Phase.LEFT, room.phase)
    }
}
