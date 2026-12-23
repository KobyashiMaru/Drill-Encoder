package com.example.drillencoder

import java.util.Arrays
import kotlin.math.abs

/**
 * Tells which depths of one person can be right. Free of Android, so that its tests run on the JVM.
 *
 * ARCore rates each depth pixel. Soon after the phone starts to move, and when it moves fast, it gives depth that it
 * does not trust itself, and that can be meters off. A single rating is a poor judge, because a pixel with a low one is
 * often right. So the joints with a good rating say where the body is, and every joint has to fit that.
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

    companion object {
        /** Google's suggestion for the lowest rating to use, see docs/depth.md. */
        const val TRUSTED_RATING = 128

        /** Two would keep a few more joints, but bad depth images then let some wrong ones through. */
        const val MIN_TRUSTED_JOINTS = 3

        /** Meters. A stretched arm or leg stays within this distance from the middle of the body. */
        const val MAX_REACH = 1f

        /** One second. While the phone moves, depth is about 0.1 s old. */
        const val MAX_AGE_NS = 1_000_000_000L
    }
}
