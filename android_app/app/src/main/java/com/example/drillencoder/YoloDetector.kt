package com.example.drillencoder

import android.content.Context
import android.graphics.Bitmap
import java.nio.ByteBuffer

/**
 * Finds people in a picture. It runs the model on the GPU, or on the CPU when the GPU cannot take it.
 *
 * Making one takes seconds when the phone sees the model for the first time, so do it off the main thread.
 * It reuses its buffers and has no locks, so one instance belongs to one thread. Call [close] on that thread.
 *
 * @param useGpu false to compare with the CPU, which is slow but right
 */
class YoloDetector(context: Context, modelPath: String, useGpu: Boolean = true) : AutoCloseable {
    private val model = ModelRunner(context, modelPath, useGpu)
    private val output: Array<Array<FloatArray>>

    /** Width and height of the picture that the model takes. */
    val inputSize: Int = model.inputShape[1]

    /** What runs the model: "GPU" or "CPU". */
    val hardware: String get() = model.hardware

    init {
        val shape = model.outputShape
        if (shape.size != 3 || shape[1] != PoseDecoder.VALUES) {
            close()
            throw IllegalArgumentException("Unexpected output shape: ${shape.contentToString()}")
        }
        output = Array(1) { Array(shape[1]) { FloatArray(shape[2]) } }
    }

    // Only for pictures that nobody prepared on another thread
    private val preparer by lazy { ImagePreparer(inputSize) }
    private val ownInput by lazy { preparer.newInput() }

    /** @param input a picture from an [ImagePreparer] of [inputSize] */
    fun detect(input: ByteBuffer): List<Person> {
        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_INFERENCE)
        try {
            model.run(input, output)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.YOLO_INFERENCE)
        }
        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_POSTPROCESS)
        try {
            return PoseDecoder.decode(output[0])
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.YOLO_POSTPROCESS)
        }
    }

    /** Prepares the picture and finds the people, one after the other on this thread. */
    fun detect(bitmap: Bitmap, rotation: Int): List<Person> {
        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_PREPROCESS)
        try {
            preparer.prepare(bitmap, rotation, ownInput)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.YOLO_PREPROCESS)
        }
        return detect(ownInput)
    }

    override fun close() = model.close()
}
