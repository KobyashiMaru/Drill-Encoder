package com.example.drillencoder

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val G = 9.81f
private fun up(x: Float, y: Float, z: Float, rotation: Int) = FloatArray(3).also { CameraGeometry.up(floatArrayOf(x, y, z), rotation, it) }
private fun point(x: Float, y: Float) = Person(listOf(Keypoint(x, y, .9f)))
private fun Person.xy() = floatArrayOf(keypoints[0].x, keypoints[0].y)
private const val MS = 1_000_000L

class CameraGeometryNormalTest {
    @Test
    fun `in every position of the phone, up is up in the upright picture`() {
        // What the sensor gives when the top of the phone points up, left, down and right
        val held = listOf(floatArrayOf(0f, G, 0f), floatArrayOf(G, 0f, 0f), floatArrayOf(0f, -G, 0f), floatArrayOf(-G, 0f, 0f))
        held.forEachIndexed { rotation, g -> assertArrayEquals("rotation $rotation", floatArrayOf(0f, 1f, 0f), up(g[0], g[1], g[2], rotation), 1e-6f) }
    }

    @Test
    fun `a phone that looks down has up behind it`() {
        val tilted = up(0f, G * .866f, G * .5f, 0)
        assertArrayEquals(floatArrayOf(0f, .866f, .5f), tilted, 1e-3f)
    }

    @Test
    fun `a phone that leans to its right has up on its left`() {
        // Turned a little clockwise: its right side points down
        assertTrue(up(-1f, 9.7f, 0f, 0)[0] < 0)
        // The same in both landscape positions
        assertTrue(up(9.7f, 1f, 0f, 1)[0] < 0)
        assertTrue(up(-9.7f, -1f, 0f, 3)[0] < 0)
    }

    @Test
    fun `focal length of a Pixel 8`() {
        // 6.9 mm, sensor 9.8 mm wide with 4080 pixels
        assertEquals(450f, CameraGeometry.focalPixels(6.9f, 9.8f, 4080, 4080, 3072, 640, 480), 1f)
    }

    @Test
    fun `half of the picture size gives half of the focal length`() {
        val large = CameraGeometry.focalPixels(6.9f, 9.8f, 4080, 4080, 3072, 1280, 960)
        assertEquals(large / 2, CameraGeometry.focalPixels(6.9f, 9.8f, 4080, 4080, 3072, 640, 480), .01f)
    }

    @Test
    fun `a wide picture is cut from the full width`() {
        assertEquals(1280 * 6.9f / 9.8f, CameraGeometry.focalPixels(6.9f, 9.8f, 4080, 4080, 3072, 1280, 720), 1f)
    }

    @Test
    fun `every second picture of a camera with 30 a second`() {
        val pace = Pace()
        var taken = 0
        for (i in 0 until 300) if (pace.isDue(i * 1_000_000_000L / 30)) { pace.taken(i * 1_000_000_000L / 30); taken++ }
        assertEquals(150, taken)
    }

    @Test
    fun `the preview of an upright phone fills the height and cuts the sides`() {
        // 480 x 640 on 1080 x 2400: the scale is 3.75, so 1800 px wide, of which 360 are cut on each side
        assertArrayEquals(floatArrayOf(.5f, .5f), PreviewFit.toView(point(.5f, .5f), 640, 480, 90, 1080, 2400).xy(), 1e-6f)
        val face = PreviewFit.toView(point(.1f, .87f), 640, 480, 90, 1080, 2400).xy() // 13% from the left when upright
        assertArrayEquals(floatArrayOf((.13f * 1800 - 360) / 1080, .1f), face, 1e-4f)
    }

    @Test
    fun `corners of the camera image go to the right corners`() {
        val corner = { rotation: Int -> PreviewFit.toView(point(0f, 0f), 400, 400, rotation, 400, 400).xy().toList() }
        assertEquals(listOf(listOf(0f, 0f), listOf(1f, 0f), listOf(1f, 1f), listOf(0f, 1f)), listOf(0, 90, 180, 270).map(corner))
    }
}

class CameraGeometryEdgeTest {
    @Test
    fun `without a sensor the phone counts as straight`() = assertArrayEquals(floatArrayOf(0f, 1f, 0f), up(0f, 0f, 0f, 1), 0f)

    @Test
    fun `a value that is not a number counts as straight`() = assertArrayEquals(floatArrayOf(0f, 1f, 0f), up(Float.NaN, 9f, 0f, 0), 0f)

    @Test
    fun `the strength of gravity does not matter`() = assertArrayEquals(up(0f, 5f, 5f, 0), up(0f, 9f, 9f, 0), 1e-6f)

    @Test
    fun `wrong data about the lens gives the usual focal length`() {
        assertEquals(480f, CameraGeometry.focalPixels(0f, 9.8f, 4080, 4080, 3072, 640, 480), 0f)
        assertEquals(480f, CameraGeometry.focalPixels(6.9f, 0f, 4080, 4080, 3072, 640, 480), 0f)
        assertEquals(480f, CameraGeometry.focalPixels(690f, 9.8f, 4080, 4080, 3072, 640, 480), 0f)
        assertEquals(480f, CameraGeometry.focalPixels(Float.NaN, 9.8f, 4080, 4080, 3072, 640, 480), 0f)
    }

    @Test
    fun `a sensor with a border`() {
        // The focal length in pixels of the sensor does not change, but fewer of them make the picture
        assertEquals(450f * 4080 / 4000, CameraGeometry.focalPixels(6.9f, 9.8f, 4080, 4000, 3000, 640, 480), 1f)
    }

    @Test
    fun `a camera that is not on time still gives 15 a second`() {
        val pace = Pace()
        var taken = 0
        for (i in 0 until 300) {
            val time = i * 1_000_000_000L / 30 + (i * 7 % 5 - 2) * MS
            if (pace.isDue(time)) { pace.taken(time); taken++ }
        }
        assertEquals(150, taken)
    }

    @Test
    fun `a slow camera loses no picture, and a clock that goes back does not stop it`() {
        val pace = Pace()
        for (i in 0 until 20) { assertTrue(pace.isDue(i * 100 * MS)); pace.taken(i * 100 * MS) }
        assertFalse(pace.isDue(1910 * MS))
        assertTrue(pace.isDue(5 * MS))
    }

    @Test
    fun `a picture that was not taken does not count`() {
        val pace = Pace()
        pace.taken(0)
        assertTrue(pace.isDue(67 * MS))
        assertTrue(pace.isDue(100 * MS))
    }

    @Test
    fun `a view without a size leaves the points alone`() = assertArrayEquals(floatArrayOf(.2f, .3f), PreviewFit.toView(point(.2f, .3f), 640, 480, 90, 0, 0).xy(), 0f)

    @Test
    fun `what the view cuts off lies outside of 0 to 1`() {
        assertTrue(PreviewFit.toView(point(.5f, 1f), 640, 480, 90, 1080, 2400).xy()[0] < 0)
        assertTrue(PreviewFit.toView(point(.5f, 0f), 640, 480, 90, 1080, 2400).xy()[0] > 1)
    }
}
