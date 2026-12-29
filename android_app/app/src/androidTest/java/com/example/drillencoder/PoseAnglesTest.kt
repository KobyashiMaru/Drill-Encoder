package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.camera.core.ImageInfo
import androidx.camera.core.impl.TagBundle
import androidx.camera.core.impl.utils.ExifData
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

private const val STEP = JointWindow.STEP

private fun numbers(line: String) = line.split(" ").map { it.toFloat() }.toFloatArray()
private fun lines(file: String) = instrumentation.context.assets.open(file).bufferedReader().readLines().filter { it.isNotBlank() && it[0] != '#' }

/** A drawn person from the side with bent hips, and what the Mac measures on it with the same model files. */
private object Drawn {
    private val golden = lines("chain_golden.csv").map(::numbers)
    val picture: Bitmap by lazy { instrumentation.context.assets.open("chain_person.png").use { BitmapFactory.decodeStream(it) } }

    /** 17 joints in pixels with how sure, 8 angles, 8 times how sure */
    fun result(solution: Solution) = golden[1 + solution.ordinal]
    fun info(picture: Int) = PictureInfo(golden[0][0].toInt(), golden[0][1].toInt(), golden[0][2], picture * STEP, golden[0].copyOfRange(3, 6))
}

/** Runs the engine as [PureVision] does it, on one thread. */
private class Runner(val solution: Solution, useGpu: Boolean = false) : AutoCloseable {
    val engine = PoseAngles(app, solution, useGpu)
    private val whole = ImagePreparer(engine.wholeSize)
    private val part = ImagePreparer(engine.cutWidth, engine.cutHeight)
    private val wholeInput = whole.newInput()
    private val partInput = part.newInput()
    private var count = 0

    fun show(picture: Bitmap): MeasuredPose? {
        val info = Drawn.info(count++)
        val seen = engine.cutOut
        if (seen == null) {
            whole.prepare(picture, 0, wholeInput)
            engine.find(wholeInput, info)
            return null
        }
        part.prepareCutOut(picture, 0, seen, solution.background, partInput)
        return engine.measure(partInput, seen, info)
    }

    override fun close() = engine.close()
}

private fun empty() = bitmap(480, 640) { _, _ -> Color.GRAY }

class PoseAnglesNormalTest {
    @Test
    fun the_angle_models_give_the_same_as_on_the_Mac() {
        val files = listOf("trans2.tflite", "trans2-small.tflite", "trans2-yolo.tflite")
        val golden = lines("angles_golden.csv").map { line -> line.split(";").map(::numbers) }
        files.forEachIndexed { which, file ->
            ModelRunner(app, file, useGpu = false, threads = 2).use { model ->
                val input = model.newInput()
                val output = model.newOutput()
                val pictures = model.inputShape[1]
                for ((up, height, joints, _, expected) in golden) {
                    val window = JointWindow(pictures)
                    for (t in 0 until pictures) window.add(FloatArray(15) + joints.copyOfRange(t * 36, (t + 1) * 36), t * STEP, 1f, 0f, 0f)
                    val values = FloatArray(pictures * window.values)
                    window.write(up, height[0], values)
                    input.rewind()
                    input.asFloatBuffer().put(values)
                    model.run(input, output)
                    for (i in 0 until 16) assertEquals("$file, value $i", expected[16 * which + i], output[output.size - 16 + i], 1f)
                }
            }
        }
    }

    private fun chain(solution: Solution) {
        Runner(solution).use { runner ->
            assertNull("the first picture only finds the person", runner.show(Drawn.picture))
            assertNotNull(runner.engine.cutOut)
            var pose: MeasuredPose? = null
            repeat(10) { pose = runner.show(Drawn.picture) ?: throw AssertionError("lost the person in picture ${it + 1}") }
            val expected = Drawn.result(solution)
            pose!!.person.keypoints.forEachIndexed { j, kpt ->
                // Shoulders to ankles. A joint moves a little from picture to picture, also on the Mac
                if (j >= 5 && expected[3 * j + 2] > 0.5f) {
                    val away = hypot(kpt.x * 480 - expected[3 * j], kpt.y * 640 - expected[3 * j + 1])
                    assertTrue("${solution.title}: joint $j is $away px away", away < 8)
                }
            }
            for (angle in listOf(BodyAngle.LEFT_HIP, BodyAngle.RIGHT_HIP, BodyAngle.LEFT_KNEE, BodyAngle.RIGHT_KNEE)) {
                val (degrees, missBy) = expected[51 + angle.ordinal] to expected[59 + angle.ordinal]
                assertEquals("${solution.title}: ${angle.label}", degrees, pose!!.angles.degrees[angle.ordinal], 6f)
                assertEquals("${solution.title}: how sure, ${angle.label}", missBy, pose!!.angles.missBy[angle.ordinal], 1.5f)
                // Shown or not, as the numbers of the Mac say for a person from the side. Close to a limit both are fine
                val (surer, lessSure) = listOf(missBy - 0.7f, missBy + 0.7f).map { solution.limits.allows(angle, degrees, it, fromSide = true) }
                if (surer == lessSure) assertEquals("${solution.title}: ${angle.label} is shown", surer, pose!!.angles.shown[angle.ordinal])
            }
        }
    }

    @Test
    fun large_hrnet_measures_the_drawn_person_as_on_the_Mac() = chain(Solution.LARGE_HRNET)

    @Test
    fun small_hrnet_measures_the_drawn_person_as_on_the_Mac() = chain(Solution.SMALL_HRNET)

    @Test
    fun yolo_measures_the_drawn_person_as_on_the_Mac() = chain(Solution.YOLO_POSE)

    @Test
    fun an_empty_room_has_nobody() {
        Runner(Solution.SMALL_HRNET).use { runner ->
            repeat(3) { assertNull(runner.show(empty())) }
            assertNull(runner.engine.cutOut)
        }
    }

    @Test
    fun a_person_who_left_is_lost_and_found_again() {
        for (solution in listOf(Solution.SMALL_HRNET, Solution.YOLO_POSE)) Runner(solution).use { runner ->
            repeat(3) { runner.show(Drawn.picture) }
            assertNotNull(runner.engine.cutOut)
            assertNull(solution.title, runner.show(empty()))
            assertNull(solution.title, runner.engine.cutOut)
            runner.show(empty())
            runner.show(Drawn.picture)
            assertNotNull("${solution.title}: back within two pictures", runner.show(Drawn.picture))
        }
    }

    @Test
    fun forgetting_looks_in_the_whole_picture_again() {
        Runner(Solution.SMALL_HRNET).use { runner ->
            repeat(2) { runner.show(Drawn.picture) }
            runner.engine.forget()
            assertNull(runner.engine.cutOut)
            assertNull(runner.show(Drawn.picture))
            assertNotNull(runner.show(Drawn.picture))
        }
    }
}

class ModelRunnerEdgeTest {
    @Test
    fun a_file_that_does_not_exist_is_refused() {
        assertThrows(java.io.IOException::class.java) { ModelRunner(app, "nothing.tflite") }
    }

    @Test
    fun running_twice_gives_the_same() {
        ModelRunner(app, "trans2.tflite", useGpu = false).use { model ->
            val input = model.newInput()
            val (one, two) = List(2) { model.newOutput().also { model.run(input, it) } }
            assertTrue(one.contentEquals(two) && one.all { it.isFinite() })
        }
    }

    @Test
    fun an_output_of_the_wrong_size_is_refused() {
        ModelRunner(app, "trans2.tflite", useGpu = false).use { model ->
            assertThrows(java.nio.BufferUnderflowException::class.java) { model.run(model.newInput(), FloatArray(model.newOutput().size + 1)) }
        }
    }

    /** As [GpuResultTest], for the joint models of Pure-Vision mode. It proves something only on a phone. */
    @Test
    fun the_gpu_finds_the_same_joints_as_the_cpu() {
        for (solution in listOf(Solution.LARGE_HRNET, Solution.SMALL_HRNET)) {
            val (gpu, cpu) = listOf(true, false).map { useGpu ->
                Runner(solution, useGpu).use { runner ->
                    if (useGpu) assumeTrue("no GPU for the model here", runner.engine.hardware == "GPU")
                    repeat(8) { runner.show(Drawn.picture) }
                    runner.show(Drawn.picture)!!
                }
            }
            var far = 0f
            for ((a, b) in gpu.person.keypoints.zip(cpu.person.keypoints)) if (b.conf > 0.5f) far = max(far, hypot((a.x - b.x) * 480, (a.y - b.y) * 640))
            assertTrue("${solution.title}: a joint is $far px away", far < 8)
            for (i in 4..7) assertTrue("${solution.title}: ${BodyAngle.all[i]}", abs(gpu.angles.degrees[i] - cpu.angles.degrees[i]) < 6)
        }
    }
}

/** The loop with its two threads. The pictures come from the test, not from a camera. */
class PureVisionTest {
    private val poses = Collections.synchronizedList(mutableListOf<MeasuredPose?>())
    private val problems = CopyOnWriteArrayList<String>()
    @Volatile private var ready: String? = null

    private fun vision(solution: Solution = Solution.YOLO_POSE) = PureVision(app, solution, object : PureVision.Listener {
        override fun onReady(hardware: String) { ready = hardware }
        override fun onPicture(pose: MeasuredPose?, width: Int, height: Int) { poses += pose }
        override fun onProblem(what: String, problem: Throwable) { problems += "$what: $problem" }
    })

    private fun info(time: Long, turn: Int) = object : ImageInfo {
        override fun getTagBundle() = TagBundle.emptyBundle()
        override fun getTimestamp() = time
        override fun getRotationDegrees() = turn
        override fun populateExifData(builder: ExifData.Builder) = Unit
    }

    /** The drawn person as the sensor sees it when the phone is held upright. */
    private fun image(time: Long): FakeCameraImage {
        val lying = Drawn.picture.turned(-90)
        return FakeCameraImage(lying.width, lying.height, info = info(time, 90)) { x, y ->
            val c = lying.getPixel(x, y)
            val (r, g, b) = listOf(Color.red(c), Color.green(c), Color.blue(c))
            Yuv(16 + (66 * r + 129 * g + 25 * b) / 256, 128 + (-38 * r - 74 * g + 112 * b) / 256, 128 + (112 * r - 94 * g - 18 * b) / 256)
        }
    }

    private fun PureVision.show(image: FakeCameraImage) = cameraExecutor.submit { take(image) }.get()

    @Test
    fun pictures_go_in_and_poses_come_out_in_places_of_the_camera_image() {
        vision().use { vision ->
            waitUntil("loading", 60) { ready != null }
            for (i in 0 until 5) {
                val image = image(i * STEP)
                vision.show(image)
                assertTrue("every image is closed", image.closed)
                waitUntil("picture $i", 30) { poses.size == i + 1 }
            }
            assertEquals(emptyList<String>(), problems)
            assertNull("the first one only finds the person", poses[0])
            // The person stands upright in the picture, so lies in the image of the sensor: the head has the smaller x
            val joints = poses[4]!!.person.keypoints
            assertTrue(joints[5].x < joints[11].x && joints[11].x < joints[15].x)
        }
    }

    @Test
    fun pictures_that_come_too_fast_are_left_out() {
        vision().use { vision ->
            waitUntil("loading", 60) { ready != null }
            vision.show(image(0))
            waitUntil("the first picture", 30) { poses.size == 1 }
            val early = image(STEP / 2)
            vision.show(early)
            assertTrue(early.closed)
            Thread.sleep(300)
            assertEquals(1, poses.size)
        }
    }

    @Test
    fun before_the_models_are_loaded_images_are_only_closed() {
        vision(Solution.LARGE_HRNET).use { vision ->
            val image = image(0)
            if (ready == null) vision.show(image) else image.close()
            assertTrue(image.closed)
        }
    }

    @Test
    fun closing_right_away_breaks_nothing() {
        vision().close()
        Thread.sleep(1500)
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun turning_the_phone_starts_over() {
        vision().use { vision ->
            waitUntil("loading", 60) { ready != null }
            for (i in 0 until 3) { vision.show(image(i * STEP)); waitUntil("picture $i", 30) { poses.size == i + 1 } }
            assertNotNull(poses[2])
            vision.deviceRotation = 2 // upside down, but the picture stays: nobody stands on their head
            vision.show(image(3 * STEP))
            waitUntil("the turned picture", 30) { poses.size == 4 }
            assertNull(poses[3])
            assertEquals(emptyList<String>(), problems)
        }
    }
}
