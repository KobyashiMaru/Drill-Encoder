package com.example.drillencoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GOOD = 255
private const val BAD = 0
private const val SECOND = 1_000_000_000L

/** The distance of a body whose joints are given as pairs of meters and rating. */
private fun distance(vararg joints: Pair<Float, Int>, body: BodyDepth = BodyDepth()) = body.distance(
    FloatArray(joints.size) { joints[it].first }, IntArray(joints.size) { joints[it].second }, joints.size)

class BodyDepthNormalTest {
    private val body = BodyDepth()

    @Test
    fun `the body is at the middle of the trusted joints`() {
        assertEquals(2.1f, distance(2f to GOOD, 2.1f to GOOD, 2.6f to GOOD), 1e-6f)
    }

    @Test
    fun `an even number of trusted joints gives the middle of the two`() {
        assertEquals(2.2f, distance(2f to GOOD, 2.1f to GOOD, 2.3f to GOOD, 2.6f to GOOD), 1e-6f)
    }

    @Test
    fun `joints with a bad rating do not count`() {
        assertEquals(2.1f, distance(0.3f to BAD, 12f to BAD, 2f to GOOD, 11f to BAD, 2.1f to GOOD, 2.2f to GOOD), 1e-6f)
    }

    @Test
    fun `one trusted joint on the wall does not move the body`() {
        assertEquals(2.1f, distance(2f to GOOD, 5f to GOOD, 2.1f to GOOD, 1.9f to GOOD, 2.2f to GOOD), 1e-6f)
    }

    @Test
    fun `the order of the joints does not matter`() {
        assertEquals(distance(2f to GOOD, 3f to GOOD, 2.5f to GOOD), distance(3f to GOOD, 2.5f to GOOD, 2f to GOOD), 0f)
    }

    @Test
    fun `a stretched arm fits the body`() {
        assertTrue(body.fits(1.2f, 2f))
        assertTrue(body.fits(2.8f, 2f))
    }

    @Test
    fun `the wall and the phone's own hand do not fit the body`() {
        assertFalse(body.fits(4f, 2f))
        assertFalse(body.fits(0.27f, 2f))
    }

    @Test
    fun `the values of TD-25 give no body, because none was trusted`() {
        val seen = floatArrayOf(0.41f, 1.43f, 2.33f, 0.35f, 12.37f, 1.04f, 0.35f, 2.45f, 0.27f, 10.59f, 6.26f)
        assertEquals(-1f, body.distance(seen, IntArray(seen.size), seen.size), 0f)
    }

    @Test
    fun `depth from a moment ago is fresh and depth from 12 s ago is not`() {
        assertTrue(body.isFresh(frameTime = 60 * SECOND, depthTime = 60 * SECOND - SECOND / 10))
        assertFalse(body.isFresh(frameTime = 60 * SECOND, depthTime = 48 * SECOND))
    }
}

class BodyDepthEdgeTest {
    private val body = BodyDepth()

    @Test
    fun `two trusted joints are not enough`() {
        assertEquals(-1f, distance(2f to GOOD, 2f to GOOD, 2f to BAD, 2f to BAD), 0f)
    }

    @Test
    fun `a rating of 128 is trusted and 127 is not`() {
        assertEquals(2f, distance(2f to 128, 2f to 128, 2f to 128), 0f)
        assertEquals(-1f, distance(2f to 128, 2f to 128, 2f to 127), 0f)
    }

    @Test
    fun `a joint without depth is not trusted, whatever its rating`() {
        assertEquals(-1f, distance(0f to GOOD, -1f to GOOD, 2f to GOOD, 2f to GOOD), 0f)
    }

    @Test
    fun `no joints give no body`() {
        assertEquals(-1f, distance(), 0f)
    }

    @Test
    fun `nothing fits when there is no body`() {
        assertFalse(body.fits(2f, -1f))
        assertFalse(body.fits(0.5f, -1f))
    }

    @Test
    fun `a missing depth never fits`() {
        assertFalse(body.fits(0f, 0.5f))
        assertFalse(body.fits(-1f, 0.5f))
        assertFalse(body.fits(Float.NaN, 2f))
    }

    @Test
    fun `one meter still fits and more does not`() {
        assertTrue(body.fits(3f, 2f))
        assertTrue(body.fits(1f, 2f))
        assertFalse(body.fits(3.01f, 2f))
        assertFalse(body.fits(0.99f, 2f))
    }

    @Test
    fun `more joints than usual work, and the next person starts fresh`() {
        assertEquals(4f, body.distance(FloatArray(40) { 4f }, IntArray(40) { GOOD }, 40), 0f)
        assertEquals(2f, distance(2f to GOOD, 2f to GOOD, 2f to GOOD, body = body), 0f)
        assertEquals(-1f, distance(2f to GOOD, 2f to GOOD, body = body), 0f)
    }

    @Test
    fun `values behind the count are ignored`() {
        assertEquals(-1f, body.distance(FloatArray(17) { 2f }, IntArray(17) { GOOD }, 2), 0f)
    }

    @Test
    fun `depth of exactly 1 s is still fresh`() {
        assertTrue(body.isFresh(60 * SECOND, 59 * SECOND))
        assertFalse(body.isFresh(60 * SECOND, 59 * SECOND - 1))
    }

    @Test
    fun `depth newer than the picture is fresh`() {
        assertTrue(body.isFresh(60 * SECOND, 61 * SECOND))
    }

    @Test
    fun `an image without a time is not fresh`() {
        assertFalse(body.isFresh(60 * SECOND, 0))
    }
}
