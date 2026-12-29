package com.example.drillencoder

import android.app.Instrumentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Rect
import android.media.Image
import android.media.ImageReader
import android.media.ImageWriter
import android.view.View
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Assert.assertTrue

// Names of device tests have no spaces: Android allows them only from API 30 on.

val instrumentation: Instrumentation get() = InstrumentationRegistry.getInstrumentation()

/** The app. */
val app: Context get() = instrumentation.targetContext

fun <T> onMain(block: () -> T): T {
    var result: Result<T>? = null
    instrumentation.runOnMainSync { result = runCatching(block) }
    return result!!.getOrThrow()
}

fun waitUntil(what: String, seconds: Int = 10, condition: () -> Boolean) {
    val end = System.nanoTime() + seconds * 1_000_000_000L
    while (!condition()) {
        assertTrue("$what did not happen within $seconds s", System.nanoTime() < end)
        Thread.sleep(20)
    }
}

// --- colors

fun assertColor(expected: Int, actual: Int, message: String = "", tolerance: Int = 6) {
    val names = listOf(expected, actual).map { "(${Color.red(it)}, ${Color.green(it)}, ${Color.blue(it)})" }
    val far = maxOf(abs(Color.red(expected) - Color.red(actual)), abs(Color.green(expected) - Color.green(actual)),
        abs(Color.blue(expected) - Color.blue(actual)))
    assertTrue("$message expected ${names[0]} but was ${names[1]}", far <= tolerance)
}

fun bitmap(width: Int, height: Int, color: (x: Int, y: Int) -> Int): Bitmap =
    Bitmap.createBitmap(IntArray(width * height) { color(it % width, it / width) }, width, height, Bitmap.Config.ARGB_8888)

/** Lays a view out with this size and draws it. */
fun View.draw(width: Int, height: Int): Bitmap {
    val image = Bitmap.createBitmap(maxOf(width, 1), maxOf(height, 1), Bitmap.Config.ARGB_8888)
    onMain {
        layout(0, 0, width, height)
        draw(Canvas(image))
    }
    return image
}

fun Bitmap.count(matches: (Int) -> Boolean): Int {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return pixels.count(matches)
}

// --- camera images

/** A color as cameras send it: brightness 16 to 235, and two color values around 128. */
data class Yuv(val y: Int, val u: Int, val v: Int) {
    companion object {
        val BLACK = Yuv(16, 128, 128)
        val WHITE = Yuv(235, 128, 128)
        val RED = Yuv(81, 90, 240)
        val GREEN = Yuv(145, 54, 34)
        val BLUE = Yuv(41, 240, 110)
    }
}

/**
 * A camera image as CameraX gives it. Phones differ in the unused bytes at the end of each row and in
 * whether the two color planes are interleaved ([pixelStride] 2) or not (1).
 */
class FakeCameraImage(
    private val w: Int, private val h: Int, yPadding: Int = 0, colorPadding: Int = 0, pixelStride: Int = 2,
    private val info: ImageInfo? = null, color: (x: Int, y: Int) -> Yuv
) : ImageProxy {
    private class Plane(private val data: ByteBuffer, private val row: Int, private val pixel: Int) : ImageProxy.PlaneProxy {
        override fun getRowStride() = row
        override fun getPixelStride() = pixel
        override fun getBuffer() = data
    }

    private fun plane(width: Int, height: Int, stride: Int, pixelStride: Int, value: (Int, Int) -> Int): Plane {
        val data = ByteBuffer.allocateDirect(stride * height)
        for (i in 0 until data.capacity()) data.put(i, 77) // padding that must not show up
        for (y in 0 until height) for (x in 0 until width) data.put(y * stride + x * pixelStride, value(x, y).toByte())
        return Plane(data, stride, pixelStride)
    }

    private val colorStride = w / 2 * pixelStride + colorPadding
    private val all = arrayOf<ImageProxy.PlaneProxy>(
        plane(w, h, w + yPadding, 1) { x, y -> color(x, y).y },
        plane(w / 2, h / 2, colorStride, pixelStride) { x, y -> color(x * 2, y * 2).u },
        plane(w / 2, h / 2, colorStride, pixelStride) { x, y -> color(x * 2, y * 2).v }
    )

    override fun getPlanes() = all
    override fun getWidth() = w
    override fun getHeight() = h
    override fun getFormat() = ImageFormat.YUV_420_888
    override fun getCropRect() = Rect(0, 0, w, h)
    override fun setCropRect(rect: Rect?) = Unit
    override fun getImageInfo(): ImageInfo = info ?: throw UnsupportedOperationException()
    @ExperimentalGetImage
    override fun getImage(): Image? = null
    var closed = false
        private set

    override fun close() {
        closed = true
    }
}

/** Runs [test] with a real image of Android's own class, as ARCore gives it. */
fun withAndroidImage(width: Int, height: Int, format: Int, fill: (Array<Image.Plane>) -> Unit, test: (Image) -> Unit) {
    ImageReader.newInstance(width, height, format, 2).use { reader ->
        val ready = CountDownLatch(1)
        reader.setOnImageAvailableListener({ ready.countDown() }, android.os.Handler(android.os.Looper.getMainLooper()))
        ImageWriter.newInstance(reader.surface, 2).use { writer ->
            val image = writer.dequeueInputImage()
            fill(image.planes)
            writer.queueInputImage(image)
            assertTrue("no image arrived", ready.await(5, TimeUnit.SECONDS))
            reader.acquireNextImage().use(test)
        }
    }
}

fun withAndroidImage(width: Int, height: Int, color: (x: Int, y: Int) -> Yuv, test: (Image) -> Unit) =
    withAndroidImage(width, height, ImageFormat.YUV_420_888, { planes ->
        planes.forEachIndexed { i, plane ->
            val step = if (i == 0) 1 else 2
            for (y in 0 until height / step) for (x in 0 until width / step) {
                val c = color(x * step, y * step)
                plane.buffer.put(y * plane.rowStride + x * plane.pixelStride, listOf(c.y, c.u, c.v)[i].toByte())
            }
        }
    }, test)
