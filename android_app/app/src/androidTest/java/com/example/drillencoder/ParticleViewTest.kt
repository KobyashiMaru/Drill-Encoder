package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.ViewTreeObserver
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private data class Dot(val x: Float, val y: Float, val radius: Float, val color: Int)

/** Writes down the circles instead of drawing them. */
private class Notes : Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)) {
    val dots = mutableListOf<Dot>()
    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
        dots += Dot(cx, cy, radius, paint.color)
    }
}

private fun view(width: Int = 1080, height: Int = 2400) = ParticleView(app, null).also { onMain { it.layout(0, 0, width, height) } }
private fun ParticleView.frame() = onMain { Notes().also { draw(it) }.dots.toList() }

class ParticleViewNormalTest {

    @Test
    fun there_are_50_particles() = assertEquals(50, view().frame().size)

    @Test
    fun they_start_inside_the_view() {
        repeat(20) { view().frame().forEach { assertTrue("$it", it.x in 0f..1080f && it.y in 0f..2400f) } }
    }

    @Test
    fun they_are_spread_over_the_whole_view() {
        val dots = List(5) { view().frame() }.flatten()
        for (left in listOf(true, false)) for (top in listOf(true, false)) {
            assertTrue("left $left, top $top", dots.count { (it.x < 540) == left && (it.y < 1200) == top } > 10)
        }
    }

    @Test
    fun they_are_small_and_see_through_cyan() {
        for (dot in view().frame()) {
            assertTrue("$dot", dot.radius in 2f..12f && Color.alpha(dot.color) in 50..199)
            assertEquals(Color.CYAN, dot.color or (0xFF shl 24))
        }
    }

    @Test
    fun they_move_a_little_in_every_frame() {
        val view = view()
        val before = view.frame()
        val after = view.frame()
        assertNotEquals(before, after)
        for ((a, b) in before.zip(after)) assertTrue("$a to $b", abs(a.x - b.x) <= 1f && abs(a.y - b.y) <= 1f)
    }

    @Test
    fun they_go_straight_on_in_the_middle_of_the_view() {
        val view = view()
        val frames = List(3) { view.frame() }
        for (i in 0 until 50) {
            val (a, b, c) = frames.map { it[i] }
            if (a.x in 50f..1000f && a.y in 50f..2300f) {
                assertEquals(b.x - a.x, c.x - b.x, 1e-3f)
                assertEquals(b.y - a.y, c.y - b.y, 1e-3f)
            }
        }
    }

    @Test
    fun size_and_color_of_a_particle_stay() {
        val view = view()
        val before = view.frame()
        repeat(100) { view.frame() }
        assertEquals(before.map { it.radius to it.color }, view.frame().map { it.radius to it.color })
    }

    @Test
    fun they_can_be_seen() = assertTrue(ParticleView(app, null).draw(400, 800).count { it != 0 } > 500)

    @Test
    fun on_the_start_screen_they_never_stop() {
        StartScreen().use { screen ->
            val frames = AtomicInteger()
            val listener = ViewTreeObserver.OnDrawListener { frames.incrementAndGet() }
            onMain { screen.activity.window.decorView.viewTreeObserver.addOnDrawListener(listener) }
            waitUntil("drawing 10 frames without a reason from outside") { frames.get() > 10 }
        }
    }
}

class ParticleViewEdgeTest {

    @Test
    fun before_the_view_has_a_size_there_are_none() = assertEquals(0, ParticleView(app, null).frame().size)

    @Test
    fun they_turn_around_at_the_edges() {
        val view = view(100, 100)
        repeat(2000) { frame ->
            // One step over the edge is needed to notice it
            view.frame().forEach { assertTrue("frame $frame: $it", it.x in -1f..101f && it.y in -1f..101f) }
        }
    }

    @Test
    fun a_view_of_one_pixel_works() {
        val view = view(1, 1)
        repeat(1000) { view.frame().forEach { assertTrue("$it", it.x in -1f..2f && it.y in -1f..2f) } }
    }

    @Test
    fun a_new_size_gives_new_particles_inside_it() {
        val view = view(1080, 2400)
        onMain { view.layout(0, 0, 200, 100) }
        val dots = view.frame()
        assertEquals(50, dots.size)
        dots.forEach { assertTrue("$it", it.x in 0f..200f && it.y in 0f..100f) }
    }

    @Test
    fun the_same_size_again_keeps_them() {
        val view = view()
        val before = view.frame()
        onMain { view.layout(0, 0, 1080, 2400) }
        for ((a, b) in before.zip(view.frame())) assertTrue("$a to $b", abs(a.x - b.x) <= 1f && abs(a.y - b.y) <= 1f)
    }

    @Test
    fun a_view_that_shrinks_to_nothing_and_grows_again_works() {
        val view = view()
        onMain { view.layout(0, 0, 0, 0) }
        view.frame()
        onMain { view.layout(0, 0, 300, 300) }
        view.frame().forEach { assertTrue("$it", it.x in 0f..300f && it.y in 0f..300f) }
    }

    @Test
    fun a_very_wide_view_works() {
        view(5000, 10).frame().forEach { assertTrue("$it", it.x in 0f..5000f && it.y in 0f..10f) }
    }

    @Test
    fun two_views_have_different_particles() = assertNotEquals(view().frame(), view().frame())

    @Test
    fun an_hour_of_frames_keeps_all_particles() {
        // 60 frames a second would be 216000. Every particle passes the edges many times in 20000
        val view = view(300, 300)
        repeat(20_000) { onMain { view.draw(Notes()) } }
        assertEquals(50, view.frame().size)
        view.frame().forEach { assertTrue("$it", it.x in -1f..301f && it.y in -1f..301f) }
    }
}
