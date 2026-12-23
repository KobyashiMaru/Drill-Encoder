package com.example.drillencoder

import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.Looper
import android.view.Surface
import com.google.ar.core.Frame
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A frame of ARCore that says whether the geometry changed, and maps the corners with [map]. */
private class FakeFrame(var changed: Boolean = true, val map: (x: Float, y: Float) -> Pair<Float, Float> = { x, y -> x to y }) : Frame() {
    var mapped = 0

    override fun hasDisplayGeometryChanged() = changed

    @Deprecated("The app uses it")
    override fun transformDisplayUvCoords(from: FloatBuffer, to: FloatBuffer) {
        mapped++
        for (i in 0 until from.limit() step 2) map(from.get(i), from.get(i + 1)).let { (x, y) -> to.put(i, x); to.put(i + 1, y) }
    }
}

/** Gives a test an OpenGL surface in memory and a camera picture to draw. */
abstract class GlTest {
    private lateinit var display: EGLDisplay
    private lateinit var context: EGLContext
    private lateinit var surface: EGLSurface
    private val pictures = mutableListOf<SurfaceTexture>()
    internal val renderer = BackgroundRenderer()

    @Before
    fun openGl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val configs = arrayOfNulls<EGLConfig>(1)
        val wanted = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_NONE)
        EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, IntArray(1), 0)
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 64, EGL14.EGL_HEIGHT, 64, EGL14.EGL_NONE), 0)
        assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
        clear()
    }

    @After
    fun closeGl() {
        pictures.forEach { it.release() }
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
    }

    fun clear() {
        GLES20.glClearColor(1f, 0f, 1f, 1f) // Magenta, which no picture contains
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
    }

    /** Lets the camera of the renderer show red, green, blue and white, clockwise from the top left. */
    fun camera() = SurfaceTexture(renderer.getTextureId()).also { it.setDefaultBufferSize(64, 64); pictures += it; show(it) }

    fun show(camera: SurfaceTexture, vararg colors: Int = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)) {
        val ready = CountDownLatch(1)
        camera.setOnFrameAvailableListener({ ready.countDown() }, Handler(Looper.getMainLooper()))
        val target = Surface(camera)
        val canvas = target.lockCanvas(null)
        val places = listOf(0f to 0f, 32f to 0f, 32f to 32f, 0f to 32f)
        for ((color, place) in colors.toList().zip(places)) {
            canvas.drawRect(place.first, place.second, place.first + 32, place.second + 32, Paint().also { it.color = color })
        }
        target.unlockCanvasAndPost(canvas)
        assertTrue("no picture arrived", ready.await(5, TimeUnit.SECONDS))
        camera.updateTexImage()
        target.release()
    }

    /** A pixel of the 64x64 surface, counted from the top left. */
    fun pixel(x: Int, y: Int): Int {
        val rgba = ByteBuffer.allocateDirect(4)
        GLES20.glReadPixels(x, 63 - y, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba)
        return Color.rgb(rgba.get(0).toInt() and 255, rgba.get(1).toInt() and 255, rgba.get(2).toInt() and 255)
    }

    fun assertCorners(topLeft: Int, topRight: Int, bottomRight: Int, bottomLeft: Int) {
        assertColor(topLeft, pixel(16, 16), "top left")
        assertColor(topRight, pixel(48, 16), "top right")
        assertColor(bottomRight, pixel(48, 48), "bottom right")
        assertColor(bottomLeft, pixel(16, 48), "bottom left")
    }

    fun isOn(state: Int) = GLES20.glIsEnabled(state)
    fun depthMask() = IntArray(1).also { GLES20.glGetIntegerv(GLES20.GL_DEPTH_WRITEMASK, it, 0) }[0] != 0
    fun assertNoGlError() = assertEquals(GLES20.GL_NO_ERROR, GLES20.glGetError())
}

class BackgroundRendererNormalTest : GlTest() {

    @Test
    fun it_has_a_texture_for_ARCore_after_the_start() {
        renderer.createOnGlThread()
        assertTrue(renderer.getTextureId() > 0)
        assertNoGlError()
    }

    @Test
    fun the_camera_picture_is_upright_and_not_mirrored() {
        renderer.createOnGlThread()
        camera()
        renderer.draw(FakeFrame())
        assertCorners(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
        assertNoGlError()
    }

    @Test
    fun the_picture_fills_the_view_to_its_edges() {
        renderer.createOnGlThread()
        camera()
        renderer.draw(FakeFrame())
        for ((x, y, color) in listOf(Triple(0, 0, Color.RED), Triple(63, 0, Color.GREEN), Triple(63, 63, Color.BLUE), Triple(0, 63, Color.WHITE))) {
            assertColor(color, pixel(x, y), "$x, $y")
        }
    }

    @Test
    fun the_next_picture_replaces_the_last_one() {
        renderer.createOnGlThread()
        val camera = camera()
        renderer.draw(FakeFrame())
        show(camera, Color.WHITE, Color.BLUE, Color.GREEN, Color.RED)
        renderer.draw(FakeFrame(changed = false))
        assertCorners(Color.WHITE, Color.BLUE, Color.GREEN, Color.RED)
    }

    @Test
    fun a_turned_display_turns_the_picture_as_ARCore_says() {
        renderer.createOnGlThread()
        camera()
        renderer.draw(FakeFrame(map = { x, y -> 1 - x to 1 - y }))
        assertCorners(Color.BLUE, Color.WHITE, Color.RED, Color.GREEN)
    }

    @Test
    fun a_cut_of_the_picture_is_enlarged_as_ARCore_says() {
        renderer.createOnGlThread()
        camera()
        renderer.draw(FakeFrame(map = { x, y -> x * 0.4f to y * 0.4f }))
        assertCorners(Color.RED, Color.RED, Color.RED, Color.RED)
    }

    @Test
    fun corners_are_mapped_only_when_the_geometry_changed() {
        renderer.createOnGlThread()
        camera()
        val frame = FakeFrame()
        renderer.draw(frame)
        frame.changed = false
        repeat(3) { renderer.draw(frame) }
        assertEquals(1, frame.mapped)
        assertCorners(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
    }

    @Test
    fun things_drawn_afterwards_are_not_hidden_by_the_picture() {
        renderer.createOnGlThread()
        camera()
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        renderer.draw(FakeFrame())
        assertTrue("depth test is on again", isOn(GLES20.GL_DEPTH_TEST))
        assertTrue("depth can be written again", depthMask())
    }

    @Test
    fun the_view_of_a_phone_with_other_proportions_works() {
        renderer.createOnGlThread()
        camera()
        GLES20.glViewport(0, 0, 32, 64)
        renderer.draw(FakeFrame())
        assertColor(Color.RED, pixel(8, 16))
        assertColor(Color.GREEN, pixel(24, 16))
        assertColor(Color.MAGENTA, pixel(48, 16), "outside the view")
    }
}

class BackgroundRendererEdgeTest : GlTest() {

    @Test
    fun before_the_start_there_is_no_texture() = assertEquals(-1, renderer.getTextureId())

    @Test
    fun drawing_before_the_start_changes_nothing() {
        renderer.draw(FakeFrame(changed = false))
        assertColor(Color.MAGENTA, pixel(32, 32))
        assertNoGlError()
    }

    @Test
    fun before_the_first_geometry_the_picture_is_one_color() {
        // All corners point at the same place. ARCore reports a change with its first frame, so nobody sees it
        renderer.createOnGlThread()
        camera()
        renderer.draw(FakeFrame(changed = false))
        assertCorners(Color.RED, Color.RED, Color.RED, Color.RED)
    }

    @Test
    fun a_camera_without_a_picture_draws_black() {
        renderer.createOnGlThread()
        renderer.draw(FakeFrame())
        assertColor(Color.BLACK, pixel(32, 32))
    }

    @Test
    fun a_second_start_gives_a_new_texture_that_works() {
        // After the surface was lost and made again
        renderer.createOnGlThread()
        val first = renderer.getTextureId()
        renderer.createOnGlThread()
        assertNotEquals(first, renderer.getTextureId())
        camera()
        renderer.draw(FakeFrame())
        assertCorners(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
    }

    @Test
    fun a_frame_that_fails_leaves_the_renderer_usable() {
        renderer.createOnGlThread()
        camera()
        assertThrows(IllegalStateException::class.java) {
            renderer.draw(FakeFrame(map = { _, _ -> throw IllegalStateException("session is paused") }))
        }
        renderer.draw(FakeFrame())
        assertCorners(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
    }

    @Test
    fun corners_outside_the_picture_repeat_its_edge() {
        renderer.createOnGlThread()
        camera()
        renderer.draw(FakeFrame(map = { x, y -> x + 2 to y + 2 }))
        assertCorners(Color.BLUE, Color.BLUE, Color.BLUE, Color.BLUE)
    }

    @Test
    fun a_depth_test_that_was_off_is_on_afterwards() {
        renderer.createOnGlThread()
        camera()
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        renderer.draw(FakeFrame())
        assertTrue(isOn(GLES20.GL_DEPTH_TEST))
    }

    @Test
    fun many_frames_leave_no_error() {
        renderer.createOnGlThread()
        camera()
        repeat(300) { renderer.draw(FakeFrame(changed = it % 2 == 0)) }
        assertCorners(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
        assertNoGlError()
    }
}
