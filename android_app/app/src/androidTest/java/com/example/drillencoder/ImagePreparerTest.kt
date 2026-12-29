package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.BufferOverflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SIDE = 16

private fun ByteBuffer.values() = FloatArray(capacity() / 4).also { rewind(); asFloatBuffer().get(it) }

private fun ImagePreparer.values(picture: Bitmap, rotation: Int = 0) = newInput().also { prepare(picture, rotation, it) }.values()

/** The color at this place of the input, as Android writes colors. */
private fun FloatArray.color(x: Int, y: Int, side: Int = SIDE): Int {
    fun value(channel: Int) = Math.round(this[(y * side + x) * 3 + channel] * 255)
    return Color.rgb(value(0), value(1), value(2))
}

/** The colors in the four corners: top left, top right, bottom right, bottom left. */
private fun FloatArray.corners() = listOf(color(1, 1), color(SIDE - 2, 1), color(SIDE - 2, SIDE - 2), color(1, SIDE - 2))

/** A cut-out of [SIDE] x [SIDE] with the point [x], [y] of the upright picture in the middle. */
private fun ImagePreparer.cut(picture: Bitmap, x: Float, y: Float, zoom: Float = 1f, rotation: Int = 0, background: Int = 114) =
    newInput().also { prepareCutOut(picture, rotation, CutOut(x, y, zoom, SIDE, SIDE), background, it) }.values()

private fun plain(color: Int, width: Int = SIDE, height: Int = SIDE) = bitmap(width, height) { _, _ -> color }

/** Red, green, blue and yellow, clockwise from the top left. */
private fun quarters(width: Int = SIDE, height: Int = SIDE) = bitmap(width, height) { x, y ->
    if (y < height / 2) { if (x < width / 2) Color.RED else Color.GREEN } else { if (x < width / 2) Color.YELLOW else Color.BLUE }
}

class ImagePreparerNormalTest {
    private val preparer = ImagePreparer(SIDE)

    @Test
    fun an_input_has_four_bytes_for_each_color_value() {
        assertEquals(SIDE * SIDE * 3 * 4, preparer.newInput().capacity())
        assertEquals(416 * 416 * 3 * 4, ImagePreparer(416).newInput().capacity())
    }

    @Test
    fun an_input_is_made_for_native_code() {
        val input = preparer.newInput()
        assertTrue(input.isDirect)
        assertEquals(ByteOrder.nativeOrder(), input.order())
    }

    @Test
    fun colors_become_red_green_and_blue_from_0_to_1() {
        val values = preparer.values(plain(Color.rgb(51, 102, 204)))
        for (i in values.indices step 3) assertArrayEquals(floatArrayOf(0.2f, 0.4f, 0.8f), values.copyOfRange(i, i + 3), 1e-6f)
    }

    @Test
    fun a_picture_of_the_right_size_comes_through_unchanged() {
        val random = Random(1)
        val colors = IntArray(SIDE * SIDE) { random.nextInt() or (255 shl 24) }
        val values = preparer.values(bitmap(SIDE, SIDE) { x, y -> colors[y * SIDE + x] })
        for (y in 0 until SIDE) for (x in 0 until SIDE) assertEquals("$x, $y", colors[y * SIDE + x], values.color(x, y))
    }

    @Test
    fun the_picture_is_turned_clockwise() {
        val (red, green, blue, yellow) = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        assertEquals(listOf(red, green, blue, yellow), preparer.values(quarters(), 0).corners())
        assertEquals(listOf(yellow, red, green, blue), preparer.values(quarters(), 90).corners())
        assertEquals(listOf(blue, yellow, red, green), preparer.values(quarters(), 180).corners())
        assertEquals(listOf(green, blue, yellow, red), preparer.values(quarters(), 270).corners())
    }

    @Test
    fun a_camera_picture_is_stretched_to_a_square() {
        for (rotation in listOf(0, 90, 180, 270)) {
            assertEquals("$rotation", preparer.values(quarters(), rotation).corners(), preparer.values(quarters(640, 480), rotation).corners())
        }
    }

    @Test
    fun nothing_of_the_last_picture_stays() {
        val input = preparer.newInput()
        preparer.prepare(quarters(), 90, input)
        preparer.prepare(plain(Color.BLACK), 0, input)
        assertTrue(input.values().all { it == 0f })
    }

    @Test
    fun two_inputs_keep_two_pictures() {
        val first = preparer.newInput().also { preparer.prepare(plain(Color.RED), 0, it) }
        val second = preparer.newInput().also { preparer.prepare(plain(Color.BLUE), 0, it) }
        assertEquals(Color.RED, first.values().color(5, 5))
        assertEquals(Color.BLUE, second.values().color(5, 5))
    }

    @Test
    fun the_picture_itself_does_not_change() {
        val picture = quarters()
        preparer.values(picture, 90)
        assertTrue(picture.sameAs(quarters()))
    }
}

class ImagePreparerEdgeTest {
    private val preparer = ImagePreparer(SIDE)

    @Test
    fun black_is_exactly_0_and_white_exactly_1() {
        assertTrue(preparer.values(plain(Color.BLACK)).all { it == 0f })
        assertTrue(preparer.values(plain(Color.WHITE)).all { it == 1f })
    }

    @Test
    fun the_last_picture_does_not_shine_through_a_transparent_one() {
        preparer.values(plain(Color.WHITE))
        assertTrue(preparer.values(plain(Color.TRANSPARENT)).all { it == 0f })
    }

    @Test
    fun a_picture_of_one_pixel_fills_the_input() {
        val values = preparer.values(plain(Color.RED, 1, 1), 90)
        for (y in 0 until SIDE) for (x in 0 until SIDE) assertEquals("$x, $y", Color.RED, values.color(x, y))
    }

    @Test
    fun a_long_and_flat_picture_fills_the_input() {
        for (rotation in listOf(0, 90)) {
            val values = preparer.values(plain(Color.GREEN, 1000, 3), rotation)
            for (y in 0 until SIDE) for (x in 0 until SIDE) assertEquals("$rotation: $x, $y", Color.GREEN, values.color(x, y))
        }
    }

    @Test
    fun a_turn_below_0_or_above_360_works() {
        assertArrayEquals(preparer.values(quarters(), 270), preparer.values(quarters(), -90), 0.01f)
        assertArrayEquals(preparer.values(quarters(), 90), preparer.values(quarters(), 450), 0.01f)
    }

    @Test
    fun only_whole_quarter_turns_count() {
        assertArrayEquals(preparer.values(quarters(), 0), preparer.values(quarters(), 89), 0f)
        assertArrayEquals(preparer.values(quarters(), 90), preparer.values(quarters(), 100), 0f)
    }

    @Test
    fun the_picture_size_may_change_between_two_pictures() {
        val expected = preparer.values(quarters()).corners()
        for ((width, height) in listOf(640 to 480, 480 to 640, 32 to 32)) {
            assertEquals("$width x $height", expected, preparer.values(quarters(width, height)).corners())
        }
    }

    @Test
    fun a_picture_with_16_bits_per_pixel_works() {
        val picture = Bitmap.createBitmap(40, 30, Bitmap.Config.RGB_565).apply { eraseColor(Color.BLUE) }
        assertEquals(Color.BLUE, preparer.values(picture).color(8, 8))
    }

    @Test
    fun an_input_that_is_too_small_throws_and_the_next_one_works() {
        val small = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        assertThrows(BufferOverflowException::class.java) { preparer.prepare(quarters(), 0, small) }
        assertEquals(Color.RED, preparer.values(quarters()).color(1, 1))
    }

    @Test
    fun a_recycled_picture_throws_and_the_next_one_works() {
        val gone = quarters().apply { recycle() }
        assertThrows(RuntimeException::class.java) { preparer.values(gone) }
        assertEquals(Color.RED, preparer.values(quarters()).color(1, 1))
    }
}

class CutOutPictureNormalTest {
    private val preparer = ImagePreparer(SIDE)

    /** 64 x 48, each pixel says where it is: red is 4 times x, green 4 times y. */
    private val places = bitmap(64, 48) { x, y -> Color.rgb(4 * x, 4 * y, 0) }

    @Test
    fun it_shows_the_pixels_around_the_middle() {
        val cut = preparer.cut(places, 30f, 20f)
        // As in OpenCV: pixel 8 of 16 shows the pixel in the middle
        assertColor(Color.rgb(4 * 30, 4 * 20, 0), cut.color(8, 8), tolerance = 1)
        assertColor(Color.rgb(4 * 22, 4 * 12, 0), cut.color(0, 0), tolerance = 1)
        assertColor(Color.rgb(4 * 37, 4 * 27, 0), cut.color(15, 15), tolerance = 1)
    }

    @Test
    fun zoom_enlarges() {
        val cut = preparer.cut(places, 30f, 20f, zoom = 2f)
        assertColor(Color.rgb(4 * 30, 4 * 20, 0), cut.color(8, 8), tolerance = 1)
        assertColor(Color.rgb(4 * 27, 4 * 17, 0), cut.color(2, 2), tolerance = 1)
    }

    @Test
    fun it_looks_the_same_however_the_phone_is_held() {
        val upright = preparer.cut(places, 20f, 30f)
        for (rotation in listOf(90, 180, 270)) {
            val turned = preparer.cut(places.turned(-rotation), 20f, 30f, rotation = rotation)
            for (i in upright.indices) assertEquals("rotation $rotation, value $i", upright[i], turned[i], 0.01f)
        }
    }

    @Test
    fun outside_of_the_picture_is_the_background() {
        val cut = preparer.cut(places, 0f, 0f)
        assertColor(Color.rgb(114, 114, 114), cut.color(2, 2), tolerance = 1)
        assertColor(Color.rgb(4 * 5, 4 * 5, 0), cut.color(13, 13), tolerance = 1)
        assertColor(Color.BLACK, preparer.cut(places, 0f, 0f, background = 0).color(2, 2), tolerance = 1)
    }

    @Test
    fun a_cut_out_can_be_taller_than_wide() {
        val tall = ImagePreparer(6, 8)
        val input = tall.newInput()
        assertEquals(6 * 8 * 3 * 4, input.capacity())
        tall.prepareCutOut(places, 0, CutOut(30f, 20f, 1f, 6, 8), 0, input)
        assertColor(Color.rgb(4 * 30, 4 * 20, 0), input.values().let { v -> Color.rgb((v[(4 * 6 + 3) * 3] * 255).toInt(), (v[(4 * 6 + 3) * 3 + 1] * 255).toInt(), 0) }, tolerance = 2)
    }
}

class CutOutPictureEdgeTest {
    private val preparer = ImagePreparer(SIDE)

    @Test
    fun nothing_of_the_last_cut_out_shines_through() {
        preparer.cut(plain(Color.RED, 64, 64), 32f, 32f)
        assertColor(Color.rgb(114, 114, 114), preparer.cut(plain(Color.RED, 64, 64), -100f, -100f).color(8, 8), tolerance = 1)
    }

    @Test
    fun a_cut_out_for_another_model_is_refused() {
        assertThrows(IllegalArgumentException::class.java) {
            preparer.prepareCutOut(plain(Color.RED), 0, CutOut(0f, 0f, 1f, SIDE, SIDE * 2), 0, preparer.newInput())
        }
    }

    @Test
    fun a_recycled_picture_is_refused() {
        val gone = plain(Color.RED).also { it.recycle() }
        assertThrows(IllegalArgumentException::class.java) { preparer.cut(gone, 8f, 8f) }
    }

    @Test
    fun the_whole_picture_needs_a_square() {
        val tall = ImagePreparer(6, 8)
        assertThrows(IllegalArgumentException::class.java) { tall.prepare(plain(Color.RED), 0, tall.newInput()) }
    }
}
