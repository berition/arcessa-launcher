package com.psyberition.arcessa.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Widget resize handle spring and shape (#165). */
class ResizeHandleMotionTest {
    private val eps = 0.0001f

    private fun rest(edge: Int) = ResizeHandleMotion.drawn(edge, 1f, 1f, appear = 1f, grabDip = 0f, snapPulse = 0f, releaseSquash = 0f)

    @Test fun idleHandlesKeepTheirRestingSize() {
        for (edge in 0..3) {
            assertEquals(ResizeHandleTarget(1f, 1f), ResizeHandleMotion.target(edge, null))
            val s = rest(edge)
            assertEquals(1f, s.scaleX, eps)
            assertEquals(1f, s.scaleY, eps)
        }
    }

    @Test fun grabbedHandleBecomesAPillAlongItsEdge() {
        val grabbed = ResizeHandleMotion.target(1, 1)
        assertTrue(grabbed.along > grabbed.across)
        assertTrue(grabbed.across > 1f)
        // Right edge: the edge runs vertically, so the pill is taller than it is wide.
        val right = ResizeHandleMotion.drawn(1, grabbed.along, grabbed.across, 1f, 0f, 0f, 0f)
        assertEquals(ResizeHandleMotion.GRABBED_ALONG, right.scaleY, eps)
        assertEquals(ResizeHandleMotion.GRABBED_ACROSS, right.scaleX, eps)
        // Bottom edge: the edge runs horizontally, so the pill is wider than it is tall.
        val bottom = ResizeHandleMotion.drawn(3, grabbed.along, grabbed.across, 1f, 0f, 0f, 0f)
        assertEquals(ResizeHandleMotion.GRABBED_ALONG, bottom.scaleX, eps)
        assertEquals(ResizeHandleMotion.GRABBED_ACROSS, bottom.scaleY, eps)
        // Left and top edges match right and bottom.
        assertEquals(right, ResizeHandleMotion.drawn(0, grabbed.along, grabbed.across, 1f, 0f, 0f, 0f))
        assertEquals(bottom, ResizeHandleMotion.drawn(2, grabbed.along, grabbed.across, 1f, 0f, 0f, 0f))
    }

    @Test fun otherHandlesStepBackWhileOneIsDragged() {
        assertEquals(ResizeHandleTarget(0.8f, 0.8f), ResizeHandleMotion.target(0, 3))
        assertEquals(ResizeHandleTarget(0.8f, 0.8f), ResizeHandleMotion.target(2, 1))
    }

    @Test fun grabDipShrinksTheHandleThenLetsItSpringUp() {
        val g = ResizeHandleMotion.target(1, 1)
        val dipped = ResizeHandleMotion.drawn(1, g.along, g.across, 1f, grabDip = 1f, snapPulse = 0f, releaseSquash = 0f)
        val settled = ResizeHandleMotion.drawn(1, g.along, g.across, 1f, grabDip = 0f, snapPulse = 0f, releaseSquash = 0f)
        assertEquals(settled.scaleX * (1f - ResizeHandleMotion.GRAB_DIP), dipped.scaleX, eps)
        assertEquals(settled.scaleY * (1f - ResizeHandleMotion.GRAB_DIP), dipped.scaleY, eps)
        // Still larger than rest once the dip is over.
        assertTrue(settled.scaleY > 1f)
    }

    @Test fun snapPulseStretchesOnlyAlongTheDrag() {
        val g = ResizeHandleMotion.target(0, 0)
        val calm = ResizeHandleMotion.drawn(0, g.along, g.across, 1f, 0f, snapPulse = 0f, releaseSquash = 0f)
        // Left edge is dragged horizontally: the pulse widens it and leaves its height alone.
        val left = ResizeHandleMotion.drawn(0, g.along, g.across, 1f, 0f, snapPulse = 1f, releaseSquash = 0f)
        assertEquals(calm.scaleX * (1f + ResizeHandleMotion.SNAP_PULSE), left.scaleX, eps)
        assertEquals(calm.scaleY, left.scaleY, eps)
        // Top edge is dragged vertically: the pulse heightens it and leaves its width alone.
        val topCalm = ResizeHandleMotion.drawn(2, g.along, g.across, 1f, 0f, 0f, 0f)
        val top = ResizeHandleMotion.drawn(2, g.along, g.across, 1f, 0f, snapPulse = 1f, releaseSquash = 0f)
        assertEquals(topCalm.scaleY * (1f + ResizeHandleMotion.SNAP_PULSE), top.scaleY, eps)
        assertEquals(topCalm.scaleX, top.scaleX, eps)
    }

    @Test fun releaseSquashShrinksTheHandleBeforeItSettles() {
        val squashed = ResizeHandleMotion.drawn(3, 1f, 1f, 1f, 0f, 0f, releaseSquash = 1f)
        assertEquals(1f - ResizeHandleMotion.RELEASE_SQUASH, squashed.scaleX, eps)
        assertEquals(1f - ResizeHandleMotion.RELEASE_SQUASH, squashed.scaleY, eps)
        assertEquals(rest(3), ResizeHandleMotion.drawn(3, 1f, 1f, 1f, 0f, 0f, releaseSquash = 0f))
    }

    @Test fun appearStillStartsAtFortyPercent() {
        val start = ResizeHandleMotion.drawn(1, 1f, 1f, appear = 0f, grabDip = 0f, snapPulse = 0f, releaseSquash = 0f)
        assertEquals(0.4f, start.scaleX, eps)
        assertEquals(0.4f, start.scaleY, eps)
    }

    @Test fun bouncesStaySubtle() {
        assertTrue(ResizeHandleMotion.GRAB_DIP in 0.05f..0.3f)
        assertTrue(ResizeHandleMotion.SNAP_PULSE in 0.05f..0.3f)
        assertTrue(ResizeHandleMotion.RELEASE_SQUASH in 0.05f..0.3f)
        // Out-of-range inputs are clamped, so a spring overshoot never flips the effect.
        val g = ResizeHandleMotion.target(1, 1)
        assertEquals(
            ResizeHandleMotion.drawn(1, g.along, g.across, 1f, 1f, 1f, 1f),
            ResizeHandleMotion.drawn(1, g.along, g.across, 1f, 3f, 3f, 3f),
        )
        assertEquals(
            ResizeHandleMotion.drawn(1, g.along, g.across, 1f, 0f, 0f, 0f),
            ResizeHandleMotion.drawn(1, g.along, g.across, 1f, -1f, -1f, -1f),
        )
    }
}
