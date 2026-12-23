package com.example.drillencoder

import android.app.UiAutomation
import android.content.Context
import android.os.ParcelFileDescriptor
import android.view.Surface
import android.view.WindowManager
import com.google.ar.core.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Writes down what ARCore would be told: rotation, width, height. */
private class FakeSession(private val fails: Boolean = false) : Session() {
    val told = mutableListOf<List<Int>>()
    override fun setDisplayGeometry(rotation: Int, width: Int, height: Int) {
        if (fails) throw IllegalStateException("session is closed")
        told += listOf(rotation, width, height)
    }
}

@Suppress("DEPRECATION")
private fun displayRotation() = (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation

/** Turns the display and back. The start screen is in front, because the home screen may refuse to turn. */
private fun turningDisplay(test: (turn: (Int) -> Unit) -> Unit) = StartScreen().use {
    val settings = listOf("accelerometer_rotation", "user_rotation").associateWith { shell("settings get system $it") }
    try {
        test { rotation ->
            instrumentation.uiAutomation.setRotation(rotation)
            waitUntil("turning the display to $rotation") { displayRotation() == rotation }
        }
    } finally {
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
        waitUntil("turning the display back") { displayRotation() == Surface.ROTATION_0 }
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        // On a real phone these belong to the user
        settings.forEach { (name, value) -> if (value != "null") shell("settings put system $name $value") }
    }
}

private fun shell(command: String) =
    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
        .use { it.readBytes().decodeToString().trim() }

class DisplayRotationHelperNormalTest {
    private val helper = onMain { DisplayRotationHelper(app) }
    private val session = FakeSession()

    @Test
    fun ARCore_learns_the_size_of_the_view() {
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        assertEquals(listOf(listOf(displayRotation(), 1080, 2400)), session.told)
    }

    @Test
    fun it_is_told_once_and_not_in_every_frame() {
        helper.onSurfaceChanged(1080, 2400)
        repeat(100) { helper.updateSessionIfNeeded(session) }
        assertEquals(1, session.told.size)
    }

    @Test
    fun it_is_told_again_when_the_size_changes() {
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        helper.onSurfaceChanged(1080, 2000)
        helper.updateSessionIfNeeded(session)
        assertEquals(listOf(2400, 2000), session.told.map { it[2] })
    }

    @Test
    fun only_the_last_size_counts() {
        helper.onSurfaceChanged(1080, 2400)
        helper.onSurfaceChanged(500, 600)
        helper.updateSessionIfNeeded(session)
        assertEquals(listOf(listOf(displayRotation(), 500, 600)), session.told)
    }

    @Test
    fun a_change_of_the_display_is_passed_on_with_the_known_size() {
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        helper.onDisplayChanged(0)
        helper.updateSessionIfNeeded(session)
        assertEquals(List(2) { listOf(displayRotation(), 1080, 2400) }, session.told)
    }

    @Test
    fun a_display_that_really_turns_is_noticed() = turningDisplay { turn ->
        onMain { helper.onResume() }
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        turn(Surface.ROTATION_90)
        waitUntil("telling ARCore") { helper.updateSessionIfNeeded(session); session.told.last()[0] == Surface.ROTATION_90 }
        onMain { helper.onPause() }
    }

    @Test
    fun after_leaving_the_screen_a_turn_is_not_noticed() = turningDisplay { turn ->
        onMain { helper.onResume(); helper.onPause() }
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        turn(Surface.ROTATION_90)
        Thread.sleep(500)
        helper.updateSessionIfNeeded(session)
        assertEquals(1, session.told.size)
    }

    @Test
    fun it_knows_the_rotation_of_the_display() = turningDisplay { turn ->
        for (rotation in listOf(Surface.ROTATION_90, Surface.ROTATION_270, Surface.ROTATION_0)) {
            turn(rotation)
            assertEquals(rotation, helper.getRotation())
        }
    }
}

class DisplayRotationHelperEdgeTest {
    private val helper = onMain { DisplayRotationHelper(app) }
    private val session = FakeSession()

    @Test
    fun before_the_view_has_a_size_ARCore_is_told_nothing() {
        helper.updateSessionIfNeeded(session)
        assertEquals(emptyList<List<Int>>(), session.told)
    }

    @Test
    fun a_display_change_before_the_first_size_sends_0_x_0() {
        // Today's behavior. In the app the size always comes first, because the frame loop starts with it
        helper.onDisplayChanged(0)
        helper.updateSessionIfNeeded(session)
        assertEquals(listOf(listOf(displayRotation(), 0, 0)), session.told)
    }

    @Test
    fun a_failed_call_is_tried_again_with_the_next_frame() {
        helper.onSurfaceChanged(1080, 2400)
        assertThrows(IllegalStateException::class.java) { helper.updateSessionIfNeeded(FakeSession(fails = true)) }
        helper.updateSessionIfNeeded(session)
        assertEquals(1, session.told.size)
    }

    @Test
    fun the_same_size_again_is_sent_again() {
        repeat(2) {
            helper.onSurfaceChanged(1080, 2400)
            helper.updateSessionIfNeeded(session)
        }
        assertEquals(2, session.told.size)
    }

    @Test
    fun other_displays_that_come_and_go_do_not_matter() {
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        helper.onDisplayAdded(7)
        helper.onDisplayRemoved(7)
        helper.updateSessionIfNeeded(session)
        assertEquals(1, session.told.size)
    }

    @Test
    fun a_change_of_another_display_is_sent_too() {
        // Harmless: the values are the same
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        helper.onDisplayChanged(7)
        helper.updateSessionIfNeeded(session)
        assertEquals(session.told[0], session.told[1])
    }

    @Test
    fun leaving_without_having_come_does_not_throw() = onMain { helper.onPause() }

    @Test
    fun coming_and_leaving_twice_does_not_throw() = onMain {
        repeat(2) { helper.onResume() }
        repeat(2) { helper.onPause() }
    }

    @Test
    fun a_new_session_is_told_only_after_the_next_change() {
        // Today's behavior. MainActivity makes a new helper together with a new session
        helper.onSurfaceChanged(1080, 2400)
        helper.updateSessionIfNeeded(session)
        val second = FakeSession()
        helper.updateSessionIfNeeded(second)
        assertEquals(0, second.told.size)
        helper.onDisplayChanged(0)
        helper.updateSessionIfNeeded(second)
        assertEquals(1, second.told.size)
    }
}
