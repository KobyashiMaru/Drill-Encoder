package com.example.drillencoder

import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.test.runner.lifecycle.Stage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val ALL = listOf("yolov11n-640", "yolov11n-416", "yolov26n-640", "yolov26n-416")
private val FIRST = ALL.first()
private val LAST = ALL.last()
private val SOLUTIONS = listOf("Large HRNet + Transformer", "Small HRNet + Transformer", "YOLO Pose + Transformer")

private fun StartScreen.lastChoice() = cameraScreens.last().let { it.getStringExtra("MODEL_TYPE") to it.getStringExtra("INFERENCE_METHOD") }

class StartActivityNormalTest {
    private val screen = StartScreen()

    @After
    fun close() = screen.close()

    @Test
    fun the_menus_offer_four_models_and_two_modes() {
        assertEquals(ALL, screen.options(screen.model))
        assertEquals(listOf("ToF", "Pure Vision"), screen.options(screen.mode))
    }

    @Test
    fun pure_vision_offers_its_three_solutions() {
        screen.choose(screen.mode, "Pure Vision")
        assertEquals(SOLUTIONS, screen.options(screen.model))
        assertEquals("nothing is chosen for the user", "", screen.model.text.toString())
        screen.choose(screen.mode, "ToF")
        assertEquals(ALL, screen.options(screen.model))
    }

    @Test
    fun a_model_that_the_mode_does_not_have_makes_way_for_the_first_one() {
        screen.choose(screen.model, LAST)
        screen.choose(screen.mode, "Pure Vision")
        assertEquals(SOLUTIONS.first(), screen.model.text.toString())
        assertTrue(screen.open.isEnabled)
        screen.choose(screen.mode, "ToF")
        assertEquals(FIRST, screen.model.text.toString())
    }

    @Test
    fun at_first_nothing_is_chosen_and_the_camera_cannot_be_opened() {
        assertEquals("", screen.model.text.toString())
        assertEquals("", screen.mode.text.toString())
        assertFalse(screen.open.isEnabled)
    }

    @Test
    fun a_model_alone_is_not_enough() {
        screen.choose(screen.model, FIRST)
        assertFalse(screen.open.isEnabled)
    }

    @Test
    fun a_mode_alone_is_not_enough() {
        screen.choose(screen.mode, "ToF")
        assertFalse(screen.open.isEnabled)
    }

    @Test
    fun both_choices_turn_the_button_on_in_either_order() {
        screen.choose(screen.mode, "ToF")
        screen.choose(screen.model, FIRST)
        assertTrue(screen.open.isEnabled)
        screen.recreate() // starts from an empty button again
        screen.choose(screen.model, FIRST)
        screen.choose(screen.mode, "ToF")
        assertTrue(screen.open.isEnabled)
    }

    @Test
    fun every_combination_reaches_the_camera_screen() {
        for ((mode, models) in listOf("ToF" to ALL, "Pure Vision" to SOLUTIONS)) for (model in models) {
            screen.choose(screen.mode, mode)
            screen.choose(screen.model, model)
            screen.tapOpen()
            assertEquals(model to mode, screen.lastChoice())
        }
        assertEquals(7, screen.cameraScreens.size)
    }

    @Test
    fun a_changed_mind_counts() {
        screen.choose(screen.model, FIRST)
        screen.choose(screen.mode, "ToF")
        screen.choose(screen.model, LAST)
        screen.tapOpen()
        assertEquals(LAST to "ToF", screen.lastChoice())
    }

    @Test
    fun the_version_on_the_screen_is_the_version_of_the_app() {
        // The text is typed by hand (TD-13), so this fails when only one of them was changed
        assertEquals("Version: ${BuildConfig.VERSION_NAME}", screen.activity.findViewById<TextView>(R.id.tvVersion).text)
    }

    @Test
    fun title_menus_and_button_are_visible() {
        for (id in listOf(R.id.tvTitle, R.id.tilModel, R.id.tilInference, R.id.btnOpenCamera)) {
            val view = screen.activity.findViewById<View>(id)
            waitUntil("showing the screen") { view.isShown && view.width > 0 }
            assertEquals(1f, view.alpha)
        }
    }
}

class StartActivityEdgeTest {
    private val screen = StartScreen()

    @After
    fun close() = screen.close()

    @Test
    fun a_disabled_button_opens_nothing() {
        // As a finger does it. performClick would also work on a disabled button
        onMain {
            val now = android.os.SystemClock.uptimeMillis()
            for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                screen.open.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, action, 5f, 5f, 0))
            }
        }
        Thread.sleep(200)
        assertTrue(screen.cameraScreens.isEmpty())
    }

    @Test
    fun an_emptied_choice_turns_the_button_off_again() {
        screen.choose(screen.model, FIRST)
        screen.choose(screen.mode, "ToF")
        screen.choose(screen.model, "")
        assertFalse(screen.open.isEnabled)
    }

    @Test
    fun the_same_choice_twice_changes_nothing() {
        repeat(2) { screen.choose(screen.model, FIRST) }
        assertFalse(screen.open.isEnabled)
        repeat(2) { screen.choose(screen.mode, "ToF") }
        assertTrue(screen.open.isEnabled)
    }

    @Test
    fun a_double_tap_asks_for_the_camera_twice() {
        // Today's behavior: two camera screens lie on top of each other
        screen.choose(screen.model, FIRST)
        screen.choose(screen.mode, "ToF")
        repeat(2) { screen.tapOpen() }
        assertEquals(2, screen.cameraScreens.size)
    }

    @Test
    fun after_turning_the_phone_the_choices_still_count() {
        screen.choose(screen.mode, "Pure Vision")
        screen.choose(screen.model, SOLUTIONS.last())
        screen.recreate()
        assertEquals(SOLUTIONS.last(), screen.model.text.toString())
        assertEquals("Pure Vision", screen.mode.text.toString())
        assertTrue(screen.open.isEnabled)
    }

    @Test
    fun after_turning_the_phone_the_menus_still_offer_everything() {
        screen.choose(screen.model, LAST)
        screen.recreate()
        assertEquals(ALL, screen.options(screen.model))
        screen.choose(screen.mode, "Pure Vision")
        screen.recreate()
        assertEquals(SOLUTIONS, screen.options(screen.model))
        assertEquals(2, screen.options(screen.mode).size)
    }

    @Test
    fun choosing_again_after_turning_the_phone_turns_the_button_on() {
        screen.choose(screen.model, LAST)
        screen.choose(screen.mode, "ToF")
        screen.recreate()
        screen.choose(screen.model, LAST)
        screen.tapOpen()
        assertTrue(screen.open.isEnabled)
        assertEquals(LAST to "ToF", screen.lastChoice())
    }

    @Test
    fun the_choices_are_still_there_after_the_camera_screen() {
        screen.choose(screen.model, LAST)
        screen.choose(screen.mode, "ToF")
        screen.tapOpen()
        // The camera screen did not open here, so leave and return by hand
        onMain { instrumentation.callActivityOnPause(screen.activity); instrumentation.callActivityOnResume(screen.activity) }
        assertTrue(screen.open.isEnabled)
        screen.tapOpen()
        assertEquals(LAST to "ToF", screen.lastChoice())
    }

    @Test
    fun leaving_and_returning_makes_faded_views_visible_again() {
        onMain {
            screen.activity.findViewById<View>(R.id.tvTitle).alpha = 0f
            screen.activity.findViewById<View>(R.id.ivWormhole).visibility = View.VISIBLE
            instrumentation.callActivityOnPause(screen.activity)
            instrumentation.callActivityOnResume(screen.activity)
        }
        assertEquals(1f, screen.activity.findViewById<View>(R.id.tvTitle).alpha)
        assertEquals(View.INVISIBLE, screen.activity.findViewById<View>(R.id.ivWormhole).visibility)
    }

    @Test
    fun it_ignores_extras_that_it_does_not_know() {
        val other = Intent(app, StartActivity::class.java).putExtra("MODEL_TYPE", LAST)
        onMain { instrumentation.callActivityOnNewIntent(screen.activity, other) }
        assertEquals("", screen.model.text.toString())
    }

    @Test
    fun it_can_be_closed_while_the_particles_move() {
        onMain { screen.activity.finish() }
        screen.waitFor(screen.activity, Stage.DESTROYED)
    }
}
