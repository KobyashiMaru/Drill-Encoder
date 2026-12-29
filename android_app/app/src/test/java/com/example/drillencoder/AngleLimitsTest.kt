package com.example.drillencoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NO = AngleLimits.NEVER
private val limits = AngleLimits(floatArrayOf(NO, 5f, 6f, 7f), floatArrayOf(1f, 2f, 3f, 4f), floatArrayOf(NO, 4f, 5f, 6f, 13f, 15f), floatArrayOf(11f, 12f, 13f, 14f, 15f, 16f))

/** The largest "may be wrong by" that still passes, in steps of half a degree. */
private fun AngleLimits.limit(angle: BodyAngle, degrees: Float, side: Boolean) =
    (0..60).map { it / 2f }.lastOrNull { allows(angle, degrees, it, side) } ?: NO

class AngleLimitsNormalTest {
    @Test
    fun `each joint has its own limits`() {
        assertEquals(6f, limits.limit(BodyAngle.LEFT_ELBOW, 170f, false))
        assertEquals(3f, limits.limit(BodyAngle.LEFT_SHOULDER, 170f, false))
        assertEquals(13f, limits.limit(BodyAngle.LEFT_HIP, 170f, false))
        assertEquals(15f, limits.limit(BodyAngle.LEFT_KNEE, 170f, false))
    }

    @Test
    fun `left and right have the same`() {
        for ((left, right) in BodyAngle.all.chunked(2)) for (degrees in listOf(90f, 150f, 175f)) for (side in listOf(true, false)) {
            assertEquals(limits.limit(left, degrees, side), limits.limit(right, degrees, side))
        }
    }

    @Test
    fun `the view from the side has its own`() = assertEquals(15f, limits.limit(BodyAngle.RIGHT_HIP, 170f, true))

    @Test
    fun `hips and knees have three ranges`() {
        assertEquals(listOf(12f, 14f, 16f), listOf(100f, 150f, 170f).map { limits.limit(BodyAngle.LEFT_KNEE, it, true) })
    }

    @Test
    fun `elbows and shoulders have two ranges`() {
        assertEquals(listOf(5f, 7f, 7f), listOf(100f, 150f, 170f).map { limits.limit(BodyAngle.LEFT_ELBOW, it, true) })
    }

    @Test
    fun `no solution shows a bent hip from in front or behind`() {
        for (solution in Solution.values()) assertEquals(NO, solution.limits.limit(BodyAngle.LEFT_HIP, 100f, false))
    }

    @Test
    fun `every solution shows straight hips, and bent ones from the side`() {
        for (solution in Solution.values()) {
            assertTrue(solution.limits.limit(BodyAngle.LEFT_HIP, 175f, false) >= 5)
            assertTrue(solution.limits.limit(BodyAngle.LEFT_HIP, 175f, true) >= 5)
            assertTrue(solution.limits.limit(BodyAngle.LEFT_HIP, 100f, true) in 3f..5f)
        }
    }

    @Test
    fun `the angles belong to the right joints of the skeleton`() {
        assertEquals(listOf(7, 8, 5, 6, 11, 12, 13, 14), BodyAngle.all.map { it.keypoint })
    }

    @Test
    fun `each solution is found by its title`() {
        for (solution in Solution.values()) assertEquals(solution, Solution.named(solution.title))
        assertEquals(3, Solution.values().map { it.title }.distinct().size)
    }
}

class AngleLimitsEdgeTest {
    @Test
    fun `a limit itself still passes`() {
        assertTrue(limits.allows(BodyAngle.LEFT_HIP, 170f, 13f, false))
        assertFalse(limits.allows(BodyAngle.LEFT_HIP, 170f, 13.01f, false))
    }

    @Test
    fun `140 and 155 degrees belong to the range above`() {
        assertEquals(listOf(12f, 14f, 14f, 16f), listOf(139.9f, 140f, 154.9f, 155f).map { limits.limit(BodyAngle.LEFT_KNEE, it, true) })
    }

    @Test
    fun `never means never, however sure the model is`() = assertFalse(limits.allows(BodyAngle.LEFT_ELBOW, 90f, 0f, false))

    @Test
    fun `what is not a number is not shown`() {
        assertFalse(limits.allows(BodyAngle.LEFT_KNEE, 170f, Float.NaN, true))
        assertFalse(limits.allows(BodyAngle.LEFT_KNEE, 170f, Float.POSITIVE_INFINITY, true))
    }

    @Test
    fun `angles outside of the possible do not break it`() {
        for (degrees in listOf(-20f, 0f, 180f, 400f)) limits.allows(BodyAngle.LEFT_KNEE, degrees, 5f, true)
    }

    @Test
    fun `lists of the wrong length are refused`() {
        assertThrows(IllegalArgumentException::class.java) { AngleLimits(FloatArray(4), FloatArray(4), FloatArray(4), FloatArray(6)) }
        assertThrows(IllegalArgumentException::class.java) { AngleLimits(FloatArray(6), FloatArray(4), FloatArray(6), FloatArray(6)) }
    }

    @Test
    fun `an unknown title gives the best solution`() {
        for (title in listOf(null, "", "MiDaS")) assertEquals(Solution.LARGE_HRNET, Solution.named(title))
    }

    @Test
    fun `only YOLO looks at a gray frame and a wider part`() {
        for (solution in Solution.values()) {
            val yolo = solution.jointModel == Solution.FINDER
            assertEquals(if (yolo) 114 else 0, solution.background)
            assertEquals(if (yolo) 1.5f else 1.25f, solution.room)
        }
    }
}
