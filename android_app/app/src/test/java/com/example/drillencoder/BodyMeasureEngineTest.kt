package com.example.drillencoder

import android.media.Image
import com.google.ar.core.Camera
import com.google.ar.core.CameraIntrinsics
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A camera of 640x480 px with a focal length of 500 px and its center in the middle, unless told otherwise.
 * The depth image shows the middle [shown] of the picture's height. On a Pixel 8 that is 0.75.
 */
private class FakeFrame(
    val fx: Float = 500f, val fy: Float = 500f, val cx: Float = 320f, val cy: Float = 240f,
    val width: Int = 640, val height: Int = 480, val shown: Float = 1f
) : Frame() {
    override fun transformCoordinates2d(from: Coordinates2d, input: FloatArray, to: Coordinates2d, output: FloatArray) {
        assertEquals(Coordinates2d.IMAGE_NORMALIZED, from)
        assertEquals(Coordinates2d.TEXTURE_NORMALIZED, to)
        output[0] = input[0]
        output[1] = (input[1] - 0.5f) / shown + 0.5f
    }

    override fun getCamera() = object : Camera() {
        override fun getImageIntrinsics() = object : CameraIntrinsics() {
            override fun getFocalLength() = floatArrayOf(fx, fy)
            override fun getPrincipalPoint() = floatArrayOf(cx, cy)
            override fun getImageDimensions() = intArrayOf(width, height)
        }
    }
}

/** A frame whose camera is gone, as after the session stopped. */
private class BrokenFrame : Frame() {
    override fun getCamera(): Camera = throw IllegalStateException("session is paused")
}

private class FakeDepth(private val w: Int = 160, private val h: Int = 120) : Image() {
    private val bytes: ByteBuffer = ByteBuffer.allocateDirect(w * h * 2)

    fun put(x: Int, y: Int, millimeters: Int) = apply {
        // ARCore writes little endian
        bytes.put((y * w + x) * 2, millimeters.toByte())
        bytes.put((y * w + x) * 2 + 1, (millimeters shr 8).toByte())
    }

    fun fill(millimeters: Int) = apply { for (y in 0 until h) for (x in 0 until w) put(x, y, millimeters) }

    override fun getWidth() = w
    override fun getHeight() = h
    override fun getPlanes(): Array<Plane> = arrayOf(object : Plane() {
        override fun getBuffer() = bytes
    })
    override fun close() = Unit
}

private fun measure(x: Float, y: Float, depth: Image, frame: Frame = FakeFrame()) =
    BodyMeasureEngine().get3DJointPosition(frame, depth, x, y)

private fun assertPosition(x: Float, y: Float, z: Float, actual: FloatArray?) =
    assertArrayEquals(floatArrayOf(x, y, z), actual, 1e-3f)

class BodyMeasureEngineNormalTest {

    @Test
    fun `the image center lies straight ahead`() {
        assertPosition(0f, 0f, 2f, measure(0.5f, 0.5f, FakeDepth().fill(2000)))
    }

    @Test
    fun `a point to the right has a positive x`() {
        // (480 - 320) px * 2 m / 500 px
        assertPosition(0.64f, 0f, 2f, measure(0.75f, 0.5f, FakeDepth().fill(2000)))
    }

    @Test
    fun `a point to the left has a negative x`() {
        assertPosition(-0.64f, 0f, 2f, measure(0.25f, 0.5f, FakeDepth().fill(2000)))
    }

    @Test
    fun `a point below the center has a positive y`() {
        // (360 - 240) px * 2 m / 500 px
        assertPosition(0f, 0.48f, 2f, measure(0.5f, 0.75f, FakeDepth().fill(2000)))
    }

    @Test
    fun `twice the distance gives twice the offset`() {
        assertPosition(1.28f, 0.96f, 4f, measure(0.75f, 0.75f, FakeDepth().fill(4000)))
    }

    @Test
    fun `each axis uses its own focal length`() {
        val frame = FakeFrame(fx = 400f, fy = 800f)
        assertPosition(0.8f, 0.3f, 2f, measure(0.75f, 0.75f, FakeDepth().fill(2000), frame))
    }

    @Test
    fun `the principal point can be off center`() {
        val frame = FakeFrame(cx = 300f, cy = 250f)
        assertPosition(0.08f, -0.04f, 2f, measure(0.5f, 0.5f, FakeDepth().fill(2000), frame))
    }

    @Test
    fun `depth comes from the joint, not from the image center`() {
        val depth = FakeDepth().fill(5000)
        for (y in 89..91) for (x in 39..41) depth.put(x, y, 2000)
        assertPosition(-0.64f, 0.48f, 2f, measure(0.25f, 0.75f, depth))
    }

    @Test
    fun `depth and camera image can have different sizes`() {
        val frame = FakeFrame(fx = 1500f, fy = 1500f, cx = 960f, cy = 540f, width = 1920, height = 1080)
        assertPosition(0.64f, 0f, 2f, measure(0.75f, 0.5f, FakeDepth(90, 160).fill(2000), frame))
    }

    @Test
    fun `depth is read at the joint when the depth image shows less than the picture`() {
        // 0.2 of the picture's height is 0.1 of the depth image's height: row 9 of 90, not row 18
        val depth = FakeDepth(160, 90).fill(5000)
        for (y in 8..10) for (x in 79..81) depth.put(x, y, 2000)
        assertPosition(0f, -0.576f, 2f, measure(0.5f, 0.2f, depth, FakeFrame(shown = 0.75f)))
    }

    @Test
    fun `the middle of the picture is the middle of a smaller depth image`() {
        val depth = FakeDepth(160, 90).fill(5000)
        for (y in 44..46) for (x in 79..81) depth.put(x, y, 2000)
        assertPosition(0f, 0f, 2f, measure(0.5f, 0.5f, depth, FakeFrame(shown = 0.75f)))
    }

    @Test
    fun `a gap at the joint is filled from nearby`() {
        assertPosition(0f, 0f, 3f, measure(0.5f, 0.5f, FakeDepth().put(85, 60, 3000)))
    }

    @Test
    fun `the result is the same as on main for random scenes`() {
        val random = Random(4)
        val reference = MainReference()
        val frame = FakeFrame(fx = 480f, fy = 490f, cx = 315f, cy = 236f)
        repeat(300) { round ->
            val depth = FakeDepth()
            repeat(3000) { depth.put(random.nextInt(160), random.nextInt(120), random.nextInt(8192)) }
            val x = random.nextFloat()
            val y = random.nextFloat()
            val pixels = depth.getPlanes()[0].getBuffer().duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val image = MainReference.DepthImage(pixels, 160, 120)
            var z = reference.getSmoothedDepth(image, (x * 160).toInt(), (y * 120).toInt())
            if (z <= 0) z = reference.getSpiralDepth(image, (x * 160).toInt(), (y * 120).toInt())
            val expected = if (z <= 0) null else floatArrayOf((x * 640 - 315f) * z / 480f, (y * 480 - 236f) * z / 490f, z)
            assertArrayEquals("round $round at $x, $y", expected, measure(x, y, depth, frame), 1e-5f)
        }
    }
}

class BodyMeasureEngineEdgeTest {

    @Test
    fun `no depth gives null, not zeros`() {
        assertNull(measure(0.5f, 0.5f, FakeDepth()))
    }

    @Test
    fun `depth 8 px away is too far to use`() {
        assertNull(measure(0.5f, 0.5f, FakeDepth().put(88, 60, 3000)))
    }

    @Test
    fun `the image corners are safe`() {
        val depth = FakeDepth().fill(2000)
        assertPosition(-1.28f, -0.96f, 2f, measure(0f, 0f, depth))
        assertPosition(1.28f, 0.96f, 2f, measure(1f, 1f, depth))
    }

    @Test
    fun `a joint that the depth image does not show has no depth`() {
        val depth = FakeDepth(160, 90).fill(2000)
        val frame = FakeFrame(shown = 0.75f)
        assertNull(measure(0.5f, 0.12f, depth, frame))
        assertNull(measure(0.5f, 0.88f, depth, frame))
        assertPosition(0f, -0.72f, 2f, measure(0.5f, 0.125f, depth, frame))
        assertPosition(0f, 0.72f, 2f, measure(0.5f, 0.875f, depth, frame))
    }

    @Test
    fun `a joint outside the picture has no depth`() {
        val depth = FakeDepth().fill(2000)
        assertNull(measure(1.05f, 0.5f, depth))
        assertNull(measure(0.5f, -0.05f, depth))
    }

    @Test
    fun `far depth keeps its value`() {
        assertPosition(0f, 0f, 10f, measure(0.5f, 0.5f, FakeDepth().fill(10000)))
        assertPosition(0f, 0f, 65.535f, measure(0.5f, 0.5f, FakeDepth().fill(65535)))
    }

    @Test
    fun `one millimeter is still a measurement`() {
        assertPosition(0f, 0f, 0.001f, measure(0.5f, 0.5f, FakeDepth().fill(1)))
    }

    @Test
    fun `a failing camera gives null and a message`() {
        val messages = mutableListOf<String>()
        val position = BodyMeasureEngine().get3DJointPosition(BrokenFrame(), FakeDepth().fill(2000), 0.5f, 0.5f) {
            messages += it
        }
        assertNull(position)
        assertEquals(listOf("Error in BodyMeasureEngine: session is paused"), messages)
    }

    @Test
    fun `a failing camera is safe without a log`() {
        assertNull(measure(0.5f, 0.5f, FakeDepth().fill(2000), BrokenFrame()))
    }

    @Test
    fun `a joint that is not a number does not throw`() {
        assertNull(measure(Float.NaN, 0.5f, FakeDepth().fill(2000)))
        assertNull(measure(0.5f, Float.NaN, FakeDepth().fill(2000)))
    }

    @Test
    fun `measuring twice gives the same result`() {
        val engine = BodyMeasureEngine()
        val depth = FakeDepth().fill(2000)
        val first = engine.get3DJointPosition(FakeFrame(), depth, 0.75f, 0.5f)
        assertArrayEquals(first, engine.get3DJointPosition(FakeFrame(), depth, 0.75f, 0.5f), 0f)
    }

    @Test
    fun `the distance between two joints`() {
        val a = floatArrayOf(0f, 0f, 2f)
        assertEquals(5f, BodyMeasureEngine.calculateDistance(a, floatArrayOf(3f, 4f, 2f)), 1e-6f)
        assertEquals(0f, BodyMeasureEngine.calculateDistance(a, a), 0f)
        assertEquals(-1f, BodyMeasureEngine.calculateDistance(a, null), 0f)
    }
}
