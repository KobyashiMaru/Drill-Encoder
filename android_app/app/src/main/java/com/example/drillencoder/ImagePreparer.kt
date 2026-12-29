package com.example.drillencoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns a camera picture into the input of a model: upright, [width] x [height], RGB from 0 to 1. [prepare] takes the whole picture,
 * and [prepareCutOut] a part of it.
 *
 * It reuses its buffers and has no locks, so one instance belongs to one thread. The inputs that it fills
 * can be handed to another thread.
 */
class ImagePreparer(private val width: Int, private val height: Int = width) {
    private val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(picture)
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) // nothing of the last picture may shine through
    }
    private val pixels = IntArray(width * height)
    private val values = FloatArray(width * height * 3)
    private val share = FloatArray(256) { it / 255f }

    /** An empty input for the model. Make each one once and use it again. */
    fun newInput(): ByteBuffer = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())

    /**
     * Stretches the whole picture to the input, which has to be a square.
     *
     * @param rotation degrees to turn [bitmap] clockwise so that a person stands upright. Only whole quarter
     * turns count
     */
    fun prepare(bitmap: Bitmap, rotation: Int, input: ByteBuffer) {
        require(width == height) { "Only a square can take the whole picture" }
        require(!bitmap.isRecycled) { "The picture is recycled" } // drawing it would end the app, not throw
        matrix.setScale(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        matrix.postRotate(rotation / 90 * 90f, width / 2f, height / 2f)
        canvas.drawBitmap(bitmap, matrix, paint)
        write(input)
    }

    /**
     * Takes a part of the picture without changing its proportions.
     *
     * @param rotation as in [prepare]
     * @param cut in pixels of the upright picture
     * @param background gray value of what lies outside of the picture, 0 to 255
     */
    fun prepareCutOut(bitmap: Bitmap, rotation: Int, cut: CutOut, background: Int, input: ByteBuffer) {
        require(cut.width == width && cut.height == height) { "This cut-out is for another model" }
        require(!bitmap.isRecycled) { "The picture is recycled" }
        val turn = rotation / 90 * 90
        matrix.setRotate(turn.toFloat())
        matrix.postTranslate(if (turn == 90) bitmap.height.toFloat() else if (turn == 180) bitmap.width.toFloat() else 0f,
            if (turn == 180) bitmap.height.toFloat() else if (turn == 270) bitmap.width.toFloat() else 0f)
        // The models learned from cut-outs of OpenCV, which counts from the middle of a pixel and Android from its edge
        matrix.postTranslate(-cut.middleX - 0.5f, -cut.middleY - 0.5f)
        matrix.postScale(cut.zoom, cut.zoom)
        matrix.postTranslate(width / 2f + 0.5f, height / 2f + 0.5f)
        canvas.drawColor(Color.rgb(background, background, background))
        canvas.drawBitmap(bitmap, matrix, paint)
        write(input)
    }

    private fun write(input: ByteBuffer) {
        picture.getPixels(pixels, 0, width, 0, 0, width, height)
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
