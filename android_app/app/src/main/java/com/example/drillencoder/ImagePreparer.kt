package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns a camera picture into the input of the model: upright, stretched to [size] x [size], RGB from 0 to 1.
 *
 * It reuses its buffers and has no locks, so one instance belongs to one thread. The inputs that it fills
 * can be handed to another thread.
 */
class ImagePreparer(private val size: Int) {
    private val picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(picture)
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) // nothing of the last picture may shine through
    }
    private val pixels = IntArray(size * size)
    private val values = FloatArray(size * size * 3)
    private val share = FloatArray(256) { it / 255f }

    /** An empty input for the model. Make each one once and use it again. */
    fun newInput(): ByteBuffer = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())

    /**
     * @param rotation degrees to turn [bitmap] clockwise so that a person stands upright. Only whole quarter
     * turns count
     */
    fun prepare(bitmap: Bitmap, rotation: Int, input: ByteBuffer) {
        require(!bitmap.isRecycled) { "The picture is recycled" } // drawing it would end the app, not throw
        matrix.setScale(size.toFloat() / bitmap.width, size.toFloat() / bitmap.height)
        matrix.postRotate(rotation / 90 * 90f, size / 2f, size / 2f)
        canvas.drawBitmap(bitmap, matrix, paint)
        picture.getPixels(pixels, 0, size, 0, 0, size, size)
        var next = 0
        for (pixel in pixels) {
            values[next++] = share[(pixel shr 16) and 255]
            values[next++] = share[(pixel shr 8) and 255]
            values[next++] = share[pixel and 255]
        }
        input.rewind()
        input.asFloatBuffer().put(values)
    }
}
