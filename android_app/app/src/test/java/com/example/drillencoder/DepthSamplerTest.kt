package com.example.drillencoder

import java.nio.ShortBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class DepthSamplerTest {

    private val width = 160
    private val height = 120
    private val pixels = ShortArray(width * height)
    private val sampler = DepthSampler()

    private fun put(x: Int, y: Int, millimeters: Int) {
        pixels[y * width + x] = millimeters.toShort()
    }

    private fun smoothed(x: Int, y: Int) =
        sampler.getSmoothedDepth(ShortBuffer.wrap(pixels), width, height, x, y)

    private fun spiral(x: Int, y: Int) =
        sampler.getSpiralDepth(ShortBuffer.wrap(pixels), width, height, x, y)

    @Test
    fun `the median ignores an outlier and missing pixels`() {
        put(79, 60, 2000)
        put(80, 60, 2100)
        put(81, 60, 7000)
        assertEquals(2.1f, smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `an even number of pixels gives the middle of the two`() {
        put(79, 60, 2000)
        put(81, 60, 2200)
        assertEquals(2.1f, smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `the median window is 3x3`() {
        put(82, 60, 2000)
        assertEquals(-1f, smoothed(80, 60), 0f)
    }

    @Test
    fun `the corners of the image are safe`() {
        put(0, 0, 1500)
        put(159, 119, 2500)
        assertEquals(1.5f, smoothed(0, 0), 1e-4f)
        assertEquals(2.5f, smoothed(159, 119), 1e-4f)
        assertEquals(-1f, spiral(159, 0), 0f)
    }

    @Test
    fun `a row does not run into the next one`() {
        put(0, 61, 2000)
        assertEquals(-1f, smoothed(159, 60), 0f)
    }

    @Test
    fun `no depth anywhere gives minus one`() {
        assertEquals(-1f, smoothed(80, 60), 0f)
        assertEquals(-1f, spiral(80, 60), 0f)
    }

    @Test
    fun `the spiral finds a pixel 7 px away on each side`() {
        for ((dx, dy) in listOf(7 to 0, -7 to 0, 0 to 7, 0 to -7, 7 to 7, -7 to -7)) {
            pixels.fill(0)
            put(80 + dx, 60 + dy, 3000)
            assertEquals("offset $dx, $dy", 3f, spiral(80, 60), 1e-4f)
        }
    }

    @Test
    fun `the spiral takes the nearer pixel`() {
        put(83, 60, 3000)
        put(75, 60, 5000)
        assertEquals(3f, spiral(80, 60), 1e-4f)
    }

    @Test
    fun `depth uses all 16 bits`() {
        for (millimeters in listOf(1, 8191, 8192, 9000, 32768, 65535)) {
            put(80, 60, millimeters)
            assertEquals(millimeters / 1000f, smoothed(80, 60), 1e-3f)
            assertEquals(millimeters / 1000f, spiral(83, 60), 1e-3f)
        }
    }

    @Test
    fun `the median sorts far depth after near depth`() {
        put(79, 60, 2000)
        put(80, 60, 3000)
        put(81, 60, 40000)
        assertEquals(3f, smoothed(80, 60), 1e-4f)
    }

    // This describes a known gap. Change it together with the fix.

    @Test
    fun `TD-2 the spiral misses a pixel 10 px away`() {
        put(90, 60, 3000)
        assertEquals(-1f, spiral(80, 60), 0f)
    }
}
