package com.example.drillencoder

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A raw depth image whose warmup zones can be filled one by one. */
private class Zones(val width: Int = 160, val height: Int = 120) {
    val pixels = ShortArray(width * height)
    val center = Pair(width / 2, height / 2)
    val corners = listOf(Pair(25, 25), Pair(width - 25, 25), Pair(25, height - 25), Pair(width - 25, height - 25))

    /** Gives the first [count] pixels of a zone a depth, row by row. */
    fun fill(zone: Pair<Int, Int>, count: Int = 51 * 51, millimeters: Int = 2000) = apply {
        var left = count
        for (y in zone.second - 25..zone.second + 25) for (x in zone.first - 25..zone.first + 25) {
            if (left > 0 && x in 0 until width && y in 0 until height) {
                pixels[y * width + x] = millimeters.toShort()
                left--
            }
        }
    }

    fun fillAll(millimeters: Int = 2000) = apply { pixels.fill(millimeters.toShort()) }
    fun isDone() = Warmup.isDone(ShortBuffer.wrap(pixels), width, height)
}

class WarmupNormalTest {

    @Test
    fun `an image full of depth is done`() = assertTrue(Zones().fillAll().isDone())

    @Test
    fun `an image without depth is not done`() = assertFalse(Zones().isDone())

    @Test
    fun `the center and any two corners are enough`() {
        for (first in 0..3) for (second in first + 1..3) {
            val zones = Zones()
            zones.fill(zones.center).fill(zones.corners[first]).fill(zones.corners[second])
            assertTrue("corners $first and $second", zones.isDone())
        }
    }

    @Test
    fun `the center and one corner are not enough`() {
        for (corner in 0..3) {
            val zones = Zones()
            assertFalse("corner $corner", zones.fill(zones.center).fill(zones.corners[corner]).isDone())
        }
    }

    @Test
    fun `the center alone is not enough`() {
        val zones = Zones()
        assertFalse(zones.fill(zones.center).isDone())
    }

    @Test
    fun `four corners without the center are not enough`() {
        val zones = Zones()
        zones.corners.forEach { zones.fill(it) }
        assertFalse(zones.isDone())
    }

    @Test
    fun `depth in scattered pixels counts by its share`() {
        for ((share, expected) in listOf(0.2f to false, 0.3f to false, 0.5f to true, 0.8f to true)) {
            val random = Random(4)
            val zones = Zones()
            for (i in zones.pixels.indices) if (random.nextFloat() < share) zones.pixels[i] = 2000
            assertEquals("$share", expected, zones.isDone())
        }
    }

    @Test
    fun `depth outside the zones does not count`() {
        val zones = Zones().fillAll()
        (zones.corners + zones.center).forEach { zones.fill(it, millimeters = 0) }
        assertFalse(zones.isDone())
    }

    @Test
    fun `a larger depth image uses its own center and corners`() {
        val zones = Zones(640, 480)
        zones.fill(zones.center).fill(zones.corners[1]).fill(zones.corners[2])
        assertTrue(zones.isDone())
        assertFalse(Zones(640, 480).fill(Pair(80, 60)).fill(Pair(25, 25)).fill(Pair(135, 25)).isDone())
    }

    @Test
    fun `random images are the same as on main below 8192 mm`() {
        val random = Random(6)
        val answers = mutableSetOf<Boolean>()
        repeat(400) {
            val zones = Zones(100 + random.nextInt(100), 100 + random.nextInt(100))
            // Shares around the threshold, different for each block of the image
            val shares = FloatArray(16) { 0.2f + random.nextFloat() * 0.5f }
            for (y in 0 until zones.height) for (x in 0 until zones.width) {
                val share = shares[y * 4 / zones.height * 4 + x * 4 / zones.width]
                if (random.nextFloat() < share) zones.pixels[y * zones.width + x] = (1 + random.nextInt(8191)).toShort()
            }
            val image = MainReference.DepthImage(ShortBuffer.wrap(zones.pixels), zones.width, zones.height)
            val expected = MainReference().checkRobustWarmup(image)
            assertEquals("image $it", expected, zones.isDone())
            answers += expected
        }
        assertEquals("the images must cover both answers", setOf(true, false), answers)
    }
}

class WarmupEdgeTest {

    @Test
    fun `a zone needs more than 40 percent of its pixels`() {
        // 40% of 51 x 51 are 1040.4 pixels
        for ((count, expected) in listOf(1040 to false, 1041 to true)) {
            val zones = Zones(300, 300)
            zones.fill(zones.center, count).fill(zones.corners[0]).fill(zones.corners[1])
            assertEquals("$count pixels", expected, zones.isDone())
        }
    }

    @Test
    fun `corners need the same number of pixels as the center`() {
        for ((count, expected) in listOf(1040 to false, 1041 to true)) {
            val zones = Zones(300, 300)
            zones.fill(zones.center).fill(zones.corners[0]).fill(zones.corners[3], count)
            assertEquals("$count pixels", expected, zones.isDone())
        }
    }

    @Test
    fun `the corner at the end of the image passes although one row and column are cut off`() {
        val zones = Zones()
        assertTrue(zones.fill(zones.center).fill(zones.corners[3]).fill(zones.corners[0]).isDone())
    }

    @Test
    fun `depth from 1 mm to 65535 mm counts`() {
        for (millimeters in listOf(1, 8191, 8193, 32768, 65535)) {
            assertTrue("$millimeters mm", Zones().fillAll(millimeters).isDone())
        }
    }

    @Test
    fun `multiples of 8192 mm count, unlike on main`() {
        // main reads only 13 bits, so 8192 looks like 0 there. TD-1 fixed that
        val zones = Zones().fillAll(8192)
        assertTrue(zones.isDone())
        val image = MainReference.DepthImage(ShortBuffer.wrap(zones.pixels), zones.width, zones.height)
        assertFalse(MainReference().checkRobustWarmup(image))
    }

    @Test
    fun `an image smaller than a zone is never done and does not throw`() {
        for ((width, height) in listOf(1 to 1, 10 to 10, 32 to 32)) {
            assertFalse("$width x $height", Zones(width, height).fillAll().isDone())
        }
    }

    @Test
    fun `an empty image is not done`() = assertFalse(Zones(0, 0).isDone())

    @Test
    fun `an image as large as one zone works`() = assertTrue(Zones(51, 51).fillAll().isDone())

    @Test
    fun `an upright depth image works`() {
        val zones = Zones(120, 160)
        assertTrue(zones.fill(zones.center).fill(zones.corners[2]).fill(zones.corners[3]).isDone())
    }

    @Test
    fun `the position of the buffer does not matter and stays`() {
        val zones = Zones().fillAll()
        val buffer = ShortBuffer.wrap(zones.pixels)
        buffer.position(5000)
        assertTrue(Warmup.isDone(buffer, zones.width, zones.height))
        assertEquals(5000, buffer.position())
    }

    @Test
    fun `a read only buffer as ARCore gives it works, and nothing is written`() {
        val bytes = ByteBuffer.allocateDirect(160 * 120 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 160 * 120) bytes.putShort(i * 2, 2000)
        assertTrue(Warmup.isDone(bytes.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(), 160, 120))

        val zones = Zones().fillAll()
        val before = zones.pixels.clone()
        zones.isDone()
        assertArrayEquals(before, zones.pixels)
    }

    @Test
    fun `a buffer that is too short throws, which the frame loop catches`() {
        assertThrows(IndexOutOfBoundsException::class.java) {
            Warmup.isDone(ShortBuffer.wrap(ShortArray(100)), 160, 120)
        }
    }
}
