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
