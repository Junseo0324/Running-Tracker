package com.devhjs.runningtracker.domain.tracking

import com.devhjs.runningtracker.domain.location.LocationFix
import com.devhjs.runningtracker.domain.model.RunPoint
import com.devhjs.runningtracker.domain.tracking.location.GpsSignal
import com.devhjs.runningtracker.domain.tracking.location.RunLocationFilter
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class RunLocationFilterTest {
    // Synthetic local coordinates in metres. No actual user coordinates.
    private val distance = { a: RunPoint, b: RunPoint ->
        hypot(a.latitude - b.latitude, a.longitude - b.longitude).toFloat() * 1000
    }
    private val filter = RunLocationFilter(20_000, distance)
    private fun fix(t: Long, x: Double, accuracy: Float? = 5f, speed: Float? = null, y: Double = 0.0) =
        LocationFix(RunPoint(x / 1000, y / 1000, accuracyMeters = accuracy), 20_000 + t, speed, 0.2f)

    private fun push(f: LocationFix) = filter.evaluate(f, f.elapsedMillis)

    @Test fun reproducesA346NCachedPairAndRejectsBothEvenIfAccuracyImproves() {
        val a = fix(-17_473, 0.0, 54.522f)
        val b = fix(-90, 205.76378, 20f)
        assertEquals(205.764f, RunCalculator(distance).segmentLength(listOf(a.point, b.point)), 0.001f)
        assertNull(filter.evaluate(a, 20_000))
        assertNull(filter.evaluate(b, 20_000))
        assertNull(filter.evaluate(fix(-1, 0.0), 20_000))
        assertEquals(1, push(fix(0, 10.0))!!.points.size)
    }

    @Test fun rejectsStaleFutureDuplicateAndBackwardsFixes() {
        assertNull(filter.evaluate(fix(100, 10.0), 20_000))
        assertNotNull(push(fix(100, 1.0)))
        assertNull(push(fix(100, 3.0)))
        assertNull(push(fix(99, 3.0)))
        assertNull(filter.evaluate(fix(101, 10.0), 26_000))
    }

    @Test fun invalidMeasurementsDoNotCreateAnchors() {
        listOf(null, Float.NaN, -1f, 31f).forEachIndexed { i, accuracy ->
            val result = push(fix(i.toLong(), 5.0, accuracy))!!
            assertEquals(GpsSignal.WEAK, result.signal)
            assertTrue(result.points.isEmpty())
        }
        assertTrue(push(fix(100, Double.NaN))!!.points.isEmpty())
        assertFalse(push(fix(200, 1000.0))!!.newSegment)
    }

    @Test fun jumpIsDiscardedAndPersistentRelocationSplits() {
        push(fix(0, 0.0))
        assertTrue(push(fix(1000, 205.0))!!.points.isEmpty())
        assertFalse(push(fix(2000, 3.0))!!.newSegment)
        assertTrue(push(fix(3000, 205.0))!!.points.isEmpty())
        assertTrue(push(fix(4000, 206.0))!!.newSegment)
    }

    @Test fun silenceChangesSignalOnceAndDoesNotBridgeTunnel() {
        assertNull(filter.onTick(29_999))
        assertEquals(GpsSignal.WEAK, filter.onTick(30_000)?.signal)
        assertNull(filter.onTick(31_000))
        assertFalse(push(fix(12_000, 0.0))!!.newSegment)
        assertTrue(push(fix(22_000, 50.0))!!.newSegment)
        assertEquals(GpsSignal.WEAK, filter.onTick(52_000)?.signal)
        val next = push(fix(33_000, 100.0))!!
        assertTrue(next.newSegment)
        assertEquals(GpsSignal.GOOD, next.signal)
    }

    @Test fun tenMinutesOfStationaryJitterWithAndWithoutSpeed() {
        val random = Random(346)
        for (i in 0..600) {
            val fix = fix(i * 1000L, random.nextDouble(-3.0, 3.0), 8f, if (i < 300) null else 0f,
                random.nextDouble(-3.0, 3.0))
            if (i == 0) push(fix) else assertTrue(push(fix)!!.points.isEmpty())
        }
    }

    @Test fun walkingRunningAndSprintRetainDistance() {
        for ((speed, seconds) in listOf(1.0 to 1000, 2.5 to 2000, 10.0 to 100)) {
            for (reported in listOf(null, speed.toFloat())) {
                val tracker = RunLocationFilter(20_000, distance)
                val path = (0..seconds).flatMap { i ->
                    val f = fix(1000L * i, speed * i, speed = reported)
                    tracker.evaluate(f, f.elapsedMillis)!!.points
                }
                val expected = (speed * seconds).toFloat()
                assertEquals(expected, RunCalculator(distance).segmentLength(path), expected * 0.01f)
            }
        }
    }

    @Test fun twentyThousandStationaryStartsWithCachedJumps() {
        val random = Random(14)
        repeat(20_000) {
            val tracker = RunLocationFilter(20_000, distance)
            val cache = fix(-random.nextLong(1, 20_000), random.nextDouble(20.0, 500.0))
            assertNull(tracker.evaluate(cache, 20_000))
            var recorded = 0
            repeat(12) { i ->
                val jitter = random.nextDouble(-4.0, 4.0)
                val f = fix(i * 1000L, if (i == 5) 205.0 else jitter, 10f,
                    if (i % 2 == 0) 0f else null, random.nextDouble(-4.0, 4.0))
                recorded += tracker.evaluate(f, f.elapsedMillis)!!.points.size
            }
            assertEquals(1, recorded)
        }
    }

    @Test fun isolatedCorrectionAfterStationarySamplesDoesNotCreateDistance() {
        push(fix(0, 0.0))
        for (i in 1..40) {
            val f = fix(i * 1000L, if (i == 20) 12.0 else 0.0)
            assertTrue(push(f)!!.points.isEmpty())
        }
    }

    @Test fun standingAtTrafficLightDoesNotAccumulateMovementOrConnectDrift() {
        push(fix(0, 0.0))
        push(fix(1000, 3.0, speed = 3f))
        assertEquals(2, push(fix(2000, 6.0, speed = 3f))!!.points.size)
        for (i in 3..30) {
            assertTrue(push(fix(i * 1000L, i.toDouble(), speed = 0f))!!.points.isEmpty())
        }
        push(fix(31_000, 33.0, speed = 3f))
        val restart = push(fix(32_000, 36.0, speed = 3f))!!
        assertTrue(restart.newSegment)
        assertEquals(6f, RunCalculator(distance).segmentLength(restart.points), 0.01f)
    }

    @Test fun fiveKilometresOnCurvedCourseWithLightNoiseAndOneJump() {
        val rng = Random(248)
        val points = (0..2000).flatMap { i ->
            val angle = 2.5 * i / 80
            val x = 80 * kotlin.math.sin(angle) + rng.nextDouble(-0.25, 0.25)
            val y = 80 * kotlin.math.cos(angle) + rng.nextDouble(-0.25, 0.25)
            push(fix(i * 1000L, if (i == 900) x + 205 else x, 4f, 2.5f, y))!!.points
        }
        assertEquals(5000f, RunCalculator(distance).segmentLength(points), 100f)
    }
}
