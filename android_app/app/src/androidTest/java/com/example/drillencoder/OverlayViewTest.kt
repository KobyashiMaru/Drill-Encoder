package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val WIDTH = 200
private const val HEIGHT = 400
private val HIDDEN = Keypoint(0f, 0f, 0f)

private fun view() = OverlayView(app, null)

private fun OverlayView.show(vararg persons: Person, width: Int = WIDTH, height: Int = HEIGHT): Bitmap {
    onMain { setResults(persons.toList()) }
    return draw(width, height)
}

/** A person of whom only these joints were found. */
private fun person(vararg joints: Pair<Int, Keypoint>) = Person(List(17) { i -> joints.toMap()[i] ?: HIDDEN })
private fun Bitmap.isEmpty() = count { it != 0 } == 0

class OverlayViewNormalTest {

    @Test
    fun a_joint_is_a_red_dot_at_its_place() {
        val image = view().show(person(0 to Keypoint(0.25f, 0.75f, 0.9f)))
        assertColor(Color.RED, image.getPixel(50, 300))
        assertColor(Color.RED, image.getPixel(57, 300), "inside the radius of 10 px")
        assertEquals("outside the radius", 0, image.getPixel(62, 300))
    }

    @Test
    fun exactly_the_lines_of_the_skeleton_are_drawn() {
        val expected = setOf(
            5 to 6, 5 to 7, 7 to 9, 6 to 8, 8 to 10, // shoulders and arms
            5 to 11, 6 to 12, 11 to 12, // trunk
            11 to 13, 13 to 15, 12 to 14, 14 to 16, // legs
            0 to 1, 0 to 2, 1 to 3, 2 to 4, 0 to 5, 0 to 6 // head
        )
        val view = view()
        val drawn = mutableSetOf<Pair<Int, Int>>()
        for (a in 0 until 17) for (b in a + 1 until 17) {
            val image = view.show(person(a to Keypoint(0.2f, 0.2f, 0.9f), b to Keypoint(0.8f, 0.8f, 0.9f)))
            if (image.getPixel(100, 200) == Color.CYAN) drawn += a to b
        }
        assertEquals(expected, drawn)
    }

    @Test
    fun a_dot_lies_on_top_of_its_lines() {
        val image = view().show(person(5 to Keypoint(0.5f, 0.5f, 0.9f), 6 to Keypoint(0.9f, 0.5f, 0.9f)))
        assertColor(Color.RED, image.getPixel(105, 200))
        assertColor(Color.CYAN, image.getPixel(130, 200))
    }

    @Test
    fun positions_follow_the_size_of_the_view() {
        val person = person(0 to Keypoint(0.5f, 0.25f, 0.9f))
        val view = view()
        for ((width, height) in listOf(200 to 400, 400 to 200, 1080 to 2400)) {
            assertColor(Color.RED, view.show(person, width = width, height = height).getPixel(width / 2, height / 4), "$width x $height")
        }
    }

    @Test
    fun everyone_is_drawn() {
        val image = view().show(person(0 to Keypoint(0.2f, 0.5f, 0.9f)), person(0 to Keypoint(0.8f, 0.5f, 0.9f)))
        assertColor(Color.RED, image.getPixel(40, 200))
        assertColor(Color.RED, image.getPixel(160, 200))
    }

    @Test
    fun new_results_replace_the_old_ones() {
        val view = view()
        view.show(person(0 to Keypoint(0.2f, 0.5f, 0.9f)))
        val image = view.show(person(0 to Keypoint(0.8f, 0.5f, 0.9f)))
        assertEquals(0, image.getPixel(40, 200))
        assertColor(Color.RED, image.getPixel(160, 200))
    }

    @Test
    fun the_skeleton_disappears_when_nobody_is_there() {
        val view = view()
        assertTrue(!view.show(person(0 to Keypoint(0.2f, 0.5f, 0.9f))).isEmpty())
        assertTrue(view.show().isEmpty())
    }

    @Test
    fun drawing_again_without_new_results_gives_the_same() {
        val view = view()
        val person = Person(List(17) { Keypoint(0.1f + it * 0.05f, 0.9f - it * 0.05f, 0.9f) })
        assertTrue(view.show(person).sameAs(view.draw(WIDTH, HEIGHT)))
    }

    @Test
    fun missing_depth_does_not_change_the_drawing() {
        val flat = person(0 to Keypoint(0.5f, 0.5f, 0.9f))
        val measured = person(0 to Keypoint(0.5f, 0.5f, 0.9f, 1f, 2f, 3f, "no depth"))
        assertTrue(view().show(flat).sameAs(view().show(measured)))
    }
}

class OverlayViewEdgeTest {

    @Test
    fun a_confidence_of_half_is_too_low() {
        assertTrue(view().show(person(0 to Keypoint(0.5f, 0.5f, 0.5f))).isEmpty())
        assertTrue(!view().show(person(0 to Keypoint(0.5f, 0.5f, 0.501f))).isEmpty())
    }

    @Test
    fun a_line_needs_both_ends() {
        val image = view().show(person(5 to Keypoint(0.2f, 0.5f, 0.9f), 6 to Keypoint(0.8f, 0.5f, 0.4f)))
        assertColor(Color.RED, image.getPixel(40, 200))
        assertEquals(0, image.count { it == Color.CYAN })
        assertEquals(0, image.getPixel(160, 200))
    }

    @Test
    fun before_the_first_result_nothing_is_drawn() = assertTrue(view().draw(WIDTH, HEIGHT).isEmpty())

    @Test
    fun joints_that_were_not_found_leave_no_dot_in_the_corner() =
        assertEquals(0, view().show(person(0 to Keypoint(0.5f, 0.5f, 0.9f))).getPixel(0, 0))

    @Test
    fun a_person_with_too_few_or_too_many_keypoints_is_drawn_as_far_as_possible() {
        assertTrue(view().show(Person(emptyList())).isEmpty())
        val image = view().show(Person(List(6) { if (it == 5) Keypoint(0.5f, 0.5f, 0.9f) else HIDDEN }))
        assertColor(Color.RED, image.getPixel(100, 200))
        assertColor(Color.RED, view().show(Person(List(20) { if (it == 19) Keypoint(0.5f, 0.5f, 0.9f) else HIDDEN })).getPixel(100, 200))
    }

    @Test
    fun joints_outside_the_view_are_cut_off_but_their_line_goes_to_the_edge() {
        val image = view().show(person(5 to Keypoint(-0.5f, 0.5f, 0.9f), 6 to Keypoint(1.5f, 0.5f, 0.9f)))
        for (x in listOf(0, 100, 199)) assertColor(Color.CYAN, image.getPixel(x, 200), "x = $x")
        assertEquals(0, image.count { it == Color.RED })
    }

    @Test
    fun a_joint_on_the_corner_is_drawn_as_a_quarter() {
        val image = view().show(person(0 to Keypoint(1f, 1f, 0.9f)))
        assertColor(Color.RED, image.getPixel(WIDTH - 1, HEIGHT - 1))
    }

    @Test
    fun values_that_are_not_numbers_do_not_stop_the_rest() {
        val broken = person(5 to Keypoint(Float.NaN, Float.NaN, 0.9f), 6 to Keypoint(Float.POSITIVE_INFINITY, 0f, 0.9f))
        val image = view().show(broken, person(0 to Keypoint(0.5f, 0.5f, 0.9f)))
        assertColor(Color.RED, image.getPixel(100, 200))
        assertTrue(view().show(person(0 to Keypoint(0.5f, 0.5f, Float.NaN))).isEmpty())
    }

    @Test
    fun a_view_without_size_does_not_crash() {
        view().show(person(0 to Keypoint(0.5f, 0.5f, 0.9f)), width = 0, height = 0)
    }

    @Test
    fun both_ends_at_the_same_place_give_a_dot() {
        val image = view().show(person(5 to Keypoint(0.5f, 0.5f, 0.9f), 6 to Keypoint(0.5f, 0.5f, 0.9f)))
        assertColor(Color.RED, image.getPixel(100, 200))
    }
}
