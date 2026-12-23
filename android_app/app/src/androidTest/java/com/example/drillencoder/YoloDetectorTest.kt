package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import java.io.IOException
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SIZE = 640
private const val FP32 = "best_float32.tflite"
private const val FP16 = "best_float16.tflite"

/**
 * A detector with a model from scripts/make_test_models.py. Its output is the start of the image, unchanged:
 * value `row` of candidate `i` is color value `row * 8400 + i`, counted through red, green and blue of each
 * pixel. So the person that a test writes into an image is the person that must come out.
 */
private fun copying(layout: String = "56x8400") = YoloDetector(instrumentation.context, "copy_$layout.tflite")

/** Opened once, because loading takes longest. */
private object Real {
    val fp32 by lazy { YoloDetector(app, FP32) }
    val fp16 by lazy { YoloDetector(app, FP16) }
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
private fun image(vararg candidates: Pair<Int, Candidate>, index: (row: Int, i: Int) -> Int = { row, i -> row * 8400 + i }): Bitmap {
    val values = IntArray(SIZE * SIZE * 3)
    for ((i, candidate) in candidates) for (row in 0 until 56) values[index(row, i)] = candidate.value(row)
    return bitmap(SIZE, SIZE) { x, y -> ((y * SIZE + x) * 3).let { Color.rgb(values[it], values[it + 1], values[it + 2]) } }
}

private fun Bitmap.turned(degrees: Int): Bitmap =
    Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, false)

private fun plain(width: Int, height: Int, value: Int) = bitmap(width, height) { _, _ -> Color.rgb(value, value, value) }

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
    fun a_model_with_swapped_output_axes_gives_the_same() {
        val swapped = image(4200 to person) { row, i -> i * 56 + row }
        assertPeople(listOf(person), copying("8400x56").detect(swapped, 0))
    }

    @Test
    fun one_result_does_not_leak_into_the_next() {
        val detector = copying()
        assertPeople(listOf(person), detector.detect(image(4200 to person), 0))
        assertPeople(emptyList(), detector.detect(image(), 0))
        assertPeople(listOf(person), detector.detect(image(17 to person), 0))
    }

    @Test
    fun both_models_find_nobody_in_an_empty_room() {
        val room = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        Canvas(room).apply {
            drawColor(Color.rgb(200, 195, 180))
            val paint = android.graphics.Paint().apply { color = Color.rgb(120, 90, 60) }
            drawRect(0f, 360f, 640f, 480f, paint)
            drawRect(400f, 200f, 560f, 370f, paint)
        }
        for (rotation in listOf(0, 90)) {
            assertPeople(emptyList(), Real.fp32.detect(room, rotation), "FP32")
            assertPeople(emptyList(), Real.fp16.detect(room, rotation), "FP16")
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
    fun TD_17_a_keypoint_at_the_right_edge_jumps_to_the_left() {
        val atEdge = Candidate(100, 100) { 255 }
        val kpt = copying().detect(image(4200 to atEdge), 0).single().keypoints[0]
        assertEquals("right would be 1", 1f / 640, kpt.x, 1e-6f)
    }

    @Test
    fun a_model_that_is_not_there_throws_when_the_detector_is_made() {
        assertThrows(IOException::class.java) { YoloDetector(app, "missing.tflite") }
    }

    @Test
    fun a_model_with_another_output_throws_instead_of_giving_nonsense() {
        val problem = assertThrows(RuntimeException::class.java) { copying("10x10").detect(image(), 0) }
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
    fun a_bitmap_in_another_format_throws_and_the_detector_goes_on() {
        val detector = copying()
        assertThrows(IllegalArgumentException::class.java) {
            detector.detect(Bitmap.createBitmap(640, 480, Bitmap.Config.RGB_565), 0)
        }
        assertPeople(listOf(person), detector.detect(image(4200 to person), 0))
    }

    @Test
    fun black_white_and_noise_find_nobody_and_do_not_crash() {
        val random = Random(10)
        val noise = bitmap(640, 480) { _, _ -> random.nextInt() or (0xFF shl 24) }
        for (image in listOf(plain(640, 480, 0), plain(640, 480, 255), noise)) {
            assertPeople(emptyList(), Real.fp32.detect(image, 90), "FP32")
            assertPeople(emptyList(), Real.fp16.detect(image, 90), "FP16")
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
