package com.example.drillencoder

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A model output that starts without detections. */
private class ModelOutput(candidates: Int = 8400) {
    val values = Array(56) { FloatArray(candidates) }

    /** Writes one detection: a box from ([left], [top]), all keypoints at ([kx], [ky]). */
    fun add(
        anchor: Int, score: Float, left: Float = 0f, top: Float = 0f, size: Float = 30f,
        kx: Float = 0.5f, ky: Float = 0.25f
    ) {
        values[0][anchor] = left + size / 2
        values[1][anchor] = top + size / 2
        values[2][anchor] = size
        values[3][anchor] = size
        values[4][anchor] = score
        for (k in 0 until 17) {
            values[5 + k * 3][anchor] = kx
            values[6 + k * 3][anchor] = ky
            values[7 + k * 3][anchor] = k / 100f
        }
    }

    fun decode() = PoseDecoder.decode(values)

    /** The people, named by the x of their first keypoint. */
    fun decodedX() = decode().map { it.keypoints[0].x }

    fun firstKeypoint() = decode().single().keypoints[0]
}

class PoseDecoderNormalTest {
    private val output = ModelOutput()

    @Test
    fun `a model with a smaller input has fewer candidates`() {
        val small = ModelOutput(candidates = 3552)
        small.add(3551, score = 0.9f, kx = 0.4f)
        assertEquals(listOf(0.4f), small.decodedX())
    }

    @Test
    fun `keypoints stay as they are`() {
        output.add(0, score = 0.9f, kx = 0.4f, ky = 0.7f)
        assertEquals(0.4f, output.firstKeypoint().x, 1e-6f)
        assertEquals(0.7f, output.firstKeypoint().y, 1e-6f)
    }

    @Test
    fun `a person has 17 keypoints with their confidence, in model order`() {
        output.add(0, score = 0.9f)
        assertEquals((0 until 17).map { it / 100f }, output.decode().single().keypoints.map { it.conf })
    }

    @Test
    fun `keypoints have no depth yet`() {
        output.add(0, score = 0.9f)
        assertTrue(output.decode().single().keypoints.all {
            it.x3d == 0f && it.y3d == 0f && it.z3d == 0f && it.depthError == null
        })
    }

    @Test
    fun `each keypoint keeps its own position`() {
        output.add(0, score = 0.9f)
        for (k in 0 until 17) {
            output.values[5 + k * 3][0] = 0.05f * (k + 1)
            output.values[6 + k * 3][0] = 0.025f * (k + 1)
        }
        output.decode().single().keypoints.forEachIndexed { k, keypoint ->
            assertEquals(0.05f * (k + 1), keypoint.x, 1e-6f)
            assertEquals(0.025f * (k + 1), keypoint.y, 1e-6f)
        }
    }

    @Test
    fun `two people apart are both found`() {
        output.add(10, score = 0.9f, left = 0f, kx = 0.1f)
        output.add(20, score = 0.8f, left = 200f, kx = 0.2f)
        assertEquals(listOf(0.1f, 0.2f), output.decodedX())
    }

    @Test
    fun `people come in order of score, not of position in the output`() {
        output.add(1, score = 0.5f, left = 0f, kx = 0.1f)
        output.add(2, score = 0.9f, left = 100f, kx = 0.2f)
        output.add(3, score = 0.7f, left = 200f, kx = 0.3f)
        assertEquals(listOf(0.2f, 0.3f, 0.1f), output.decodedX())
    }

    @Test
    fun `of two boxes on one person the better score stays`() {
        // 9 px apart: IoU = 21 / 39 = 0.54
        output.add(0, score = 0.6f, left = 0f, kx = 0.1f)
        output.add(1, score = 0.8f, left = 9f, kx = 0.2f)
        assertEquals(listOf(0.2f), output.decodedX())
    }

    @Test
    fun `a cluster of boxes gives one person`() {
        for (i in 0 until 6) output.add(i, score = 0.5f + i * 0.05f, left = i.toFloat(), kx = 0.1f * (i + 1))
        assertEquals(listOf(0.6f), output.decodedX())
    }

    @Test
    fun `a removed box does not remove others`() {
        // The middle box overlaps both neighbours. The outer two overlap by 12 / 48 = 0.25 only.
        output.add(0, score = 0.9f, left = 0f, kx = 0.1f)
        output.add(1, score = 0.8f, left = 9f, kx = 0.2f)
        output.add(2, score = 0.7f, left = 18f, kx = 0.3f)
        assertEquals(listOf(0.1f, 0.3f), output.decodedX())
    }

    @Test
    fun `the result is the same as on main for random scenes`() {
        val random = Random(1)
        val reference = MainReference()
        // Only keypoints inside the picture: main took 0, 1 and everything beyond for pixels (TD-17)
        repeat(60) { scene ->
            val output = ModelOutput()
            repeat(random.nextInt(40)) {
                output.add(
                    random.nextInt(8400), score = random.nextFloat(), left = random.nextFloat() * 120,
                    top = random.nextFloat() * 60, size = 20 + random.nextFloat() * 60,
                    kx = 0.001f + random.nextFloat() * 0.998f, ky = 0.001f + random.nextFloat() * 0.998f
                )
            }
            assertEquals("scene $scene", reference.processOutput(output.values), output.decode())
        }
    }
}

class PoseDecoderEdgeTest {
    private val output = ModelOutput()

    @Test
    fun `no detection gives no people`() {
        assertTrue(output.decode().isEmpty())
    }

    @Test
    fun `a score at the threshold is not enough`() {
        output.add(0, score = 0.3f)
        assertTrue(output.decode().isEmpty())
    }

    @Test
    fun `a score just above the threshold is enough`() {
        output.add(0, score = 0.30001f)
        assertEquals(1, output.decode().size)
    }

    @Test
    fun `the first and the last anchor count`() {
        output.add(0, score = 0.9f, left = 0f, kx = 0.1f)
        output.add(8399, score = 0.8f, left = 300f, kx = 0.2f)
        assertEquals(listOf(0.1f, 0.2f), output.decodedX())
    }

    @Test
    fun `a score that is not a number is ignored`() {
        output.add(0, score = Float.NaN)
        assertTrue(output.decode().isEmpty())
    }

    @Test
    fun `boxes at the overlap threshold both stay`() {
        // 10 px apart: IoU = 20 / 40 = 0.5
        output.add(0, score = 0.8f, left = 0f, kx = 0.1f)
        output.add(1, score = 0.6f, left = 10f, kx = 0.2f)
        assertEquals(listOf(0.1f, 0.2f), output.decodedX())
    }

    @Test
    fun `boxes that share an edge both stay`() {
        output.add(0, score = 0.8f, left = 0f, kx = 0.1f)
        output.add(1, score = 0.6f, left = 30f, kx = 0.2f)
        assertEquals(listOf(0.1f, 0.2f), output.decodedX())
    }

    @Test
    fun `of two equal detections the first stays`() {
        output.add(5, score = 0.8f, kx = 0.1f)
        output.add(6, score = 0.8f, kx = 0.2f)
        assertEquals(listOf(0.1f), output.decodedX())
    }

    @Test
    fun `a small box inside a large one is another person`() {
        // IoU = 900 / 10000 = 0.09
        output.add(0, score = 0.8f, size = 100f, kx = 0.1f)
        output.add(1, score = 0.7f, size = 30f, kx = 0.2f)
        assertEquals(listOf(0.1f, 0.2f), output.decodedX())
    }

    @Test
    fun `boxes without area do not crash`() {
        output.add(0, score = 0.8f, size = 0f, kx = 0.1f)
        output.add(1, score = 0.7f, size = 0f, kx = 0.2f)
        assertEquals(listOf(0.1f, 0.2f), output.decodedX())
    }

    @Test
    fun `a keypoint at the origin stays there`() {
        output.add(0, score = 0.9f, kx = 0f, ky = 0f)
        assertEquals(0f, output.firstKeypoint().x, 0f)
        assertEquals(0f, output.firstKeypoint().y, 0f)
    }

    @Test
    fun `keypoints outside the image stay outside`() {
        output.add(0, score = 0.9f, kx = -0.05f, ky = 1.05f)
        assertEquals(-0.05f, output.firstKeypoint().x, 1e-6f)
        assertEquals(1.05f, output.firstKeypoint().y, 1e-6f)
    }

    @Test
    fun `8400 detections of one person give one person`() {
        for (anchor in 0 until 8400) output.add(anchor, score = 0.5f)
        assertEquals(1, output.decode().size)
    }

    @Test
    fun `a keypoint on the right or bottom edge stays there`() {
        output.add(0, score = 0.9f, kx = 1f, ky = 1f)
        assertEquals(1f, output.firstKeypoint().x, 0f)
        assertEquals(1f, output.firstKeypoint().y, 0f)
    }
}
