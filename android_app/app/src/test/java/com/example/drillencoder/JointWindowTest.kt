package com.example.drillencoder

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MS = 1_000_000L
private const val T = 27
private val UP = floatArrayOf(0f, 1f, 0f)

/** Joints of a person who stands in the middle and is [size] pixels tall. The 5 joints of the face come first. */
private fun standing(x: Float = 240f, size: Float = 300f, half: Float = 40f, sure: Float = 0.9f): FloatArray {
    val heights = floatArrayOf(0f, 0.2f, 0.4f, 0.45f, 0.7f, 0.95f) // shoulders, elbows, wrists, hips, knees, ankles
    val all = FloatArray(17 * 3)
    for (j in 0 until 12) {
        all[3 * (j + 5)] = x + if (j % 2 == 0) half else -half
        all[3 * (j + 5) + 1] = 170f + size * heights[j / 2]
        all[3 * (j + 5) + 2] = sure
    }
    return all
}

private fun JointWindow.show(joints: FloatArray, ms: Long) = add(joints, ms * MS, 500f, 240f, 320f)
private fun JointWindow.numbers(up: FloatArray = UP, height: Float = 1.3f) = FloatArray(T * values).also { write(up, height, it) }

/** Place of the left shoulder in each picture, compared with the middle picture: enough to see which pictures the window holds. */
private fun JointWindow.places() = numbers().let { n -> List(T) { t -> n[t * values] * 0.95f * 300 - 40 } }

/** One line of `angles_golden.csv`, which the Mac wrote with the code of the training. */
class Golden(line: String) {
    private val parts = line.split(";").map { part -> part.split(" ").map { it.toFloat() }.toFloatArray() }
    val up = parts[0]
    val height = parts[1][0]
    val joints = List(T) { t -> parts[2].copyOfRange(t * 36, (t + 1) * 36) }
    val numbers = parts[3]

    companion object {
        val all = File("src/androidTest/assets/angles_golden.csv").readLines().filter { it.isNotBlank() && it[0] != '#' }.map { Golden(it) }
    }
}

class JointWindowNormalTest {
    private val window = JointWindow(T)

    @Test
    fun `the numbers are those of the training`() {
        assertEquals(8, Golden.all.size)
        for (golden in Golden.all) {
            window.clear()
            golden.joints.forEachIndexed { t, row -> window.add(FloatArray(15) + row, t * JointWindow.STEP, 1f, 0f, 0f) }
            val numbers = window.numbers(golden.up, golden.height)
            listOf(0, 13, 26).forEachIndexed { i, t ->
                for (k in 0 until 99) {
                    val expected = golden.numbers[i * 99 + k]
                    assertEquals("picture $t, value $k", expected, numbers[t * 99 + k], max(2e-3f, abs(expected) * 2e-3f))
                }
            }
        }
    }

    @Test
    fun `twelve joints make 99 values`() {
        assertEquals(99, window.values)
        assertEquals(12, JointWindow.jointsFor(99))
    }

    @Test
    fun `a model with more joints needs no other code`() {
        assertEquals(14, JointWindow.jointsFor(JointWindow.values(14)))
        val more = JointWindow(T, 14)
        more.add(standing() + FloatArray(6) { 0.5f }, 0, 500f, 240f, 320f)
        assertTrue(more.numbers().all { it.isFinite() })
    }

    @Test
    fun `the first picture stands for all before it`() {
        window.show(standing(), 0)
        val numbers = window.numbers()
        for (t in 1 until T) for (k in 0 until 99) assertEquals(numbers[k], numbers[t * 99 + k], 0f)
    }

    @Test
    fun `pictures come in with the oldest first`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), t * 67L)
        val places = window.places()
        for (t in 1 until T) assertEquals(1f, places[t] - places[t - 1], 0.01f)
    }

    @Test
    fun `the oldest pictures drop out`() {
        for (t in 0 until 60) window.show(standing(x = 240f + t), t * 67L)
        val places = window.places()
        assertEquals(26f, places.last() - places.first(), 0.05f)
    }

    @Test
    fun `a missed picture is filled with the one before`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), t * 67L)
        window.show(standing(x = 240f + 29), 29 * 67L) // two are missing
        val places = window.places()
        assertEquals(0f, places[24] - places[23], 0.01f)
        assertEquals(0f, places[25] - places[24], 0.01f)
        assertEquals(3f, places[26] - places[25], 0.05f)
    }

    @Test
    fun `size and place in the picture do not change the shape`() {
        window.show(standing(), 0)
        val one = window.numbers()
        window.clear()
        window.show(standing(x = 300f, size = 150f, half = 20f), 0)
        val other = window.numbers()
        for (k in 0 until 60) assertEquals(one[k], other[k], 0.001f)
    }

    @Test
    fun `from in front and from the side`() {
        window.show(standing(half = 40f), 0)
        assertFalse(window.fromSide())
        window.show(standing(half = 6f), 67)
        assertTrue(window.fromSide())
    }

    @Test
    fun `feet on the floor give the distance`() {
        // The ankles are 0.09 m high. At 5 m and with the phone at 1.3 m they are 1.21 / 5 focal lengths below the middle
        val all = standing()
        for (j in 15..16) all[3 * j + 1] = 320 + 500 * 1.21f / 5
        window.show(all, 0)
        assertEquals(1 / 5f, window.numbers()[68 + 29], 0.001f)
    }
}

class JointWindowEdgeTest {
    private val window = JointWindow(T)

    @Test
    fun `after a long gap the past is forgotten`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), t * 67L)
        window.show(standing(x = 300f), 26 * 67L + 600)
        for (place in window.places()) assertEquals(0f, place, 0.01f)
    }

    @Test
    fun `half a second is not a long gap`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), t * 67L)
        window.show(standing(x = 300f), 26 * 67L + 490)
        assertTrue(window.places().first() != 0f)
    }

    @Test
    fun `a clock that goes back starts again`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), 5000 + t * 67L)
        window.show(standing(x = 300f), 10)
        for (place in window.places()) assertEquals(0f, place, 0.01f)
    }

    @Test
    fun `clear starts again`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), t * 67L)
        window.clear()
        window.show(standing(x = 300f), T * 67L)
        for (place in window.places()) assertEquals(0f, place, 0.01f)
    }

    @Test
    fun `pictures that come a little too early count one by one`() {
        for (t in 0 until T) window.show(standing(x = 240f + t), t * 30L)
        val places = window.places()
        assertEquals(26f, places.last() - places.first(), 0.05f)
    }

    @Test
    fun `all joints on one point give numbers`() {
        window.show(FloatArray(51) { if (it % 3 == 2) 0.9f else 100f }, 0)
        assertTrue(window.numbers().all { it.isFinite() })
        window.fromSide() // must not divide by zero
    }

    @Test
    fun `feet over the horizon give numbers`() {
        val all = standing()
        for (j in 15..16) all[3 * j + 1] = 10f
        window.show(all, 0)
        assertTrue(window.numbers().all { it.isFinite() })
    }

    @Test
    fun `a phone on the floor and one that looks straight down give numbers`() {
        window.show(standing(), 0)
        assertTrue(window.numbers(height = 0f).all { it.isFinite() })
        assertTrue(window.numbers(up = floatArrayOf(0f, 0f, 1f)).all { it.isFinite() })
    }

    @Test
    fun `a number of values that fits no model is refused`() {
        for (values in listOf(68, 98, 100, 15)) assertThrows(IllegalArgumentException::class.java) { JointWindow.jointsFor(values) }
    }

    @Test
    fun `writing twice gives the same`() {
        for (t in 0 until 40) window.show(standing(x = 240f + t), t * 67L)
        assertArrayEquals(window.numbers(), window.numbers(), 0f)
    }
}
