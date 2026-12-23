package com.example.drillencoder

import android.media.Image
import com.google.ar.core.CameraIntrinsics
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import kotlin.math.pow
import kotlin.math.sqrt

class BodyMeasureEngine {

    private val depthSampler = DepthSampler()

    // Buffer for transformed depth coordinates
    private val depthUvCoords = FloatArray(2)

    // Buffer for input YOLO coordinates
    private val yoloCoords = FloatArray(2)

    /**
     * Core method: Input YOLO 2D points, return 3D points in camera coordinate system (meters)
     * @param frame       ARCore current frame
     * @param yoloX       YOLO detected X (pixels)
     * @param yoloY       YOLO detected Y (pixels)
     * @param inputWidth  Width of input source for YOLO (e.g., screen width or RGB image width)
     * @param inputHeight Height of input source for YOLO
     * @return FloatArray {x, y, z} Unit: meters. Returns null if measurement fails.
     */
    /**
     * Core method: Input IMAGE_NORMALIZED 2D points, return 3D points in camera coordinate system (meters)
     * Strategy 4: Integrated Normalized Workflow
     * @param frame       ARCore current frame
     * @param depthImage  The acquired depth image
     * @param normX       Normalized X (0.0 - 1.0) relative to Camera Image
     * @param normY       Normalized Y (0.0 - 1.0) relative to Camera Image
     * @return FloatArray {x, y, z} Unit: meters. Returns null if measurement fails.
     */
    fun get3DJointPosition(
        frame: Frame, 
        depthImage: Image, 
        normX: Float, 
        normY: Float, 
        debugLog: ((String) -> Unit)? = null
    ): FloatArray? {
        try {
            // 1. Scale for Intrinsics (Math Alignment)
            // We need the 'pixel' coordinates relative to the Intrinsics resolution for the Pinhole Model
            val intrinsics = frame.camera.imageIntrinsics
            val dim = intrinsics.imageDimensions
            // Important: intrinsics dimensions usually match the CPU image resolution (e.g. 640x480)
            val u_i = normX * dim[0]
            val v_i = normY * dim[1]

            // 2. Scale for Depth Sampling
            // We need the 'pixel' coordinates relative to the Depth Image resolution (e.g. 160x120)
            val dW = depthImage.width
            val dH = depthImage.height
            
            // Clamp to safe bounds to avoid crashes at edges
            val dU = (normX * dW).toInt().coerceIn(0, dW - 1)
            val dV = (normY * dH).toInt().coerceIn(0, dH - 1)
            
            // 3. Get Depth (Z) with Stability
            // Use 3x3 Median Filter to ignore noise (Strategy 4 Recommendation)
            val depth = depthImage.planes[0].buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            var z = depthSampler.getSmoothedDepth(depth, dW, dH, dU, dV)

            if (z > 0) {
                PipelineProfiler.depthMedianHit()
            } else {
                // Strategy 1: Spiral Search Fallback
                z = depthSampler.getSpiralDepth(depth, dW, dH, dU, dV)
                if (z > 0) {
                    PipelineProfiler.depthSpiralHit()
                }
            }

            if (z <= 0) {
                PipelineProfiler.depthFail()
                // debugLog?.invoke("Invalid Depth: $z at ($dU, $dV)")
                return null
            }

            // 4. Unproject (Pinhole Model)
            // Formula: X = (u - cx) * Z / fx
            val principals = intrinsics.principalPoint // {cx, cy}
            val focals = intrinsics.focalLength        // {fx, fy}
            
            val x = (u_i - principals[0]) * z / focals[0]
            val y = (v_i - principals[1]) * z / focals[1]
            
            return floatArrayOf(x, y, z)

        } catch (e: Exception) {
            debugLog?.invoke("Error in BodyMeasureEngine: ${e.message}")
            // e.printStackTrace() // Keep logs clean
            return null
        }
    }

    /**
     * Backward compatibility wrapper if needed, or alias for the main function.
     * In Strategy 4, we use the provided depth image directly.
     */
    fun get3DJointPositionWithProvidedDepth(
        frame: Frame,
        depthImage: Image,
        normX: Float,
        normY: Float,
        debugLog: ((String) -> Unit)? = null
    ): FloatArray? {
        return get3DJointPosition(frame, depthImage, normX, normY, debugLog)
    }

    companion object {
        /**
         * Helper: Calculate Euclidean distance between two 3D points
         */
        fun calculateDistance(p1: FloatArray?, p2: FloatArray?): Float {
            if (p1 == null || p2 == null) return -1f
            return sqrt(
                (p1[0] - p2[0]).pow(2) +
                (p1[1] - p2[1]).pow(2) +
                (p1[2] - p2[2]).pow(2)
            )
        }
    }
}
