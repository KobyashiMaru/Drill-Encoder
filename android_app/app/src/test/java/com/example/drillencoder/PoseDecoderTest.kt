package com.example.drillencoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseDecoderTest {

    private val output = Array(56) { FloatArray(8400) }

    /** Writes one detection: a 30x30 box whose left edge is at [left], all keypoints at ([kx], [ky]). */
    private fun detection(anchor: Int, score: Float, left: Float = 0f, kx: Float = 320f, ky: Float = 160f) {
        output[0][anchor] = left + 15f
        output[1][anchor] = 15f
        output[2][anchor] = 30f
        output[3][anchor] = 30f
        output[4][anchor] = score
        for (k in 0 until 17) {
            output[5 + k * 3][anchor] = kx
            output[6 + k * 3][anchor] = ky
            output[7 + k * 3][anchor] = k / 100f
        }
    }

    /** The people, named by the x of their first keypoint. */
    private fun decodedX() = PoseDecoder.decode(output).map { it.keypoints[0].x }

    @Test
    fun `no detection gives no people`() {
        assertTrue(PoseDecoder.decode(output).isEmpty())
    }

    @Test
    fun `a score must be above the threshold`() {
        detection(0, score = 0.3f)
        assertTrue(PoseDecoder.decode(output).isEmpty())
        detection(8399, score = 0.31f)
        assertEquals(1, PoseDecoder.decode(output).size)
    }

    @Test
    fun `pixel keypoints are divided by the input size`() {
        detection(0, score = 0.9f, kx = 320f, ky = 160f)
        val keypoint = PoseDecoder.decode(output).single().keypoints[0]
        assertEquals(0.5f, keypoint.x, 1e-6f)
        assertEquals(0.25f, keypoint.y, 1e-6f)
    }

    @Test
    fun `normalized keypoints stay as they are`() {
        detection(0, score = 0.9f, kx = 0.4f, ky = 0.7f)
        val keypoint = PoseDecoder.decode(output).single().keypoints[0]
        assertEquals(0.4f, keypoint.x, 1e-6f)
        assertEquals(0.7f, keypoint.y, 1e-6f)
    }

    @Test
    fun `a person has 17 keypoints in model order and no depth yet`() {
        detection(0, score = 0.9f)
        val keypoints = PoseDecoder.decode(output).single().keypoints
        assertEquals((0 until 17).map { it / 100f }, keypoints.map { it.conf })
        assertTrue(keypoints.all { it.x3d == 0f && it.y3d == 0f && it.z3d == 0f && it.depthError == null })
    }

    @Test
    fun `of two boxes on one person the better score stays`() {
        // 9 px apart: IoU = 21 / 39 = 0.54
        detection(0, score = 0.6f, left = 0f, kx = 0.1f)
        detection(1, score = 0.8f, left = 9f, kx = 0.2f)
        assertEquals(listOf(0.2f), decodedX())
    }

    @Test
    fun `boxes at the overlap threshold both stay, best score first`() {
        // 10 px apart: IoU = 20 / 40 = 0.5
        detection(0, score = 0.6f, left = 0f, kx = 0.1f)
        detection(1, score = 0.8f, left = 10f, kx = 0.2f)
        assertEquals(listOf(0.2f, 0.1f), decodedX())
    }

    @Test
    fun `a removed box does not remove others`() {
        // The middle box overlaps both neighbours. The outer two overlap by 12 / 48 = 0.25 only.
        detection(0, score = 0.9f, left = 0f, kx = 0.1f)
        detection(1, score = 0.8f, left = 9f, kx = 0.2f)
        detection(2, score = 0.7f, left = 18f, kx = 0.3f)
        assertEquals(listOf(0.1f, 0.3f), decodedX())
    }
}
