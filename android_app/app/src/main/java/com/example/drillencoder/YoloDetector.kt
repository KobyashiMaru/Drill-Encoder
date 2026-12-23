package com.example.drillencoder

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.nio.ByteBuffer
import java.nio.MappedByteBuffer
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.gpu.GpuDelegateFactory
import org.tensorflow.lite.support.common.FileUtil

/**
 * Finds people in a picture. It runs the model on the GPU, or on the CPU when the GPU cannot take it.
 *
 * Making one takes seconds when the phone sees the model for the first time, so do it off the main thread.
 * It reuses its buffers and has no locks, so one instance belongs to one thread. Call [close] on that thread.
 *
 * @param useGpu false to compare with the CPU, which is slow but right
 */
class YoloDetector(context: Context, modelPath: String, useGpu: Boolean = true) : AutoCloseable {
    private val interpreter: Interpreter
    private var gpu: GpuDelegate? = null
    private val output: Array<Array<FloatArray>>

    /** Width and height of the picture that the model takes. */
    val inputSize: Int

    /** What runs the model: "GPU" or "CPU". */
    val hardware: String

    init {
        val model = FileUtil.loadMappedFile(context, modelPath)
        interpreter = (if (useGpu) onGpu(context, model, modelPath) else null)
            ?: Interpreter(model, Interpreter.Options().setNumThreads(4))
        hardware = if (gpu != null) "GPU" else "CPU"
        Log.i(TAG, "$modelPath runs on the $hardware")

        val shape = interpreter.getOutputTensor(0).shape()
        if (shape.size != 3 || shape[1] != PoseDecoder.VALUES) {
            close()
            throw IllegalArgumentException("Unexpected output shape: ${shape.contentToString()}")
        }
        inputSize = interpreter.getInputTensor(0).shape()[1]
        output = Array(1) { Array(shape[1]) { FloatArray(shape[2]) } }
    }

    // Only for pictures that nobody prepared on another thread
    private val preparer by lazy { ImagePreparer(inputSize) }
    private val ownInput by lazy { preparer.newInput() }

    /** The interpreter on the GPU, or null. The model can be refused as late as when the interpreter is built. */
    private fun onGpu(context: Context, model: MappedByteBuffer, modelPath: String): Interpreter? {
        var delegate: GpuDelegate? = null
        return try {
            // Android empties this folder when the app is updated, so an old program never meets a new model
            val options = GpuDelegateFactory.Options()
                .setPrecisionLossAllowed(true)
                .setInferencePreference(GpuDelegateFactory.Options.INFERENCE_PREFERENCE_SUSTAINED_SPEED)
                .setSerializationParams(context.codeCacheDir.path, "$modelPath-${model.capacity()}")
            delegate = GpuDelegate(options)
            Interpreter(model, Interpreter.Options().addDelegate(delegate)).also { gpu = delegate }
        } catch (t: Throwable) { // also an UnsatisfiedLinkError, on a phone without the GPU library
            Log.w(TAG, "The GPU cannot run $modelPath, so the CPU does: ${t.message}")
            delegate?.close()
            null
        }
    }

    /** @param input a picture from an [ImagePreparer] of [inputSize] */
    fun detect(input: ByteBuffer): List<Person> {
        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_INFERENCE)
        try {
            input.rewind()
            interpreter.run(input, output)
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

    override fun close() {
        interpreter.close()
        gpu?.close()
        gpu = null
    }

    private companion object {
        const val TAG = "YoloDetector"
    }
}
