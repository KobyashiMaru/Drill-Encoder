package com.example.drillencoder

import android.view.Surface
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val DEVICE_ROTATIONS =
    listOf(Surface.ROTATION_0, Surface.ROTATION_90, Surface.ROTATION_180, Surface.ROTATION_270)
private val IMAGE_ROTATIONS = listOf(0, 90, 180, 270)

/** How the phone is held, and the image rotation that follows from it. */
class RotationChoiceNormalTest {

    @Test
    fun `a phone held upright turns the image by 90 degrees`() {
        assertEquals(Surface.ROTATION_0, Rotation.ofDevice(0))
        assertEquals(90, Rotation.ofImage(Surface.ROTATION_0))
    }

    @Test
    fun `a phone turned to the left needs no turn`() {
        assertEquals(Surface.ROTATION_90, Rotation.ofDevice(270))
        assertEquals(0, Rotation.ofImage(Surface.ROTATION_90))
    }

    @Test
    fun `a phone upside down turns the image by 270 degrees`() {
        assertEquals(Surface.ROTATION_180, Rotation.ofDevice(180))
        assertEquals(270, Rotation.ofImage(Surface.ROTATION_180))
    }

    @Test
    fun `a phone turned to the right turns the image by 180 degrees`() {
        assertEquals(Surface.ROTATION_270, Rotation.ofDevice(90))
        assertEquals(180, Rotation.ofImage(Surface.ROTATION_270))
    }

    @Test
    fun `labels turn against the phone, so that they stay upright for the user`() {
        for (clockwise in listOf(0, 90, 180, 270)) {
            val label = Rotation.ofLabels(Rotation.ofDevice(clockwise)).toInt()
            assertEquals("phone turned by $clockwise", 0, (clockwise + label + 360) % 360)
        }
    }

    @Test
    fun `labels stand upright next to a person who stands upright`() {
        // The preview shows the camera image turned by 90 degrees. The rest of the turn is what the person hangs askew
        for (device in DEVICE_ROTATIONS) {
            val person = 90 - Rotation.ofImage(device)
            assertEquals("$device", (person + 360) % 360, (Rotation.ofLabels(device).toInt() + 360) % 360)
        }
    }

    @Test
    fun `a phone that is not quite straight counts as the nearest position`() {
        for (straight in listOf(0, 90, 180, 270)) for (tilt in listOf(-40, -20, 20, 40)) {
            val orientation = (straight + tilt + 360) % 360
            assertEquals("$orientation", Rotation.ofDevice(straight), Rotation.ofDevice(orientation))
        }
    }

    @Test
    fun `each position covers a quarter of the circle`() {
        val degrees = (0..359).groupingBy { Rotation.ofDevice(it) }.eachCount()
        assertEquals(DEVICE_ROTATIONS.associateWith { 90 }, degrees)
    }

    @Test
    fun `in portrait the 2D mode uses what the camera reports`() {
        for (camera in IMAGE_ROTATIONS) assertEquals(camera, Rotation.ofImage(Surface.ROTATION_0, portrait = camera))
    }

    @Test
    fun `in the other positions the report of the camera does not matter`() {
        for (device in DEVICE_ROTATIONS - Surface.ROTATION_0) for (camera in IMAGE_ROTATIONS) {
            assertEquals(Rotation.ofImage(device), Rotation.ofImage(device, portrait = camera))
        }
    }

    @Test
    fun `the device rotation is the same as on main at every degree`() {
        for (degree in 0..359) {
            assertEquals("$degree", MainReference().newRotation(degree), Rotation.ofDevice(degree))
        }
    }

    @Test
    fun `the image rotation is the same as on main in both modes`() {
        val reference = MainReference()
        for (device in -1..5) {
            assertEquals("$device", reference.rotationDegrees3D(device), Rotation.ofImage(device).toFloat(), 0f)
            for (camera in IMAGE_ROTATIONS) {
                assertEquals("$device, $camera", reference.rotationDegrees2D(device, camera), Rotation.ofImage(device, camera))
            }
        }
    }
}

class RotationChoiceEdgeTest {

    @Test
    fun `the turn to the right starts at 45 degrees`() {
        assertEquals(Surface.ROTATION_0, Rotation.ofDevice(44))
        assertEquals(Surface.ROTATION_270, Rotation.ofDevice(45))
    }

    @Test
    fun `upside down starts at 135 degrees`() {
        assertEquals(Surface.ROTATION_270, Rotation.ofDevice(134))
        assertEquals(Surface.ROTATION_180, Rotation.ofDevice(135))
    }

    @Test
    fun `the turn to the left starts at 225 degrees`() {
        assertEquals(Surface.ROTATION_180, Rotation.ofDevice(224))
        assertEquals(Surface.ROTATION_90, Rotation.ofDevice(225))
    }

    @Test
    fun `upright starts again at 315 degrees`() {
        assertEquals(Surface.ROTATION_90, Rotation.ofDevice(314))
        assertEquals(Surface.ROTATION_0, Rotation.ofDevice(315))
    }

    @Test
    fun `there is no jump between 359 and 0 degrees`() {
        assertEquals(Rotation.ofDevice(0), Rotation.ofDevice(359))
    }

    @Test
    fun `a phone flat on a table counts as upright`() {
        // OrientationEventListener.ORIENTATION_UNKNOWN. MainActivity keeps the last rotation instead
        assertEquals(Surface.ROTATION_0, Rotation.ofDevice(-1))
    }

    @Test
    fun `degrees outside the circle count as upright`() {
        for (degree in listOf(Int.MIN_VALUE, -90, 360, 450, Int.MAX_VALUE)) {
            assertEquals("$degree", Surface.ROTATION_0, Rotation.ofDevice(degree))
        }
    }

    @Test
    fun `an unknown device rotation gives 90 degrees whatever the camera reports`() {
        for (device in listOf(-1, 4, 90)) assertEquals("$device", 90, Rotation.ofImage(device, portrait = 270))
    }

    @Test
    fun `every position leads to an image rotation of its own`() {
        assertEquals(IMAGE_ROTATIONS.toSet(), (0..359).map { Rotation.ofImage(Rotation.ofDevice(it)) }.toSet())
    }
}

private fun person(vararg points: Pair<Float, Float>, conf: Float = 0.9f) =
    Person(points.map { (x, y) -> Keypoint(x, y, conf) })

private fun back(x: Float, y: Float, rotation: Int, width: Int = 640, height: Int = 480): Pair<Float, Float> {
    val kpt = Rotation.toCameraImage(listOf(person(x to y)), rotation, width, height).single().keypoints.single()
    return kpt.x to kpt.y
}

private fun assertPoint(x: Float, y: Float, actual: Pair<Float, Float>, message: String = "") {
    assertEquals("x $message", x, actual.first, 1e-5f)
    assertEquals("y $message", y, actual.second, 1e-5f)
}

/** Keypoints from the turned image that the model saw, back to the camera image. */
class KeypointRotationNormalTest {

    @Test
    fun `without a turn the points stay`() = assertPoint(0.25f, 0.75f, back(0.25f, 0.75f, 0))

    @Test
    fun `at 90 degrees up in the turned image is left in the camera image`() {
        assertPoint(0f, 0.5f, back(0.5f, 0f, 90))
        assertPoint(0.25f, 0.9f, back(0.1f, 0.25f, 90))
    }

    @Test
    fun `at 180 degrees both axes are reversed`() = assertPoint(0.9f, 0.75f, back(0.1f, 0.25f, 180))

    @Test
    fun `at 270 degrees up in the turned image is right in the camera image`() {
        assertPoint(1f, 0.5f, back(0.5f, 0f, 270))
        assertPoint(0.75f, 0.1f, back(0.1f, 0.25f, 270))
    }

    @Test
    fun `the center stays the center`() {
        for (rotation in IMAGE_ROTATIONS) assertPoint(0.5f, 0.5f, back(0.5f, 0.5f, rotation), "$rotation")
    }

    @Test
    fun `a pixel comes back to where it was before the image was turned`() {
        // Turns a small image pixel by pixel, clockwise, as the preprocessing of the model does
        val width = 8
        val height = 6
        var image = Array(height) { y -> IntArray(width) { x -> y * width + x } }
        for (rotation in IMAGE_ROTATIONS) {
            for (y in image.indices) for (x in image[0].indices) {
                val (cameraX, cameraY) = back((x + 0.5f) / image[0].size, (y + 0.5f) / image.size, rotation, width, height)
                val pixel = (cameraY * height).toInt() * width + (cameraX * width).toInt()
                assertEquals("$rotation at $x, $y", image[y][x], pixel)
            }
            val before = image
            image = Array(before[0].size) { y -> IntArray(before.size) { x -> before[before.size - 1 - x][y] } }
        }
    }

    @Test
    fun `the size of the image does not matter`() {
        for (rotation in IMAGE_ROTATIONS) {
            val (x, y) = back(0.3f, 0.6f, rotation, 640, 480)
            assertPoint(x, y, back(0.3f, 0.6f, rotation, 1920, 1080), "$rotation")
        }
    }

    @Test
    fun `order and confidence of the keypoints stay`() {
        val before = Person(List(17) { Keypoint(it / 17f, 0.5f, it / 100f) })
        val after = Rotation.toCameraImage(listOf(before), 90, 640, 480).single()
        assertEquals(List(17) { it / 100f }, after.keypoints.map { it.conf })
        after.keypoints.forEachIndexed { i, kpt -> assertEquals(1 - i / 17f, kpt.y, 1e-5f) }
    }

    @Test
    fun `people stay apart`() {
        val before = listOf(person(0.1f to 0.1f), person(0.6f to 0.7f, 0.8f to 0.9f))
        val after = Rotation.toCameraImage(before, 180, 640, 480)
        assertEquals(listOf(1, 2), after.map { it.keypoints.size })
        assertEquals(0.9f, after[0].keypoints[0].x, 1e-5f)
        assertEquals(0.4f, after[1].keypoints[0].x, 1e-5f)
    }

    @Test
    fun `random keypoints are the same as on main`() {
        val random = Random(5)
        repeat(200) {
            val width = 1 + random.nextInt(2000)
            val height = 1 + random.nextInt(2000)
            val persons = List(random.nextInt(4)) {
                Person(List(17) { Keypoint(random.nextFloat() * 1.2f - 0.1f, random.nextFloat() * 1.2f - 0.1f, random.nextFloat()) })
            }
            for (rotation in IMAGE_ROTATIONS) {
                val size = MainReference.BitmapSize(width, height)
                val expected = MainReference().unrotatedPersons(persons, rotation.toFloat(), size)
                assertEquals(expected, Rotation.toCameraImage(persons, rotation, width, height))
            }
        }
    }
}

class KeypointRotationEdgeTest {

    @Test
    fun `nobody in the image gives nobody`() {
        for (rotation in IMAGE_ROTATIONS) {
            assertTrue(Rotation.toCameraImage(emptyList(), rotation, 640, 480).isEmpty())
        }
    }

    @Test
    fun `a person without keypoints stays`() {
        assertEquals(listOf(Person(emptyList())), Rotation.toCameraImage(listOf(Person(emptyList())), 90, 640, 480))
    }

    @Test
    fun `every corner lands on a corner of its own`() {
        val corners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f) // clockwise
        for (rotation in IMAGE_ROTATIONS) {
            corners.forEachIndexed { i, (x, y) ->
                val (cameraX, cameraY) = corners[(i + 4 - rotation / 90) % 4]
                assertPoint(cameraX, cameraY, back(x, y, rotation), "$rotation, corner $i")
            }
        }
    }

    @Test
    fun `a point outside the image stays outside`() {
        // The models give up to 1.0027 (TD-17). Nothing here cuts it off
        assertPoint(1.003f, -0.01f, back(1.003f, -0.01f, 0))
        assertPoint(-0.01f, -0.003f, back(1.003f, -0.01f, 90))
        assertPoint(-0.003f, 1.01f, back(1.003f, -0.01f, 180))
        assertPoint(1.01f, 1.003f, back(1.003f, -0.01f, 270))
    }

    @Test
    fun `a value that is not a number stays one and does not throw`() {
        for (rotation in IMAGE_ROTATIONS) assertTrue(back(Float.NaN, Float.NaN, rotation).first.isNaN())
    }

    @Test
    fun `a joint that was not found at 0, 0 moves with the corner`() {
        // Its confidence is the only sign that it means nothing
        val after = Rotation.toCameraImage(listOf(person(0f to 0f, conf = 0f)), 90, 640, 480)
        assertEquals(Keypoint(0f, 1f, 0f), after.single().keypoints.single())
    }

    @Test
    fun `a very wide and a one pixel image work`() {
        for ((width, height) in listOf(4000 to 10, 10 to 4000, 1 to 1)) {
            assertPoint(0.25f, 0.9f, back(0.1f, 0.25f, 90, width, height), "$width x $height")
        }
    }

    @Test
    fun `an unknown rotation leaves the points alone`() {
        for (rotation in listOf(-90, 45, 360)) assertPoint(0.1f, 0.25f, back(0.1f, 0.25f, rotation), "$rotation")
    }

    @Test
    fun `the people passed in do not change`() {
        val before = listOf(person(0.1f to 0.25f))
        Rotation.toCameraImage(before, 90, 640, 480)
        assertEquals(listOf(person(0.1f to 0.25f)), before)
    }

    @Test
    fun `3D values are not carried over`() {
        // They are measured afterwards, from the turned points
        val before = Person(listOf(Keypoint(0.1f, 0.2f, 0.9f, 1f, 2f, 3f, "old")))
        val after = Rotation.toCameraImage(listOf(before), 0, 640, 480).single().keypoints.single()
        assertEquals(listOf(0f, 0f, 0f), listOf(after.x3d, after.y3d, after.z3d))
        assertEquals(null, after.depthError)
    }
}
