package com.example.drillencoder

import java.nio.ByteBuffer
import java.nio.ShortBuffer
import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Test

/** A raw depth image that starts without measurements. */
private class DepthScene(val width: Int = 160, val height: Int = 120) {
    val pixels = ShortArray(width * height)
    val buffer: ShortBuffer = ShortBuffer.wrap(pixels)
    private val sampler = DepthSampler()

    fun put(x: Int, y: Int, millimeters: Int) {
        pixels[y * width + x] = millimeters.toShort()
    }

    fun smoothed(x: Int, y: Int) = sampler.getSmoothedDepth(buffer, width, height, x, y)
    fun spiral(x: Int, y: Int) = sampler.getSpiralDepth(buffer, width, height, x, y)

    /** Fills a share of the image with random depth up to [maximum] millimeters. */
    fun fill(random: Random, share: Float, maximum: Int) {
        for (i in pixels.indices) {
            pixels[i] = if (random.nextFloat() < share) (1 + random.nextInt(maximum)).toShort() else 0
        }
    }

    fun hasDepthWithin(radius: Int, cx: Int, cy: Int) =
        (cy - radius..cy + radius).any { y ->
            (cx - radius..cx + radius).any { x ->
                x in 0 until width && y in 0 until height && pixels[y * width + x] != 0.toShort()
            }
        }
}

class DepthSamplerNormalTest {
    private val scene = DepthScene()

    @Test
    fun `a flat surface gives its distance in meters`() {
        scene.pixels.fill(2500)
        assertEquals(2.5f, scene.smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `the median of a full window is its fifth value`() {
        val values = listOf(2900, 2100, 2700, 2300, 2500, 2400, 2600, 2200, 2800)
        values.forEachIndexed { i, mm -> scene.put(79 + i % 3, 59 + i / 3, mm) }
        assertEquals(2.5f, scene.smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `the median ignores an outlier and missing pixels`() {
        scene.put(79, 60, 2000)
        scene.put(80, 60, 2100)
        scene.put(81, 60, 7000)
        assertEquals(2.1f, scene.smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `an even number of pixels gives the middle of the two`() {
        scene.put(79, 60, 2000)
        scene.put(81, 60, 2200)
        assertEquals(2.1f, scene.smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `a single valid pixel in the window is enough`() {
        scene.put(81, 61, 1800)
        assertEquals(1.8f, scene.smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `the spiral uses the median when the window has depth`() {
        scene.put(79, 60, 2000)
        scene.put(80, 60, 2100)
        scene.put(81, 60, 7000)
        assertEquals(2.1f, scene.spiral(80, 60), 1e-4f)
    }

    @Test
    fun `the spiral takes the nearer pixel`() {
        scene.put(83, 60, 3000)
        scene.put(75, 60, 5000)
        assertEquals(3f, scene.spiral(80, 60), 1e-4f)
    }

    @Test
    fun `the spiral covers 7 px on each side and nothing more`() {
        for (dy in -20..20) for (dx in -20..20) {
            scene.pixels.fill(0)
            scene.put(80 + dx, 60 + dy, 3000)
            val expected = if (maxOf(abs(dx), abs(dy)) <= 7) 3f else -1f
            assertEquals("offset $dx, $dy", expected, scene.spiral(80, 60), 1e-4f)
        }
    }

    @Test
    fun `a larger depth image works the same`() {
        val large = DepthScene(640, 480)
        large.put(600, 400, 4000)
        assertEquals(4f, large.smoothed(601, 401), 1e-4f)
        assertEquals(4f, large.spiral(605, 396), 1e-4f)
    }

    @Test
    fun `the median is the same as on main below 8192 mm`() {
        val random = Random(2)
        val reference = MainReference()
        for (share in listOf(0.02f, 0.2f, 0.6f, 1f)) {
            scene.fill(random, share, maximum = 8191)
            val image = MainReference.DepthImage(scene.buffer, scene.width, scene.height)
            for (y in 0 until scene.height) for (x in 0 until scene.width) {
                assertEquals("$share at $x, $y", reference.getSmoothedDepth(image, x, y), scene.smoothed(x, y), 0f)
            }
        }
    }

    @Test
    fun `the spiral is the same as on main when there is depth within 7 px`() {
        val random = Random(3)
        val reference = MainReference()
        for (share in listOf(0.002f, 0.01f, 0.05f)) {
            scene.fill(random, share, maximum = 8191)
            val image = MainReference.DepthImage(scene.buffer, scene.width, scene.height)
            for (y in 0 until scene.height) for (x in 0 until scene.width) {
                val expected = if (scene.hasDepthWithin(7, x, y)) reference.getSpiralDepth(image, x, y) else -1f
                assertEquals("$share at $x, $y", expected, scene.spiral(x, y), 0f)
            }
        }
    }
}

class DepthSamplerEdgeTest {
    private val scene = DepthScene()

    @Test
    fun `no depth anywhere gives minus one`() {
        assertEquals(-1f, scene.smoothed(80, 60), 0f)
        assertEquals(-1f, scene.spiral(80, 60), 0f)
    }

    @Test
    fun `the four corners of the image are safe`() {
        scene.put(0, 0, 1500)
        scene.put(159, 119, 2500)
        assertEquals(1.5f, scene.smoothed(0, 0), 1e-4f)
        assertEquals(2.5f, scene.smoothed(159, 119), 1e-4f)
        assertEquals(-1f, scene.spiral(159, 0), 0f)
        assertEquals(-1f, scene.spiral(0, 119), 0f)
    }

    @Test
    fun `the window does not run into the next row`() {
        scene.put(0, 61, 2000)
        assertEquals(-1f, scene.smoothed(159, 60), 0f)
    }

    @Test
    fun `the spiral does not run into the next row`() {
        scene.put(3, 61, 2000)
        assertEquals(-1f, scene.spiral(157, 60), 0f)
    }

    @Test
    fun `a pixel just outside the window does not count`() {
        scene.put(82, 60, 2000)
        assertEquals(-1f, scene.smoothed(80, 60), 0f)
    }

    @Test
    fun `depth uses all 16 bits`() {
        for (millimeters in listOf(1, 8191, 8192, 9000, 32767, 32768, 65535)) {
            scene.put(80, 60, millimeters)
            assertEquals(millimeters / 1000f, scene.smoothed(80, 60), 1e-3f)
            assertEquals(millimeters / 1000f, scene.spiral(83, 60), 1e-3f)
        }
    }

    @Test
    fun `the median sorts far depth after near depth`() {
        scene.put(79, 60, 2000)
        scene.put(80, 60, 3000)
        scene.put(81, 60, 40000)
        assertEquals(3f, scene.smoothed(80, 60), 1e-4f)
    }

    @Test
    fun `an image of one pixel works`() {
        val tiny = DepthScene(1, 1)
        assertEquals(-1f, tiny.spiral(0, 0), 0f)
        tiny.put(0, 0, 700)
        assertEquals(0.7f, tiny.smoothed(0, 0), 1e-4f)
        assertEquals(0.7f, tiny.spiral(0, 0), 1e-4f)
    }

    @Test
    fun `values of the previous lookup do not leak into the next`() {
        for (y in 59..61) for (x in 79..81) scene.put(x, y, 9000)
        scene.smoothed(80, 60)
        scene.put(20, 20, 1000)
        assertEquals(1f, scene.smoothed(20, 20), 1e-4f)
    }

    @Test
    fun `a lookup does not move the buffer`() {
        scene.put(80, 60, 2000)
        scene.buffer.position(5)
        scene.smoothed(80, 60)
        scene.spiral(80, 60)
        assertEquals(5, scene.buffer.position())
    }
}

class ConfidenceTest {
    private val sampler = DepthSampler()

    /** An image of 8x6 ratings, with [padding] unused bytes of 255 at the end of each row. */
    private fun rate(x: Int, y: Int, padding: Int = 0, rating: (Int, Int) -> Int): Int {
        val row = 8 + padding
        val buffer = ByteBuffer.wrap(ByteArray(row * 6) { (if (it % row < 8) rating(it % row, it / row) else 255).toByte() })
        return sampler.getConfidence(buffer, row, 8, 6, x, y)
    }

    @Test
    fun `the rating is the middle of the nine pixels`() {
        assertEquals(40, rate(3, 3) { x, y -> if (x in 2..4 && y in 2..4) (x - 2 + (y - 2) * 3) * 10 else 255 })
    }

    @Test
    fun `ratings above 127 are not negative`() {
        assertEquals(255, rate(3, 3) { _, _ -> 255 })
        assertEquals(128, rate(3, 3) { _, _ -> 128 })
    }

    @Test
    fun `pixels without depth pull the rating down`() {
        assertEquals(0, rate(3, 3) { x, _ -> if (x == 3) 255 else 0 })
    }

    @Test
    fun `unused bytes at the end of a row are skipped`() {
        assertEquals(7, rate(3, 4, padding = 5) { x, y -> if (x in 2..4 && y in 3..5) 7 else 200 })
        assertEquals(9, rate(7, 5, padding = 5) { _, _ -> 9 })
    }

    @Test
    fun `at a corner only the pixels of the image count`() {
        assertEquals(25, rate(0, 0) { x, y -> if (x < 2 && y < 2) (x + y * 2) * 10 + 10 else 255 })
        assertEquals(50, rate(7, 5) { x, y -> if (x > 5 && y > 3) 50 else 255 })
    }

    @Test
    fun `a pixel outside the image has no rating`() {
        assertEquals(0, rate(20, 3) { _, _ -> 255 })
        assertEquals(0, rate(3, -9) { _, _ -> 255 })
    }

    @Test
    fun `a rating does not change the next depth lookup`() {
        rate(3, 3) { _, _ -> 255 }
        val depth = ShortBuffer.wrap(ShortArray(48) { if (it == 27) 2000 else 0 })
        assertEquals(2f, sampler.getSmoothedDepth(depth, 8, 6, 3, 3), 1e-6f)
    }
}
