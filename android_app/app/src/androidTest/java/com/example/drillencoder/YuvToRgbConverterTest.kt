package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Color
import android.media.Image
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

private fun YuvToRgbConverter.convert(image: FakeCameraImage): Bitmap =
    Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { yuvToRgb(image, it) }

private fun convert(image: FakeCameraImage) = YuvToRgbConverter(app).convert(image)

private fun convert(image: Image): Bitmap =
    Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { YuvToRgbConverter(app).yuvToRgb(image, it) }

/** Black on the left, white on the right. */
private val HALVES = { width: Int -> { x: Int, _: Int -> if (x < width / 2) Yuv.BLACK else Yuv.WHITE } }

/** The rows of a 64 px wide picture of [HALVES] that do not show them. */
private fun wrongRows(image: Bitmap) = (0 until image.height).filter { y ->
    Color.red(image.getPixel(10, y)) > 20 || Color.red(image.getPixel(50, y)) < 235
}

class YuvToRgbConverterNormalTest {

    @Test
    fun black_white_and_grey_stay_what_they_are() {
        assertColor(Color.BLACK, convert(FakeCameraImage(64, 48) { _, _ -> Yuv.BLACK }).getPixel(20, 20))
        assertColor(Color.WHITE, convert(FakeCameraImage(64, 48) { _, _ -> Yuv.WHITE }).getPixel(20, 20))
        assertColor(Color.rgb(130, 130, 130), convert(FakeCameraImage(64, 48) { _, _ -> Yuv(128, 128, 128) }).getPixel(20, 20))
    }

    @Test
    fun red_green_and_blue_are_not_mixed_up() {
        for ((yuv, rgb) in listOf(Yuv.RED to Color.RED, Yuv.GREEN to Color.GREEN, Yuv.BLUE to Color.BLUE)) {
            assertColor(rgb, convert(FakeCameraImage(64, 48) { _, _ -> yuv }).getPixel(20, 20), "$yuv", tolerance = 12)
        }
    }

    @Test
    fun left_stays_left_and_top_stays_top() {
        val image = convert(FakeCameraImage(64, 48) { x, y ->
            if (y < 24) (if (x < 32) Yuv.RED else Yuv.GREEN) else (if (x < 32) Yuv.BLUE else Yuv.WHITE)
        })
        assertColor(Color.RED, image.getPixel(10, 10), "top left", 12)
        assertColor(Color.GREEN, image.getPixel(50, 10), "top right", 12)
        assertColor(Color.BLUE, image.getPixel(10, 40), "bottom left", 12)
        assertColor(Color.WHITE, image.getPixel(50, 40), "bottom right", 12)
    }

    @Test
    fun separate_color_planes_give_the_same_as_interleaved_ones() {
        val color = { x: Int, y: Int -> if ((x / 8 + y / 8) % 2 == 0) Yuv.RED else Yuv.BLUE }
        val interleaved = convert(FakeCameraImage(64, 48, pixelStride = 2, color = color))
        assertEquals(true, convert(FakeCameraImage(64, 48, pixelStride = 1, color = color)).sameAs(interleaved))
    }

    @Test
    fun every_color_follows_the_usual_formula() {
        val random = Random(9)
        val converter = YuvToRgbConverter(app)
        repeat(50) {
            val c = Yuv(16 + random.nextInt(220), 16 + random.nextInt(225), 16 + random.nextInt(225))
            // BT.601, the standard of camera images
            val y = 1.164f * (c.y - 16)
            val expected = listOf(y + 1.596f * (c.v - 128), y - 0.813f * (c.v - 128) - 0.391f * (c.u - 128), y + 2.018f * (c.u - 128))
                .map { it.toInt().coerceIn(0, 255) }
            val actual = converter.convert(FakeCameraImage(16, 16) { _, _ -> c }).getPixel(8, 8)
            assertColor(Color.rgb(expected[0], expected[1], expected[2]), actual, "$c")
        }
    }

    @Test
    fun an_image_from_ARCore_gives_the_same_as_one_from_CameraX() {
        val color = { x: Int, y: Int -> if (y < 240) (if (x < 320) Yuv.RED else Yuv.GREEN) else (if (x < 320) Yuv.BLUE else Yuv.WHITE) }
        withAndroidImage(640, 480, color) { image ->
            assertEquals(true, convert(image).sameAs(convert(FakeCameraImage(640, 480, color = color))))
        }
    }

    @Test
    fun the_next_frame_replaces_the_last_one_in_the_same_bitmap() {
        val converter = YuvToRgbConverter(app)
        val target = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        for ((yuv, rgb) in listOf(Yuv.WHITE to Color.WHITE, Yuv.BLACK to Color.BLACK, Yuv.RED to Color.RED)) {
            converter.yuvToRgb(FakeCameraImage(64, 48) { _, _ -> yuv }, target)
            assertColor(rgb, target.getPixel(30, 30), "$yuv", 12)
        }
    }

    @Test
    fun the_sizes_of_a_camera_work_one_after_the_other() {
        val converter = YuvToRgbConverter(app)
        for ((width, height) in listOf(640 to 480, 1280 to 720, 1920 to 1080, 640 to 480)) {
            val image = converter.convert(FakeCameraImage(width, height, color = HALVES(width)))
            assertColor(Color.BLACK, image.getPixel(width / 4, height - 1), "$width x $height")
            assertColor(Color.WHITE, image.getPixel(width * 3 / 4, height - 1), "$width x $height")
        }
    }
}

class YuvToRgbConverterEdgeTest {

    @Test
    fun rows_without_padding_are_all_right() = assertEquals(emptyList<Int>(), wrongRows(convert(FakeCameraImage(64, 48, color = HALVES(64)))))

    @Test
    fun TD_9_padding_after_each_row_skews_the_image() {
        // Right would be: no wrong row
        assertEquals(38, wrongRows(convert(FakeCameraImage(64, 48, yPadding = 16, color = HALVES(64)))).size)
    }

    @Test
    fun padding_in_the_color_planes_alone_is_handled() {
        val color = { x: Int, _: Int -> if (x < 32) Yuv.RED else Yuv.BLUE }
        val expected = convert(FakeCameraImage(64, 48, color = color))
        for (pixelStride in 1..2) {
            val padded = convert(FakeCameraImage(64, 48, colorPadding = 24, pixelStride = pixelStride, color = color))
            assertEquals("pixel stride $pixelStride", true, padded.sameAs(expected))
        }
    }

    @Test
    fun TD_18_an_image_that_turns_with_the_same_pixel_count_throws() {
        val converter = YuvToRgbConverter(app)
        converter.convert(FakeCameraImage(64, 48) { _, _ -> Yuv.WHITE })
        assertThrows(RuntimeException::class.java) { converter.convert(FakeCameraImage(48, 64) { _, _ -> Yuv.WHITE }) }
    }

    @Test
    fun values_outside_the_camera_range_are_cut_off() {
        assertColor(Color.BLACK, convert(FakeCameraImage(16, 16) { _, _ -> Yuv(0, 128, 128) }).getPixel(8, 8), tolerance = 0)
        assertColor(Color.WHITE, convert(FakeCameraImage(16, 16) { _, _ -> Yuv(255, 128, 128) }).getPixel(8, 8), tolerance = 0)
    }

    @Test
    fun old_content_of_the_bitmap_disappears_and_every_pixel_is_opaque() {
        val target = bitmap(64, 48) { _, _ -> Color.argb(10, 200, 0, 0) }
        YuvToRgbConverter(app).yuvToRgb(FakeCameraImage(64, 48) { _, _ -> Yuv.BLACK }, target)
        assertEquals(64 * 48, target.count { it == Color.BLACK })
    }

    @Test
    fun a_plane_that_was_read_before_still_works() {
        val image = FakeCameraImage(64, 48, color = HALVES(64))
        image.planes.forEach { it.buffer.position(it.buffer.capacity()) }
        assertEquals(emptyList<Int>(), wrongRows(convert(image)))
    }

    @Test
    fun the_smallest_image_works() =
        assertColor(Color.WHITE, convert(FakeCameraImage(2, 2) { _, _ -> Yuv.WHITE }).getPixel(1, 1))

    @Test
    fun a_closed_image_throws_and_the_converter_goes_on() {
        val converter = YuvToRgbConverter(app)
        val target = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        var closed: Image? = null
        withAndroidImage(640, 480, { _, _ -> Yuv.WHITE }) { closed = it }
        assertThrows(IllegalStateException::class.java) { converter.yuvToRgb(closed!!, target) }
        converter.yuvToRgb(FakeCameraImage(640, 480) { _, _ -> Yuv.WHITE }, target)
        assertColor(Color.WHITE, target.getPixel(300, 200))
    }

    @Test
    fun two_threads_do_not_mix_their_images() {
        val converter = YuvToRgbConverter(app)
        val pool = Executors.newFixedThreadPool(2)
        val jobs = listOf(Yuv.BLACK to Color.BLACK, Yuv.WHITE to Color.WHITE).map { (yuv, rgb) ->
            Callable {
                val image = FakeCameraImage(64, 48) { _, _ -> yuv }
                repeat(50) { assertColor(rgb, converter.convert(image).getPixel(30, 30), "$yuv") }
            }
        }
        pool.invokeAll(jobs).forEach { it.get() }
        pool.shutdown()
    }
}
