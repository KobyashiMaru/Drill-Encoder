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
    fun `a rating of 64 is trusted and 63 is not`() {
        assertEquals(2f, distance(2f to 64, 2f to 64, 2f to 64), 0f)
        assertEquals(-1f, distance(2f to 64, 2f to 64, 2f to 63), 0f)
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

/** Joints of a person, all with a score of 0 until they are placed. Places are pixels divided by the focal length. */
private class Pose {
    val x = FloatArray(17)
    val y = FloatArray(17)
    val scores = FloatArray(17)

    fun put(joint: Int, x: Float, y: Float, score: Float = 0.9f) = apply {
        this.x[joint] = x
        this.y[joint] = y
        scores[joint] = score
    }

    /** A torso of [meters] seen from [distance], upright. */
    fun torso(meters: Float, distance: Float) = apply {
        put(5, -0.05f, 0f); put(6, 0.05f, 0f)
        put(11, -0.04f, meters / distance); put(12, 0.04f, meters / distance)
    }

    fun distance(count: Int = 17) = BodyDepth().distanceBySize(x, y, scores, count)
}

class BodySizeNormalTest {

    @Test
    fun `an adult's torso gives the distance`() {
        assertEquals(2f, Pose().torso(0.44f, 2f).distance(), 1e-4f)
        assertEquals(6f, Pose().torso(0.44f, 6f).distance(), 1e-4f)
    }

    @Test
    fun `each thigh and each shin gives the distance alone`() {
        for ((from, to) in listOf(11 to 13, 12 to 14, 13 to 15, 14 to 16)) {
            assertEquals("$from to $to", 3f, Pose().put(from, 0.1f, 0f).put(to, 0.1f, 0.42f / 3f).distance(), 1e-4f)
        }
    }

    @Test
    fun `the direction of a part does not matter`() {
        assertEquals(3f, Pose().put(11, 0.1f, 0.2f).put(13, 0.1f - 0.42f / 3f, 0.2f).distance(), 1e-4f)
        assertEquals(3f, Pose().put(11, 0f, 0f).put(13, 0.6f * 0.14f, 0.8f * 0.14f).distance(), 1e-4f)
    }

    @Test
    fun `a person who bends toward the camera is measured by the legs`() {
        // The torso looks four times shorter than it is
        val pose = Pose().torso(0.11f, 3f)
        pose.put(13, pose.x[11], pose.y[11] + 0.42f / 3f)
        assertEquals(3f, pose.distance(), 1e-4f)
    }

    @Test
    fun `a person who sits facing the camera is measured by the torso`() {
        val pose = Pose().torso(0.44f, 3f)
        pose.put(13, pose.x[11], pose.y[11] + 0.02f)
        assertEquals(3f, pose.distance(), 1e-4f)
    }

    @Test
    fun `with hidden hips the shoulders give the distance`() {
        assertEquals(3f, Pose().put(5, -0.06f, 0f).put(6, 0.06f, 0f).distance(), 1e-4f)
    }

    @Test
    fun `with hidden hips each upper arm gives the distance alone`() {
        assertEquals(3f, Pose().put(5, 0.1f, 0f).put(7, 0.1f, 0.29f / 3f).distance(), 1e-4f)
        assertEquals(3f, Pose().put(6, 0.1f, 0f).put(8, 0.1f, 0.29f / 3f).distance(), 1e-4f)
    }

    @Test
    fun `from the side the upper arm counts and not the narrow shoulders`() {
        assertEquals(3f, Pose().put(5, 0f, 0f).put(6, 0.02f, 0f).put(7, 0f, 0.29f / 3f).distance(), 1e-4f)
        assertEquals(3f, Pose().put(5, 0f, 0f).put(6, 0.12f, 0f).put(7, 0f, 0.02f).distance(), 1e-4f)
    }

    @Test
    fun `shoulders and arms do not overrule the torso or a leg`() {
        // The shoulders alone would say 0.36 m, and the arm 0.29 m
        val torso = Pose().put(5, -0.5f, 0f).put(6, 0.5f, 0f).put(7, -0.5f, 1f).put(11, -0.04f, 0.11f).put(12, 0.04f, 0.11f)
        assertEquals(4f, torso.distance(), 1e-4f)
        val leg = Pose().put(5, -0.5f, 0f).put(6, 0.5f, 0f).put(7, -0.5f, 1f).put(13, 0f, 0f).put(15, 0f, 0.14f)
        assertEquals(3f, leg.distance(), 1e-4f)
    }

    @Test
    fun `a child looks about half as far again`() {
        assertEquals(4.4f, Pose().torso(0.30f, 3f).distance(), 1e-3f)
    }
}

class BodySizeEdgeTest {

    @Test
    fun `half and one and a half times the size still match`() {
        val body = BodyDepth()
        for (meters in listOf(2f, 3f, 4f, 6f)) assertTrue("$meters m", body.matchesSize(meters, 4f))
        assertFalse(body.matchesSize(1.99f, 4f))
        assertFalse(body.matchesSize(6.01f, 4f))
    }

    @Test
    fun `nothing matches without a distance or a size`() {
        val body = BodyDepth()
        assertFalse(body.matchesSize(2f, -1f))
        assertFalse(body.matchesSize(-1f, 2f))
        assertFalse(body.matchesSize(-1f, -1f))
        assertFalse(body.matchesSize(2f, Float.NaN))
        assertFalse(body.matchesSize(Float.NaN, 2f))
    }

    @Test
    fun `without a visible part there is no distance`() {
        assertEquals(-1f, Pose().distance(), 0f)
        // Only the head, one shoulder, the other elbow and the wrists
        val pose = Pose().put(5, 0f, 0f).put(8, 0f, 0.1f).put(9, 0f, 0.2f).put(10, 0f, 0.2f)
        for (joint in 0..4) pose.put(joint, 0.01f * joint, -0.1f)
        assertEquals(-1f, pose.distance(), 0f)
    }

    @Test
    fun `a torso with a hidden corner does not count`() {
        // Without a hip the shoulders count instead, here 0.1 apart. Without a shoulder nothing is left
        for ((hidden, meters) in listOf(5 to -1f, 6 to -1f, 11 to 3.6f, 12 to 3.6f)) {
            val pose = Pose().torso(0.44f, 2f)
            pose.scores[hidden] = 0.5f
            assertEquals("joint $hidden", meters, pose.distance(), 1e-4f)
        }
    }

    @Test
    fun `an uncertain shoulder or elbow does not count`() {
        assertEquals(-1f, Pose().put(5, 0f, 0f).put(6, 0.12f, 0f, score = 0.5f).distance(), 0f)
        assertEquals(-1f, Pose().put(5, 0f, 0f).put(7, 0f, 0.1f, score = 0.5f).distance(), 0f)
        assertEquals(3f, Pose().put(5, 0f, 0f).put(6, 0.12f, 0f, score = 0.51f).distance(), 1e-4f)
    }

    @Test
    fun `a shoulder that is not a number does not hide the other arm`() {
        val pose = Pose().put(5, Float.NaN, 0f).put(6, 0f, 0f).put(7, 0f, 0.1f).put(8, 0f, 0.29f / 3f)
        assertEquals(3f, pose.distance(), 1e-4f)
    }

    @Test
    fun `a leg without length leaves the shoulders to count`() {
        assertEquals(3f, Pose().put(11, 0f, 0f).put(13, 0f, 0f).put(5, 0f, 0f).put(6, 0.12f, 0f).distance(), 1e-4f)
    }

    @Test
    fun `a leg with an uncertain joint does not count`() {
        assertEquals(-1f, Pose().put(11, 0f, 0f).put(13, 0f, 0.14f, score = 0.5f).distance(), 0f)
        assertEquals(3f, Pose().put(11, 0f, 0f).put(13, 0f, 0.14f, score = 0.51f).distance(), 1e-4f)
    }

    @Test
    fun `the left hip and the right knee are not a thigh`() {
        assertEquals(-1f, Pose().put(11, 0f, 0f).put(14, 0f, 0.14f).distance(), 0f)
    }

    @Test
    fun `joints on the same place give no distance`() {
        assertEquals(-1f, Pose().put(11, 0.1f, 0.1f).put(13, 0.1f, 0.1f).distance(), 0f)
    }

    @Test
    fun `places that are not a number give no distance`() {
        assertEquals(-1f, Pose().put(11, Float.NaN, 0f).put(13, 0f, 0.14f).distance(), 0f)
        assertEquals(3f, Pose().put(11, Float.NaN, 0f).put(13, 0f, 0.14f).put(12, 0f, 0f).put(14, 0f, 0.14f).distance(), 1e-4f)
    }

    @Test
    fun `a torso that is not a number does not hide the legs`() {
        val pose = Pose().torso(0.44f, 2f).put(5, Float.NaN, 0f)
        pose.put(14, pose.x[12], pose.y[12] + 0.14f)
        assertEquals(3f, pose.distance(), 1e-4f)
    }

    @Test
    fun `fewer joints than a person has are safe`() {
        assertEquals(-1f, Pose().torso(0.44f, 2f).distance(count = 16), 0f)
        assertEquals(-1f, BodyDepth().distanceBySize(FloatArray(0), FloatArray(0), FloatArray(0), 0), 0f)
    }
}
