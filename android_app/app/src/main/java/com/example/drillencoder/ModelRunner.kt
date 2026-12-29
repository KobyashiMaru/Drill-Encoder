package com.example.drillencoder

import android.content.Context
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.gpu.GpuDelegateFactory
import org.tensorflow.lite.support.common.FileUtil

/**
 * One model file with one input and one output. It runs on the GPU, or on the CPU when the GPU cannot take it.
 *
 * Making one takes seconds when the phone sees the model for the first time, so do it off the main thread.
 * It has no locks, so one instance belongs to one thread. Call [close] on that thread.
 *
 * @param useGpu false for a small model, or to compare with the CPU, which is slow but right
 */
class ModelRunner(context: Context, modelPath: String, useGpu: Boolean = true, threads: Int = 4) : AutoCloseable {
    private val interpreter: Interpreter
    private var gpu: GpuDelegate? = null
    private val output: ByteBuffer

    val inputShape: IntArray
    val outputShape: IntArray

    /** What runs the model: "GPU" or "CPU". */
    val hardware: String

    init {
        val model = FileUtil.loadMappedFile(context, modelPath)
        interpreter = (if (useGpu) onGpu(context, model, modelPath) else null)
            ?: Interpreter(model, Interpreter.Options().setNumThreads(threads))
        hardware = if (gpu != null) "GPU" else "CPU"
        Log.i(TAG, "$modelPath runs on the $hardware")
        inputShape = interpreter.getInputTensor(0).shape()
        outputShape = interpreter.getOutputTensor(0).shape()
        output = floats(outputShape)
    }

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

    /** An empty input. Make each one once and use it again. */
    fun newInput(): ByteBuffer = floats(inputShape)

    /** An array for all values of the output. */
    fun newOutput() = FloatArray(outputShape.fold(1, Int::times))

    fun run(input: ByteBuffer, into: FloatArray) {
        input.rewind()
        output.rewind()
        interpreter.run(input, output)
        output.rewind()
        output.asFloatBuffer().get(into)
    }

    /** @param into arrays in the form of the output */
    fun run(input: ByteBuffer, into: Array<Array<FloatArray>>) {
        input.rewind()
        interpreter.run(input, into)
    }

    override fun close() {
        interpreter.close()
        gpu?.close()
        gpu = null
    }

    private companion object {
        const val TAG = "ModelRunner"

        fun floats(shape: IntArray): ByteBuffer =
            ByteBuffer.allocateDirect(4 * shape.fold(1, Int::times)).order(ByteOrder.nativeOrder())
    }
}
