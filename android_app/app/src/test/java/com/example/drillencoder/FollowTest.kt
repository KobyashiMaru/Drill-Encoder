package com.example.drillencoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun person(left: Float, top: Float, right: Float, bottom: Float, sure: Float = 0.9f) =
    Person(List(17) { Keypoint(if (it % 2 == 0) left else right, top + (bottom - top) * it / 16, sure) })

private fun joints(sure: (Int) -> Float) = FloatArray(51) { if (it % 3 == 2) sure(it / 3) else 100f + it }

/** One map of [height] x [width] with its highest point at x, y */
private fun map(width: Int, height: Int, x: Int, y: Int, value: Float = 0.8f) = FloatArray(width * height).also { it[y * width + x] = value }

class FollowNormalTest {
    @Test
    fun `the tallest person counts`() {
        val box = Follow.largest(listOf(person(.1f, .4f, .9f, .6f), person(.3f, .1f, .5f, .9f)), 480, 640)!!
        assertEquals(.3f * 480, box.left, .01f)
        assertEquals(.8f * 640, box.height, .01f)
    }

    @Test
    fun `in a cut-out the person in the middle counts`() {
        val middle = person(.3f, .1f, .7f, .9f, .5f)
        assertSame(middle, Follow.middle(listOf(person(.0f, .1f, .2f, .9f), middle)))
    }

    @Test
    fun `of two in the middle the surer one counts, which comes first`() {
        val first = person(.32f, .1f, .72f, .9f)
        assertSame(first, Follow.middle(listOf(first, person(.3f, .1f, .7f, .9f))))
    }

    @Test
    fun `sure joints are a person`() = assertTrue(Follow.isPerson(joints { 0.6f }))

    @Test
    fun `the next box has room around the joints`() {
        val all = joints { 0.9f }
        val box = Follow.around(all)
        assertTrue(box.left < 100f && box.top < 101f && box.right > 148f && box.bottom > 149f)
        assertEquals(100f - 4.8f - 4, box.left, .01f) // 10% of the width and 4 pixels
    }

    @Test
    fun `a tall box fills the height of the cut-out`() {
        val cut = CutOut.around(Box(200f, 100f, 260f, 500f), 192, 256, 1.25f)
        assertEquals(256 / 500f, cut.zoom, 1e-5f)
        assertEquals(230f, cut.middleX, 0f)
    }

    @Test
    fun `a wide box fills the width of the cut-out`() {
        val cut = CutOut.around(Box(0f, 100f, 400f, 200f), 192, 256, 1.25f)
        assertEquals(192 / 500f, cut.zoom, 1e-5f)
    }

    @Test
    fun `places in the cut-out go back to the picture`() {
        val cut = CutOut.around(Box(200f, 100f, 260f, 500f), 192, 256, 1.25f)
        assertEquals(230f, cut.pictureX(.5f), 1e-3f)
        assertEquals(300f, cut.pictureY(.5f), 1e-3f)
        assertEquals(50f, cut.pictureY(0f), 1e-3f)
        assertEquals(550f, cut.pictureY(1f), 1e-3f)
    }

    @Test
    fun `the highest point of a map is the joint`() {
        val out = FloatArray(6)
        Heatmaps.joints(map(48, 64, 12, 16) + map(48, 64, 24, 32, .4f), 2, 64, 48, out)
        assertEquals(listOf(.25f, .25f, .8f, .5f, .5f, .4f), out.toList())
    }

    @Test
    fun `a higher neighbor pulls the joint by a quarter`() {
        val maps = map(48, 64, 12, 16)
        maps[16 * 48 + 13] = .5f
        maps[15 * 48 + 12] = .3f
        val out = FloatArray(3)
        Heatmaps.joints(maps, 1, 64, 48, out)
        assertEquals(12.25f / 48, out[0], 1e-6f)
        assertEquals(15.75f / 64, out[1], 1e-6f)
    }
}

class FollowEdgeTest {
    @Test
    fun `nobody gives no box`() {
        assertNull(Follow.largest(emptyList(), 480, 640))
        assertNull(Follow.middle(emptyList()))
    }

    @Test
    fun `people whose joints are not sure do not count`() = assertNull(Follow.largest(listOf(person(.1f, .1f, .9f, .9f, .1f)), 480, 640))

    @Test
    fun `an unsure joint far away does not make a person larger`() {
        val small = person(.4f, .4f, .5f, .5f)
        val odd = Person(small.keypoints.dropLast(1) + Keypoint(.9f, .99f, .1f))
        assertTrue(Follow.largest(listOf(odd), 480, 640)!!.height < 70)
    }

    @Test
    fun `unsure joints are nobody`() = assertFalse(Follow.isPerson(joints { 0.29f }))

    @Test
    fun `half of the body is enough, less is not`() {
        assertTrue(Follow.isPerson(joints { if (it >= 11) 0.9f else 0.1f }))
        assertFalse(Follow.isPerson(joints { if (it >= 12) 0.9f else 0.1f }))
    }

    @Test
    fun `a sure face alone is nobody`() = assertFalse(Follow.isPerson(joints { if (it < 5) 1f else 0.1f }))

    @Test
    fun `unsure joints do not move the box`() {
        val all = joints { 0.9f }
        all[48] = 5000f; all[50] = 0.1f
        assertTrue(Follow.around(all).right < 200f)
    }

    @Test
    fun `an empty box gives a cut-out that can be used`() {
        val cut = CutOut.around(Box(100f, 100f, 100f, 100f), 192, 256, 1.25f)
        assertTrue(cut.zoom.isFinite() && cut.zoom > 0)
    }

    @Test
    fun `a joint at the edge of a map stays in it`() {
        val out = FloatArray(6)
        Heatmaps.joints(map(48, 64, 0, 0) + map(48, 64, 47, 63), 2, 64, 48, out)
        assertEquals(listOf(0f, 0f, .8f, 47 / 48f, 63 / 64f, .8f), out.toList())
    }

    @Test
    fun `how sure stays between 0 and 1`() {
        val out = FloatArray(6)
        Heatmaps.joints(map(4, 4, 1, 1, 1.3f) + FloatArray(16) { -0.2f }, 2, 4, 4, out)
        assertEquals(1f, out[2], 0f)
        assertEquals(0f, out[5], 0f)
    }
}
