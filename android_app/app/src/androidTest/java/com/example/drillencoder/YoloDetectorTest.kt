package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import java.io.IOException
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SIZE = 640

/** The models of the app, with the width and height of their input. */
val MODELS = mapOf("yolov11n-640.tflite" to 640, "yolov11n-416.tflite" to 416, "yolov26n-640.tflite" to 640, "yolov26n-416.tflite" to 416)

/**
 * A detector with a model from scripts/make_test_models.py. Its output is the start of the image, unchanged:
 * value `row` of candidate `i` is color value `row * 8400 + i`, counted through red, green and blue of each
 * pixel. So the person that a test writes into an image is the person that must come out.
 */
private fun copying(shape: String = "56x8400") = YoloDetector(instrumentation.context, "copy_$shape.tflite", useGpu = false)

/** On the CPU, where a simulator and a phone do the same. [GpuResultTest] compares with the GPU. */
private fun withEachModel(test: (name: String, detector: YoloDetector) -> Unit) {
    for (name in MODELS.keys) YoloDetector(app, name, useGpu = false).use { test(name, it) }
}

/** The 56 output values of one candidate, as 0..255: box, score, and x, y and confidence of 17 keypoints. */
private class Candidate(val centerX: Int, val centerY: Int, val score: Int = 230, val keypoint: (Int) -> Int = { 60 + it * 3 }) {
    fun value(row: Int) = when (row) {
        0 -> centerX
        1 -> centerY
        2, 3 -> 40 // box of 40 x 40
        4 -> score
        else -> keypoint(row - 5)
    }

    val keypoints get() = List(17) { k -> Keypoint(keypoint(k * 3) / 255f, keypoint(k * 3 + 1) / 255f, keypoint(k * 3 + 2) / 255f) }
}

/** An image of 640x640 that holds these candidates and is black elsewhere. */
private fun image(vararg candidates: Pair<Int, Candidate>, size: Int = SIZE, count: Int = 8400): Bitmap {
    val values = IntArray(size * size * 3)
    for ((i, candidate) in candidates) for (row in 0 until 56) values[row * count + i] = candidate.value(row)
    return bitmap(size, size) { x, y -> ((y * size + x) * 3).let { Color.rgb(values[it], values[it + 1], values[it + 2]) } }
}

fun Bitmap.turned(degrees: Int): Bitmap =
    Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, false)

private fun plain(width: Int, height: Int, value: Int) = bitmap(width, height) { _, _ -> Color.rgb(value, value, value) }

/** Where the joints of [drawnPerson] are, as x and y from 0 to 1. The left side of the person is right in the picture. */
val DRAWN_JOINTS = mapOf(5 to (0.61f to 0.33f), 6 to (0.39f to 0.33f), 9 to (0.66f to 0.56f), 10 to (0.34f to 0.56f), 11 to (0.55f to 0.51f),
    12 to (0.45f to 0.51f), 13 to (0.58f to 0.68f), 14 to (0.42f to 0.68f), 15 to (0.61f to 0.81f), 16 to (0.39f to 0.81f))

/**
 * A person from the front in shorts, drawn on 480x640. The shape was picked out of 374, because each model of the
 * app gives it a score above 0.9. A simpler figure stays close to the limit of 0.3.
 */
fun drawnPerson(): Bitmap {
    val image = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    fun with(color: Int) = paint.also { it.color = color }
    /** From one point to the other, both counted from the middle of the picture to the [side]. */
    fun limb(side: Int, width: Float, color: Int, x1: Float, y1: Float, x2: Float, y2: Float) {
        paint.strokeWidth = width
        canvas.drawLine(240 + side * x1, y1, 240 + side * x2, y2, with(color))
    }
    val skin = Color.rgb(222, 178, 150)
    val hair = Color.rgb(45, 30, 25)
    val shirt = Color.rgb(180, 40, 45)
    val shorts = Color.rgb(45, 55, 95)
    val sides = listOf(-1, 1)

    canvas.drawColor(Color.rgb(205, 210, 205))
    canvas.drawRect(0f, 552f, 480f, 640f, with(Color.rgb(130, 105, 85)))
    for (side in sides) {
        limb(side, 30f, skin, 25f, 327f, 38f, 432f)
        limb(side, 22f, skin, 38f, 432f, 51f, 518f)
        limb(side, 34f, shorts, 25f, 327f, 33f, 390f)
        limb(side, 18f, Color.rgb(240, 240, 240), 51f, 532f, 63f, 535f) // shoe
    }
    val body = Path().apply { moveTo(185f, 204f); lineTo(295f, 204f); lineTo(281f, 333f); lineTo(199f, 333f); close() }
    canvas.drawPath(body, with(shirt))
    for (side in sides) {
        limb(side, 23f, skin, 55f, 216f, 94f, 283f)
        limb(side, 18f, skin, 94f, 283f, 77f, 362f)
        limb(side, 28f, shirt, 55f, 216f, 74f, 247f) // sleeve
        limb(side, 21f, skin, 77f, 362f, 77f, 368f) // hand
    }
    limb(1, 22f, skin, 0f, 184f, 0f, 206f) // neck
    canvas.drawOval(213f, 124f, 267f, 181f, with(hair))
    canvas.drawOval(217f, 135f, 263f, 190f, with(skin))
    for (side in sides) {
        val ear = 240f + side * 25
        canvas.drawOval(ear - 4, 156f, ear + 4, 168f, with(skin))
        canvas.drawCircle(240f + side * 10, 159f, 3f, with(Color.rgb(20, 20, 20)))
        limb(side, 2f, hair, 4f, 150f, 16f, 150f) // eyebrow
    }
    limb(1, 2f, Color.rgb(180, 130, 105), 0f, 161f, -2f, 170f) // nose
    limb(1, 3f, Color.rgb(150, 60, 60), -7f, 178f, 7f, 178f) // mouth
    return image
}

private fun assertPeople(expected: List<Candidate>, actual: List<Person>, message: String = "") {
    assertEquals("$message people", expected.size, actual.size)
    for ((candidate, person) in expected.zip(actual)) {
        assertEquals(17, person.keypoints.size)
        candidate.keypoints.zip(person.keypoints).forEachIndexed { k, (e, a) ->
            assertEquals("$message x of keypoint $k", e.x, a.x, 1e-4f)
            assertEquals("$message y of keypoint $k", e.y, a.y, 1e-4f)
            assertEquals("$message confidence of keypoint $k", e.conf, a.conf, 1e-4f)
        }
    }
}

class YoloDetectorNormalTest {
    private val person = Candidate(100, 100)

    @Test
    fun a_person_in_the_output_of_the_model_comes_out() =
        assertPeople(listOf(person), copying().detect(image(4200 to person), 0))

    @Test
    fun colors_go_in_as_red_green_blue_from_0_to_1() {
        // Candidates 0, 1 and 2 are read from the red, green and blue values of the same pixels
        for (color in 0..2) assertPeople(listOf(person), copying().detect(image(color to person), 0), "color $color")
    }

    @Test
    fun the_image_is_turned_clockwise_by_the_rotation() {
        val detector = copying()
        val upright = image(4200 to person)
        for (rotation in listOf(0, 90, 180, 270)) {
            // The camera image is what the rotation turns into the upright one
            assertPeople(listOf(person), detector.detect(upright.turned(-rotation), rotation), "rotation $rotation")
        }
    }

    @Test
    fun a_wrong_rotation_finds_nobody() {
        // Without this, the test above could pass with a detector that ignores the rotation
        val upright = image(4200 to person)
        for (rotation in listOf(90, 180, 270)) assertPeople(emptyList(), copying().detect(upright, rotation), "$rotation")
    }

    @Test
    fun a_larger_image_is_scaled_to_the_size_of_the_model() {
        val large = Bitmap.createScaledBitmap(image(4200 to person), SIZE * 2, SIZE * 2, false)
        assertPeople(listOf(person), copying().detect(large, 0))
    }

    @Test
    fun the_sizes_of_a_camera_work_in_every_rotation() {
        // In an image of one color all 8400 candidates are the same, so exactly one is left
        val detector = copying()
        for ((width, height) in listOf(640 to 480, 1280 to 720, 1920 to 1080)) for (rotation in listOf(0, 90, 180, 270)) {
            val found = detector.detect(plain(width, height, 153), rotation)
            assertEquals("$width x $height, $rotation", 1, found.size)
            found.single().keypoints.forEach { assertEquals(0.6f, it.x, 1e-3f) }
        }
    }

    @Test
    fun two_people_come_out_with_the_surer_one_first() {
        val second = Candidate(200, 200, score = 200) { 30 + it }
        assertPeople(listOf(person, second), copying().detect(image(10 to second, 8000 to person), 0))
    }

    @Test
    fun a_model_for_416_takes_smaller_images_and_has_fewer_candidates() {
        val detector = copying("56x3552")
        assertEquals(416, detector.inputSize)
        for (i in listOf(0, 1700, 3551)) {
            assertPeople(listOf(person), detector.detect(image(i to person, size = 416, count = 3552), 0), "candidate $i")
        }
    }

    @Test
    fun an_input_prepared_on_another_thread_gives_the_same() {
        val detector = copying()
        val pool = Executors.newSingleThreadExecutor()
        val inputs = pool.submit(Callable {
            val preparer = ImagePreparer(detector.inputSize)
            listOf(image(4200 to person), image()).map { picture -> preparer.newInput().also { preparer.prepare(picture, 0, it) } }
        }).get()
        pool.shutdown()
        repeat(2) { // an input can be used again
            assertPeople(listOf(person), detector.detect(inputs[0]))
            assertPeople(emptyList(), detector.detect(inputs[1]))
        }
    }

    @Test
    fun each_model_finds_the_drawn_person_in_every_position_of_the_phone() = withEachModel { name, detector ->
        assertEquals(name, MODELS[name], detector.inputSize)
        val upright = drawnPerson()
        for (rotation in listOf(0, 90, 180, 270)) {
            val people = detector.detect(upright.turned(-rotation), rotation)
            assertEquals("$name at $rotation, people", 1, people.size)
            val found = people.single().keypoints
            for ((joint, place) in DRAWN_JOINTS) {
                assertEquals("$name at $rotation, x of joint $joint", place.first, found[joint].x, 0.06f)
                assertEquals("$name at $rotation, y of joint $joint", place.second, found[joint].y, 0.06f)
            }
        }
    }

    @Test
    fun one_result_does_not_leak_into_the_next() {
        val detector = copying()
        assertPeople(listOf(person), detector.detect(image(4200 to person), 0))
        assertPeople(emptyList(), detector.detect(image(), 0))
        assertPeople(listOf(person), detector.detect(image(17 to person), 0))
    }

    @Test
    fun no_model_finds_somebody_in_an_empty_room() {
        val room = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        Canvas(room).apply {
            drawColor(Color.rgb(200, 195, 180))
            val paint = Paint().apply { color = Color.rgb(120, 90, 60) }
            drawRect(0f, 360f, 640f, 480f, paint)
            drawRect(400f, 200f, 560f, 370f, paint)
        }
        withEachModel { name, detector ->
            for (rotation in listOf(0, 90)) assertPeople(emptyList(), detector.detect(room, rotation), name)
        }
    }
}

class YoloDetectorEdgeTest {
    private val person = Candidate(100, 100)

    @Test
    fun the_score_must_be_above_0_3() {
        // 76 / 255 = 0.298 and 77 / 255 = 0.302
        assertPeople(emptyList(), copying().detect(image(4200 to Candidate(100, 100, score = 76)), 0))
        assertEquals(1, copying().detect(image(4200 to Candidate(100, 100, score = 77)), 0).size)
    }

    @Test
    fun the_first_and_the_last_candidate_count() {
        for (i in listOf(0, 8399)) assertPeople(listOf(person), copying().detect(image(i to person), 0), "candidate $i")
    }

    @Test
    fun a_keypoint_at_the_right_edge_stays_there() {
        val atEdge = Candidate(100, 100) { 255 }
        assertEquals(1f, copying().detect(image(4200 to atEdge), 0).single().keypoints[0].x, 0f)
    }

    @Test
    fun a_model_that_is_not_there_throws_when_the_detector_is_made() {
        assertThrows(IOException::class.java) { YoloDetector(app, "missing.tflite") }
    }

    @Test
    fun a_model_with_another_output_throws_instead_of_giving_nonsense() {
        val problem = assertThrows(IllegalArgumentException::class.java) { copying("10x10") }
        assertTrue(problem.message, problem.message!!.contains("[1, 10, 10]"))
    }

    @Test
    fun a_tiny_and_a_very_wide_image_work() {
        for ((width, height) in listOf(1 to 1, 2000 to 10, 10 to 2000)) {
            assertEquals("$width x $height", 1, copying().detect(plain(width, height, 153), 90).size)
        }
    }

    @Test
    fun a_rotation_between_the_quarters_is_rounded_towards_0() {
        val detector = copying()
        assertPeople(listOf(person), detector.detect(image(4200 to person), 45))
        assertPeople(listOf(person), detector.detect(image(4200 to person).turned(-90), 179))
    }

    @Test
    fun a_full_turn_more_or_less_does_not_matter() {
        val detector = copying()
        assertPeople(listOf(person), detector.detect(image(4200 to person), 360), "360")
        assertPeople(listOf(person), detector.detect(image(4200 to person).turned(-90), 450), "450")
        assertPeople(listOf(person), detector.detect(image(4200 to person).turned(90), -90), "-90")
    }

    @Test
    fun a_bitmap_in_another_format_works() {
        val white = Bitmap.createBitmap(640, 480, Bitmap.Config.RGB_565).apply { eraseColor(Color.WHITE) }
        assertEquals(1f, copying().detect(white, 0).single().keypoints[0].x, 0f)
    }

    @Test
    fun a_closed_detector_throws_instead_of_crashing_the_app() {
        val detector = copying()
        detector.close()
        assertThrows(IllegalStateException::class.java) { detector.detect(image(), 0) }
    }

    @Test
    fun black_white_and_noise_find_nobody_and_do_not_crash() {
        val random = Random(10)
        val noise = bitmap(640, 480) { _, _ -> random.nextInt() or (0xFF shl 24) }
        withEachModel { name, detector ->
            for (image in listOf(plain(640, 480, 0), plain(640, 480, 255), noise)) assertPeople(emptyList(), detector.detect(image, 90), name)
        }
    }

    @Test
    fun the_image_passed_in_does_not_change() {
        val image = image(4200 to person)
        val before = image.copy(Bitmap.Config.ARGB_8888, false)
        copying().detect(image, 90)
        assertTrue(image.sameAs(before))
    }

    @Test
    fun two_detectors_on_two_threads_do_not_disturb_each_other() {
        val other = Candidate(200, 200) { 30 + it }
        val pool = Executors.newFixedThreadPool(2)
        val jobs = listOf(person, other).map { candidate ->
            Callable {
                val detector = copying()
                val image = image(4200 to candidate)
                repeat(5) { assertPeople(listOf(candidate), detector.detect(image, 0)) }
            }
        }
        pool.invokeAll(jobs).forEach { it.get() }
        pool.shutdown()
    }
}
