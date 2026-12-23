package com.example.drillencoder

import java.nio.ByteBuffer
import java.nio.ShortBuffer
import java.util.Arrays

/**
 * Finds a depth for a pixel of a raw depth image. Free of Android, so that its tests run on the JVM.
 *
 * Both lookups take the image as [ShortBuffer] in row order and return meters, or -1 if there is no
 * valid pixel. One instance belongs to one thread, because it reuses a buffer.
 */
class DepthSampler {

    // Cache for median filtering to avoid frequent object allocation (GC Friendly)
    private val depthWindowCache = IntArray(9) // 3x3 window

    /**
     * Extract and calculate median depth from Raw Depth Buffer
     * Implements 3x3 Median Filter for Stability
     */
    fun getSmoothedDepth(buffer: ShortBuffer, width: Int, height: Int, cx: Int, cy: Int): Float {
        var validCount = 0

        // 3x3 window scan (Radius = 1) - Safer for edges than 5x5, sufficient for stability
        val scanRadius = 1 
        
        for (y in cy - scanRadius..cy + scanRadius) {
            for (x in cx - scanRadius..cx + scanRadius) {
                // Bounds check
                if (x < 0 || x >= width || y < 0 || y >= height) continue

                val index = y * width + x
                val depthMm = millimeters(buffer.get(index))
                
                // Filter: Exclude 0 (Invalid)
                if (depthMm > 0) {
                    depthWindowCache[validCount++] = depthMm
                }
            }
        }

        if (validCount == 0) return -1f

        // Calculate median
        Arrays.sort(depthWindowCache, 0, validCount)
        val medianMm: Float = if (validCount % 2 == 1) {
            depthWindowCache[validCount / 2].toFloat()
        } else {
            (depthWindowCache[validCount / 2 - 1] + depthWindowCache[validCount / 2]) / 2.0f
        }

        return medianMm / 1000.0f // Convert to meters
    }

    /**
     * Strategy 1: Smart Spiral Search
     * Searches for a valid depth value in a spiral pattern around the given center.
     * Uses a pre-computed efficient lookup table to minimize CPU usage.
     */
    fun getSpiralDepth(buffer: ShortBuffer, width: Int, height: Int, centerX: Int, centerY: Int): Float {
        // 1. Check center again (redundant but safe)
        val centerDepth = getSmoothedDepth(buffer, width, height, centerX, centerY)
        if (centerDepth > 0) return centerDepth

        // 2. Iterate through pre-computed spiral offsets
        // format: [dx1, dy1, dx2, dy2, ...]
        for (i in 0 until spiralOffsets.size step 2) {
            val dx = spiralOffsets[i]
            val dy = spiralOffsets[i+1]
            
            val tx = centerX + dx
            val ty = centerY + dy
            
            // Bounds check
            if (tx < 0 || tx >= width || ty < 0 || ty >= height) continue
            
            // Direct Raw Read (Faster than median filter for search)
            val index = ty * width + tx
            val depthMm = millimeters(buffer.get(index))
            
            if (depthMm > 0) {
                // Found valid pixel! Return immediately (Early Exit)
                return depthMm / 1000.0f
            }
        }
        
        return -1f // Truly invalid
    }

    /**
     * How much ARCore trusts the depth around a pixel, 0 to 255: the median of the 3x3 window in the confidence image,
     * which has the size of the depth image. Pixels without depth have the rating 0 and count too.
     * @param rowStride Bytes from one row to the next
     */
    fun getConfidence(buffer: ByteBuffer, rowStride: Int, width: Int, height: Int, cx: Int, cy: Int): Int {
        var count = 0
        for (y in maxOf(cy - 1, 0)..minOf(cy + 1, height - 1)) {
            for (x in maxOf(cx - 1, 0)..minOf(cx + 1, width - 1)) {
                depthWindowCache[count++] = buffer.get(y * rowStride + x).toInt() and 0xFF
            }
        }
        if (count == 0) return 0
        Arrays.sort(depthWindowCache, 0, count)
        return if (count % 2 == 1) depthWindowCache[count / 2] else (depthWindowCache[count / 2 - 1] + depthWindowCache[count / 2]) / 2
    }

    companion object {
        /** Raw 16-bit depth is unsigned: 0 means "no measurement", the maximum is 65535 mm. */
        fun millimeters(raw: Short): Int = raw.toInt() and 0xFFFF

        /**
         * How far the spiral search goes, in depth pixels on each side. A wider search finds depth more
         * often, but further from the joint: on another body part or on the background.
         */
        private const val SPIRAL_RADIUS = 7
        private const val SPIRAL_SIDE = 2 * SPIRAL_RADIUS + 1

        /** Every pixel of the square around the center except the center, nearest ring first: dx, dy, dx, dy, ... */
        private val spiralOffsets = IntArray((SPIRAL_SIDE * SPIRAL_SIDE - 1) * 2).apply {
            var idx = 0
            var x = 0
            var y = 0
            var dx = 0
            var dy = -1
            while (idx < size) {
                if (x != 0 || y != 0) { // Skip center (already checked)
                    this[idx++] = x
                    this[idx++] = y
                }
                if (x == y || (x < 0 && x == -y) || (x > 0 && x == 1 - y)) {
                    val t = dx
                    dx = -dy
                    dy = t
                }
                x += dx
                y += dy
            }
        }
    }
}
