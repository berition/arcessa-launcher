package com.psyberition.arcessa.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scroll-linked edge frost (#170): crisp at rest, clearly visible and smooth while scrolling. */
class EdgeFrostScrollTest {
    private val ramp = 72f

    @Test fun progressIsZeroWhenRestingAtEitherEnd() {
        assertEquals(0f, frostScrollProgress(0f, 500f, ramp), 0f)
        assertEquals(0f, frostScrollProgress(500f, 0f, ramp), 0f)
        assertEquals(0f, frostScrollProgress(0f, 0f, ramp), 0f)
    }

    @Test fun progressIsFullOnceScrolledAwayFromBothEnds() {
        assertEquals(1f, frostScrollProgress(ramp, ramp, ramp), 0f)
        assertEquals(1f, frostScrollProgress(400f, 300f, ramp), 0f)
        // Last row off screen: far from the top end.
        assertEquals(1f, frostScrollProgress(400f, frostDistanceFromEnd(null, 40f), ramp), 0f)
    }

    @Test fun progressRisesContinuouslyAndMonotonically() {
        var prev = 0f
        var maxStep = 0f
        for (i in 0..720) {
            val d = i / 10f
            val p = frostScrollProgress(d, 1000f, ramp)
            assertTrue("not monotonic at $d", p >= prev - 1e-6f)
            maxStep = maxOf(maxStep, p - prev)
            prev = p
        }
        // 0.1px of scroll never changes the progress by more than a small fraction: no jump.
        assertTrue("jump of $maxStep", maxStep < 0.01f)
        assertEquals(1f, prev, 1e-6f)
    }

    @Test fun progressEasesInAtRestAndAtFull() {
        // Smoothstep: near rest the growth starts slowly, so the frost does not pop on.
        assertTrue(frostScrollProgress(ramp * 0.05f, 1000f, ramp) < 0.05f)
        assertTrue(frostScrollProgress(ramp * 0.95f, 1000f, ramp) > 0.95f)
        assertEquals(0.5f, frostScrollProgress(ramp * 0.5f, 1000f, ramp), 1e-6f)
    }

    @Test fun distanceFromStartCountsOffsetThenWholeRows() {
        assertEquals(0f, frostDistanceFromStart(0, 0, 200f), 0f)
        assertEquals(30f, frostDistanceFromStart(0, 30, 200f), 0f)
        assertEquals(450f, frostDistanceFromStart(2, 50, 200f), 0f)
        assertEquals(0f, frostDistanceFromStart(0, -12, 200f), 0f)
    }

    @Test fun distanceFromEndIsZeroWhenLastRowRestsAtTop() {
        assertEquals(0f, frostDistanceFromEnd(48f, 48f), 0f)
        assertEquals(20f, frostDistanceFromEnd(28f, 48f), 0f)
        assertEquals(20f, frostDistanceFromEnd(68f, 48f), 0f)
        assertEquals(Float.POSITIVE_INFINITY, frostDistanceFromEnd(null, 48f), 0f)
    }

    @Test fun reversedListOffsetIsTurnedIntoTheVisualTop() {
        // Viewport 2000px, last row 150px tall resting with its top at the 100px top padding:
        // a reversed list reports its offset from the bottom, 2000 - 100 - 150 = 1750.
        assertEquals(100f, frostItemVisualTop(1750, 150, 2000, reverseLayout = true), 0f)
        assertEquals(0f, frostDistanceFromEnd(frostItemVisualTop(1750, 150, 2000, true), 100f), 0f)
        assertEquals(0f, frostScrollProgress(900f, frostDistanceFromEnd(frostItemVisualTop(1750, 150, 2000, true), 100f), ramp), 0f)
        // Scrolled 40px away from the top end.
        assertEquals(140f, frostItemVisualTop(1710, 150, 2000, reverseLayout = true), 0f)
        assertEquals(40f, frostDistanceFromEnd(frostItemVisualTop(1710, 150, 2000, true), 100f), 0f)
        // Not reversed: the offset is already the visual top.
        assertEquals(100f, frostItemVisualTop(100, 150, 2000, reverseLayout = false), 0f)
    }

    @Test fun activeExtentStopsAtRestingEdgeAtRestAndReachesFullStripWhenScrolled() {
        val rest = 60f
        val strip = 200f
        assertEquals(rest, frostActiveExtent(rest, strip, 0f), 0f)
        assertEquals(strip, frostActiveExtent(rest, strip, 1f), 0f)
        assertEquals(130f, frostActiveExtent(rest, strip, 0.5f), 1e-4f)
        // Never shorter than the resting edge or longer than the strip.
        assertEquals(rest, frostActiveExtent(rest, strip, -1f), 0f)
        assertEquals(strip, frostActiveExtent(rest, strip, 2f), 0f)
        assertEquals(strip, frostActiveExtent(strip + 50f, strip, 0f), 0f)
    }

    @Test fun restingCardsStayCrispAtRest() {
        val rest = 60f
        val active = frostActiveExtent(rest, 200f, 0f)
        assertEquals(0f, edgeIntensity(rest, active, 0f), 0f)
        assertEquals(0f, edgeIntensity(rest + 30f, active, 0f), 0f)
    }

    @Test fun blurIsClearlyVisibleAtTheRestingEdgeWhileScrolled() {
        val rest = 60f
        val strip = 200f
        val atRest = edgeIntensity(rest, frostActiveExtent(rest, strip, 0f), 0f)
        val scrolled = edgeIntensity(rest, frostActiveExtent(rest, strip, 1f), 1f)
        assertEquals(0f, atRest, 0f)
        // Where the cards rest, the fully scrolled frost is well above half strength.
        assertTrue("scrolled intensity $scrolled", scrolled > 0.5f)
        // And stronger than the #151 exponential over the full strip would be.
        val exponentialOnly = frostFalloff(1f - rest / strip)
        assertTrue(scrolled > exponentialOnly)
    }

    @Test fun scrolledFalloffMatchesThePreRefinementCurve() {
        val strip = 200f
        // EaseInOut is symmetric: halfway through the strip the frost is half strength.
        assertEquals(0.5f, edgeIntensity(strip / 2f, strip, 1f), 1e-4f)
        assertEquals(1f, edgeIntensity(0f, strip, 1f), 0f)
        assertEquals(0f, edgeIntensity(strip, strip, 1f), 0f)
    }

    @Test fun strengthChangesContinuouslyAsScrollingStarts() {
        val rest = 60f
        val strip = 200f
        val d = 45f
        var prev = edgeIntensity(d, frostActiveExtent(rest, strip, 0f), 0f)
        var maxStep = 0f
        for (i in 1..1000) {
            val p = i / 1000f
            val v = edgeIntensity(d, frostActiveExtent(rest, strip, p), p)
            maxStep = maxOf(maxStep, kotlin.math.abs(v - prev))
            prev = v
        }
        assertTrue("jump of $maxStep", maxStep < 0.01f)
    }

    @Test fun intensityStaysWithinUnitRangeWhileScrolling() {
        for (pi in 0..10) {
            val p = pi / 10f
            val active = frostActiveExtent(60f, 200f, p)
            for (di in 0..220) {
                val v = edgeIntensity(di.toFloat(), active, p)
                assertTrue(v in 0f..1f)
            }
        }
    }
}
