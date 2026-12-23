package com.example.drillencoder

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.nnapi.NnApiDelegate
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.Delegate
import android.os.Build
import org.tensorflow.lite.support.common.FileUtil
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp

class YoloDetector(context: Context, modelPath: String) {
    private var interpreter: Interpreter
    private val inputSize = PoseDecoder.INPUT_SIZE

    init {
        val model = FileUtil.loadMappedFile(context, modelPath)
        val options = Interpreter.Options()
        var delegate: Delegate?

        try {
            // 1. Priority: Try NNAPI first (Best for NPU)
            // Only try on newer Android versions where drivers are more stable (e.g., Android 10+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                delegate = NnApiDelegate()
                options.addDelegate(delegate)
                android.util.Log.d("YoloDetector", "Initialized using NNAPI")
            } else {
                // On older phones, NNAPI is risky. Skip to GPU.
                throw RuntimeException("NNAPI too old")
            }
        } catch (e: Exception) {
            // NNAPI Failed. Clean up if partial init happened
            android.util.Log.w("YoloDetector", "NNAPI initialization failed: ${e.message}. Falling back to GPU.")
            // delegate = null // Removed redundant assignment
            options.setUseNNAPI(false) // clear flag if any

            // 2. Fallback: Try GPU Delegate (Very stable, good speed)
            try {
                val compatList = CompatibilityList()
                if (compatList.isDelegateSupportedOnThisDevice) {
                    delegate = GpuDelegate(compatList.bestOptionsForThisDevice)
                    options.addDelegate(delegate)
                    android.util.Log.d("YoloDetector", "Initialized using GPU")
                } else {
                    // 3. Fallback: CPU (Universal, slow but safe)
                    // Default options use CPU with XNNPACK (automatically enabled)
                    android.util.Log.d("YoloDetector", "GPU not supported. Falling back to CPU")
                    options.setNumThreads(4) // standard optimization
                }
            } catch (e: Exception) {
                // GPU Failed. Fallback to CPU
                android.util.Log.w("YoloDetector", "GPU initialization failed: ${e.message}. Falling back to CPU.")
                options.setNumThreads(4)
            }
        }

        interpreter = Interpreter(model, options)
    }

    fun detect(bitmap: Bitmap, rotation: Int): List<Person> {
        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_PREPROCESS)
        val imageProcessor = ImageProcessor.Builder()
            .add(ResizeOp(inputSize, inputSize, ResizeOp.ResizeMethod.BILINEAR))
            .add(org.tensorflow.lite.support.image.ops.Rot90Op(-rotation / 90))
            .add(org.tensorflow.lite.support.common.ops.NormalizeOp(0f, 255f))
            .build()
        var tensorImage = TensorImage(org.tensorflow.lite.DataType.FLOAT32)
        tensorImage.load(bitmap)
        tensorImage = imageProcessor.process(tensorImage)
        PipelineProfiler.end(PipelineProfiler.Stage.YOLO_PREPROCESS)

        val outputTensor = interpreter.getOutputTensor(0)
        val outputShape = outputTensor.shape()
        // android.util.Log.d("YoloDetector", "Output shape: ${outputShape.contentToString()}")

        // Handle different shapes
        val output = if (outputShape[1] == 56 && outputShape[2] == 8400) {
             val out = Array(1) { Array(56) { FloatArray(8400) } }
             PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_INFERENCE)
             interpreter.run(tensorImage.buffer, out)
             PipelineProfiler.end(PipelineProfiler.Stage.YOLO_INFERENCE)
             out[0]
        } else if (outputShape[1] == 8400 && outputShape[2] == 56) {
            // Transposed shape [1, 8400, 56]
            val out = Array(1) { Array(8400) { FloatArray(56) } }
            PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_INFERENCE)
            interpreter.run(tensorImage.buffer, out)
            PipelineProfiler.end(PipelineProfiler.Stage.YOLO_INFERENCE)
            // Transpose to [56][8400] for easier processing
            val transposed = Array(56) { FloatArray(8400) }
            for (i in 0 until 8400) {
                for (j in 0 until 56) {
                    transposed[j][i] = out[0][i][j]
                }
            }
            transposed
        } else {
            throw RuntimeException("Unexpected output shape: ${outputShape.contentToString()}")
        }

        // Debug raw values for the first few anchors
        // for (i in 0 until 5) {
        //      android.util.Log.d("YoloDetector", "Anchor $i: Box[${output[0][i]}, ${output[1][i]}, ${output[2][i]}, ${output[3][i]}] Score[${output[4][i]}] Kpt0[${output[5][i]}, ${output[6][i]}, ${output[7][i]}]")
        // }

        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_POSTPROCESS)
        val result = PoseDecoder.decode(output)
        PipelineProfiler.end(PipelineProfiler.Stage.YOLO_POSTPROCESS)
        return result
    }
}
