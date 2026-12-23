package com.example.drillencoder

import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * A GPU can calculate a model wrongly without any error, as the Pixel 8 did with the models before
 * 2026-12-23. So this compares it with the CPU. It proves something only on a phone: a simulator has no
 * such GPU, and there these tests are skipped.
 */
class GpuResultTest {
    private fun compare(model: String) {
        YoloDetector(app, model).use { gpu ->
            assumeTrue("no GPU for the model here", gpu.hardware == "GPU")
            YoloDetector(app, model, useGpu = false).use { cpu ->
                val person = drawnPerson()
                for (rotation in listOf(0, 90)) {
                    val picture = person.turned(-rotation)
                    val right = cpu.detect(picture, rotation)
                    val found = gpu.detect(picture, rotation)
                    assertEquals("$model people", right.size, found.size)
                    for ((a, b) in right.single().keypoints.zip(found.single().keypoints)) {
                        assertEquals("$model confidence", a.conf, b.conf, 0.05f)
                        val away = hypot((a.x - b.x) * 480, (a.y - b.y) * 640)
                        if (a.conf > 0.5f) assertTrue("$model: a joint is $away px away", away < 3)
                    }
                }
                assertEquals("$model, one color", 0, gpu.detect(bitmap(64, 48) { _, _ -> -0x7f7f80 }, 0).size)
            }
        }
    }

    @Test
    fun yolov11n_640() = compare("yolov11n-640.tflite")

    @Test
    fun yolov11n_416() = compare("yolov11n-416.tflite")

    @Test
    fun yolov26n_640() = compare("yolov26n-640.tflite")

    @Test
    fun yolov26n_416() = compare("yolov26n-416.tflite")
}
