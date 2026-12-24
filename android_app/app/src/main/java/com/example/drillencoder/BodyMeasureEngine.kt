package com.example.drillencoder

import android.media.Image
import com.google.ar.core.CameraIntrinsics
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import kotlin.math.pow
import kotlin.math.sqrt

class BodyMeasureEngine {

    private val depthSampler = DepthSampler()

    // Reused for each joint: its place in the camera image and in the depth image, both 0..1
    private val inPicture = FloatArray(2)
    private val inDepth = FloatArray(2)

    // The depth pixel of the last joint
    private var depthX = 0
    private var depthY = 0

    // Reused for each person, one place per joint
    private val bodyDepth = BodyDepth()
    private var positions = arrayOfNulls<FloatArray>(17)
    private var depths = FloatArray(17)
    private var ratings = IntArray(17)
    private var sizeX = FloatArray(17)
    private var sizeY = FloatArray(17)
    private var scores = FloatArray(17)

    // The width and height of the picture divided by the focal length, from the last joint that had a depth
    private var viewX = 0f
    private var viewY = 0f

    /**
     * Measures the joints of one person and sets their x3d, y3d and z3d. A joint keeps its zeros when it has no depth,
     * when its depth does not fit the rest of the body, when ARCore trusts too few joints, when the distance does not
     * match the size of the person in the picture, or when [depthImage] is old, see [BodyDepth].
     * @param confidenceImage ARCore's rating of [depthImage], from the same frame. Without it nothing is trusted
     */
    fun measurePerson(frame: Frame, depthImage: Image, confidenceImage: Image?, person: Person) {
        val joints = person.keypoints
        if (depths.size < joints.size) {
            positions = arrayOfNulls(joints.size)
            depths = FloatArray(joints.size)
            ratings = IntArray(joints.size)
            sizeX = FloatArray(joints.size)
            sizeY = FloatArray(joints.size)
            scores = FloatArray(joints.size)
        }
        val rating = confidenceImage?.takeIf { it.width == depthImage.width && it.height == depthImage.height }?.planes?.get(0)
        for (i in joints.indices) {
            val joint = joints[i]
            val position = if (joint.conf > MIN_JOINT_SCORE) {
                get3DJointPosition(frame, depthImage, joint.x, joint.y) { joint.depthError = it }
            } else null
            positions[i] = position
            depths[i] = position?.get(2) ?: 0f
            ratings[i] = if (position == null || rating == null) 0 else depthSampler.getConfidence(
                rating.buffer, rating.rowStride, depthImage.width, depthImage.height, depthX, depthY)
        }

        val fresh = bodyDepth.isFresh(frame.timestamp, depthImage.timestamp)
        var bodyDistance = if (fresh) bodyDepth.distance(depths, ratings, joints.size) else -1f
        val wrongSize = bodyDistance > 0f && !bodyDepth.matchesSize(bodyDistance, distanceBySize(joints))
        if (wrongSize) bodyDistance = -1f
        var kept = 0
        var nearest = Float.MAX_VALUE
        var farthest = 0f
        for (i in joints.indices) {
            val position = positions[i] ?: continue
            positions[i] = null
            if (!bodyDepth.fits(position[2], bodyDistance)) continue
            joints[i].x3d = position[0]
            joints[i].y3d = position[1]
            joints[i].z3d = position[2]
            kept++
            nearest = minOf(nearest, position[2])
            farthest = maxOf(farthest, position[2])
        }
        PipelineProfiler.depthKept(kept, if (kept > 0) farthest - nearest else 0f, old = !fresh, wrongSize = wrongSize)
    }

    /** Needs [viewX] and [viewY], so at least one of the [joints] must have had a depth. */
    private fun distanceBySize(joints: List<Keypoint>): Float {
        for (i in joints.indices) {
            sizeX[i] = joints[i].x * viewX
            sizeY[i] = joints[i].y * viewY
            scores[i] = joints[i].conf
        }
        return bodyDepth.distanceBySize(sizeX, sizeY, scores, joints.size)
    }

    /**
     * Core method: Input IMAGE_NORMALIZED 2D points, return 3D points in camera coordinate system (meters)
     * Strategy 4: Integrated Normalized Workflow
     * @param frame       ARCore current frame
     * @param depthImage  The acquired depth image
     * @param normX       Normalized X (0.0 - 1.0) relative to Camera Image
     * @param normY       Normalized Y (0.0 - 1.0) relative to Camera Image
     * @return FloatArray {x, y, z} Unit: meters. Returns null if measurement fails, or if the depth image does not
     *         show this point. It shows less than the camera image: on a Pixel 8 the middle 75% of its height.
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
            // The depth image is a cut-out of the camera image, in the shape of the GPU texture. ARCore knows which.
            inPicture[0] = normX
            inPicture[1] = normY
            frame.transformCoordinates2d(Coordinates2d.IMAGE_NORMALIZED, inPicture, Coordinates2d.TEXTURE_NORMALIZED, inDepth)
            if (!(inDepth[0] in 0f..1f && inDepth[1] in 0f..1f)) {
                PipelineProfiler.depthFail()
                return null
            }
            val dW = depthImage.width
            val dH = depthImage.height
            val dU = (inDepth[0] * dW).toInt().coerceAtMost(dW - 1)
            val dV = (inDepth[1] * dH).toInt().coerceAtMost(dH - 1)
            depthX = dU
            depthY = dV
            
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
            viewX = dim[0] / focals[0]
            viewY = dim[1] / focals[1]
            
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
        /** Joints that the model is less sure about are not measured. */
        private const val MIN_JOINT_SCORE = 0.3f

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
