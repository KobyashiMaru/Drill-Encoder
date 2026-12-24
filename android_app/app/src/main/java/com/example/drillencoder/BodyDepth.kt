package com.example.drillencoder

import java.util.Arrays
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Tells which depths of one person can be right. Free of Android, so that its tests run on the JVM.
 *
 * ARCore rates each depth pixel. Soon after the phone starts to move, and when it moves fast, it gives depth that it
 * does not trust itself, and that can be meters off. A single rating is a poor judge, because a pixel with a low one is
 * often right. So the joints with a good rating say where the body is, and every joint has to fit that.
 *
 * That is not enough when the joints land on something close, such as a shelf in front of the person: ARCore trusts it,
 * and the joints agree with each other. So the distance also has to match the size of the person in the picture.
 *
 * One instance belongs to one thread, because it reuses a buffer.
 */
class BodyDepth {

    private var trusted = FloatArray(17)

    /**
     * The distance of the body: the median of the joints that ARCore trusts.
     * @param depths  Meters for each joint, 0 or less where there is none
     * @param ratings ARCore's confidence for each joint, 0 to 255
     * @param count   How many joints there are. The arrays can be longer
     * @return Meters, or -1 with fewer than [MIN_TRUSTED_JOINTS] trusted joints. Then no depth of this person can be used
     */
    fun distance(depths: FloatArray, ratings: IntArray, count: Int): Float {
        if (trusted.size < count) trusted = FloatArray(count)
        var n = 0
        for (i in 0 until count) {
            if (depths[i] > 0f && ratings[i] >= TRUSTED_RATING) trusted[n++] = depths[i]
        }
        if (n < MIN_TRUSTED_JOINTS) return -1f
        Arrays.sort(trusted, 0, n)
        return if (n % 2 == 1) trusted[n / 2] else (trusted[n / 2 - 1] + trusted[n / 2]) / 2f
    }

    /**
     * Whether the depth was measured just now. While the phone is still, ARCore repeats its last depth image with each
     * frame, and a person who moves would get the distance of what was there before.
     * Both times are in nanoseconds, from [com.google.ar.core.Frame] and from the depth image.
     */
    fun isFresh(frameTime: Long, depthTime: Long) = frameTime - depthTime <= MAX_AGE_NS

    /** Whether a joint at [depth] can belong to a body at [bodyDistance], both in meters. */
    fun fits(depth: Float, bodyDistance: Float) =
        depth > 0f && bodyDistance > 0f && abs(depth - bodyDistance) <= MAX_REACH

    /**
     * The distance of a body by its size in the picture. It is rough, but it needs no depth, so it can tell a person
     * from a close object that covers the joints. The torso, the thighs and the shins each give a distance, and the
     * shortest one counts: a part that points at the camera looks shorter and so farther away, never closer.
     *
     * When none of them is visible, for example behind a table, the shoulders and the upper arms count. They are a
     * rougher measure, because the shoulders look narrow from the side, so they never overrule the torso or a leg.
     * @param x      Where each joint is, in pixels divided by the focal length. The order is the one of COCO
     * @param y      The same for the other axis
     * @param scores How sure the model is about each joint
     * @param count  How many joints there are. The arrays can be longer
     * @return Meters, or -1 when none of these parts is visible
     */
    fun distanceBySize(x: FloatArray, y: FloatArray, scores: FloatArray, count: Int): Float {
        if (count <= RIGHT_ANKLE) return -1f
        // The closer the body, the larger its parts look for their real size
        var largest = 0f
        if (scores[LEFT_SHOULDER] > MIN_PART_SCORE && scores[RIGHT_SHOULDER] > MIN_PART_SCORE &&
            scores[LEFT_HIP] > MIN_PART_SCORE && scores[RIGHT_HIP] > MIN_PART_SCORE) {
            val size = length(
                (x[LEFT_SHOULDER] + x[RIGHT_SHOULDER] - x[LEFT_HIP] - x[RIGHT_HIP]) / 2f,
                (y[LEFT_SHOULDER] + y[RIGHT_SHOULDER] - y[LEFT_HIP] - y[RIGHT_HIP]) / 2f) / TORSO
            if (size > largest) largest = size
        }
        // The left and the right side: hip to knee, then knee to ankle
        for (from in LEFT_HIP..RIGHT_KNEE) largest = maxOf(largest, partSize(x, y, scores, from, from + 2, LEG_PART))
        if (largest == 0f) {
            largest = partSize(x, y, scores, LEFT_SHOULDER, RIGHT_SHOULDER, SHOULDERS)
            // The left and the right side: shoulder to elbow
            for (from in LEFT_SHOULDER..RIGHT_SHOULDER) {
                largest = maxOf(largest, partSize(x, y, scores, from, from + 2, UPPER_ARM))
            }
        }
        return if (largest > 0f) 1f / largest else -1f
    }

    /** Whether a body at [bodyDistance] can look as large as one at [bySize], both in meters. */
    fun matchesSize(bodyDistance: Float, bySize: Float) =
        bodyDistance > 0f && bySize > 0f && bodyDistance >= bySize * MIN_OF_SIZE && bodyDistance <= bySize * MAX_OF_SIZE

    /** How large a part of [meters] looks between two joints, or 0 when one of them is uncertain or not a number. */
    private fun partSize(x: FloatArray, y: FloatArray, scores: FloatArray, from: Int, to: Int, meters: Float): Float {
        if (scores[from] <= MIN_PART_SCORE || scores[to] <= MIN_PART_SCORE) return 0f
        val size = length(x[from] - x[to], y[from] - y[to]) / meters
        return if (size > 0f) size else 0f
    }

    private fun length(x: Float, y: Float) = sqrt(x * x + y * y)

    companion object {
        /**
         * The lowest rating that counts. Google suggests 128 for single pixels. Here three joints have to agree and match
         * the size of the body, and 64 finds more than twice as many people at 4 to 5 m, see docs/depth.md.
         */
        const val TRUSTED_RATING = 64

        /** Two would keep a few more joints, but bad depth images then let some wrong ones through. */
        const val MIN_TRUSTED_JOINTS = 3

        /** Meters. A stretched arm or leg stays within this distance from the middle of the body. */
        const val MAX_REACH = 1f

        /** One second. While the phone moves, depth is about 0.1 s old. */
        const val MAX_AGE_NS = 1_000_000_000L

        /** Meters from the middle of the shoulders to the middle of the hips, as the pose model marks them on an adult. */
        const val TORSO = 0.44f

        /** Meters from hip to knee, and about the same from knee to ankle. */
        const val LEG_PART = 0.42f

        /** Meters from one shoulder to the other, as the pose model marks them on an adult. */
        const val SHOULDERS = 0.36f

        /** Meters from shoulder to elbow. */
        const val UPPER_ARM = 0.29f

        /**
         * How far the distance may be from the one by size, as a factor. Loose on purpose: a child looks farther away than
         * it is, and so does a person whose torso and legs all point at the camera.
         */
        const val MIN_OF_SIZE = 0.5f
        const val MAX_OF_SIZE = 1.5f

        /** Joints up to this score are too uncertain to measure a length with. */
        const val MIN_PART_SCORE = 0.5f

        // Places in the list of joints. Each left one is followed by its right one, elbows follow shoulders, and hips,
        // knees and ankles follow each other
        private const val LEFT_SHOULDER = 5
        private const val RIGHT_SHOULDER = 6
        private const val LEFT_HIP = 11
        private const val RIGHT_HIP = 12
        private const val RIGHT_KNEE = 14
        private const val RIGHT_ANKLE = 16
    }
}
