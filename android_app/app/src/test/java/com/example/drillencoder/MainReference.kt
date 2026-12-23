package com.example.drillencoder

import java.nio.ShortBuffer
import java.util.Arrays
import kotlin.math.max
import kotlin.math.min

/**
 * The decoding, depth and frame loop calculations of the main branch at 873e827, copied as they were.
 * Tests compare this branch with them on random input, so an unintended change of a result shows up.
 * Do not improve them.
 *
 * The only edits: a [DepthImage] and a [BitmapSize] stand in for Android images, the entry points are
 * public, and the parts of `MainActivity` that sat inside its frame loop have a function around them.
 */
class MainReference {

    class DepthImage(val buffer: ShortBuffer, val width: Int, val height: Int)

    private val inputSize = 640
    private val confThreshold = 0.3f
    private val iouThreshold = 0.5f
    private val depthWindowCache = ShortArray(25) // 5x5 window

    fun processOutput(output: Array<FloatArray>): List<Person> {
        val candidates = mutableListOf<Candidate>()
        val numAnchors = 8400
        
        // output is [56][8400]
        // 0-3: box, 4: score, 5-55: kpts
        
        for (i in 0 until numAnchors) {
            val score = output[4][i]
            if (score > confThreshold) {
                val cx = output[0][i]
                val cy = output[1][i]
                val w = output[2][i]
                val h = output[3][i]
                val x1 = cx - w / 2
                val y1 = cy - h / 2
                val x2 = cx + w / 2
                val y2 = cy + h / 2
                
                val keypoints = mutableListOf<Keypoint>()
                for (k in 0 until 17) {
                    val rawX = output[5 + k * 3][i]
                    val rawY = output[5 + k * 3 + 1][i]
                    
                    // Check if already normalized
                    val kx = if (rawX < 1.0f && rawX > 0.0f) rawX else rawX / inputSize
                    val ky = if (rawY < 1.0f && rawY > 0.0f) rawY else rawY / inputSize
                    
                    val kconf = output[5 + k * 3 + 2][i]
                    keypoints.add(Keypoint(kx, ky, kconf))
                }
                
                candidates.add(Candidate(x1, y1, x2, y2, score, keypoints))
            }
        }

        return nms(candidates)
    }

    private fun nms(candidates: List<Candidate>): List<Person> {
        val sorted = candidates.sortedByDescending { it.score }
        val selected = mutableListOf<Candidate>()
        val active = BooleanArray(sorted.size) { true }

        for (i in sorted.indices) {
            if (active[i]) {
                selected.add(sorted[i])
                for (j in i + 1 until sorted.size) {
                    if (active[j]) {
                        val iou = calculateIoU(sorted[i], sorted[j])
                        if (iou > iouThreshold) {
                            active[j] = false
                        }
                    }
                }
            }
        }
        
        return selected.map { Person(it.keypoints) }
    }

    private fun calculateIoU(a: Candidate, b: Candidate): Float {
        val x1 = max(a.x1, b.x1)
        val y1 = max(a.y1, b.y1)
        val x2 = min(a.x2, b.x2)
        val y2 = min(a.y2, b.y2)

        if (x2 < x1 || y2 < y1) return 0f

        val intersection = (x2 - x1) * (y2 - y1)
        val areaA = (a.x2 - a.x1) * (a.y2 - a.y1)
        val areaB = (b.x2 - b.x1) * (b.y2 - b.y1)
        
        return intersection / (areaA + areaB - intersection)
    }

    data class Candidate(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val score: Float, val keypoints: List<Keypoint>
    )

    fun getSmoothedDepth(depthImage: DepthImage, cx: Int, cy: Int): Float {
        val buffer = depthImage.buffer
        val width = depthImage.width
        val height = depthImage.height
        var validCount = 0

        // 3x3 window scan (Radius = 1) - Safer for edges than 5x5, sufficient for stability
        val scanRadius = 1 
        
        for (y in cy - scanRadius..cy + scanRadius) {
            for (x in cx - scanRadius..cx + scanRadius) {
                // Bounds check
                if (x < 0 || x >= width || y < 0 || y >= height) continue

                val index = y * width + x
                val pixel = buffer.get(index).toInt()

                // Parse Raw Depth: first 13 bits are distance (mm)
                val depthMm = pixel and 0x1FFF
                
                // Filter: Exclude 0 (Invalid)
                if (depthMm > 0) {
                    depthWindowCache[validCount++] = depthMm.toShort()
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
    fun getSpiralDepth(
        depthImage: DepthImage, 
        centerX: Int, 
        centerY: Int
    ): Float {
        // 1. Check center again (redundant but safe)
        val centerDepth = getSmoothedDepth(depthImage, centerX, centerY)
        if (centerDepth > 0) return centerDepth

        val buffer = depthImage.buffer
        val width = depthImage.width
        val height = depthImage.height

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
            val pixel = buffer.get(index).toInt()
            val depthMm = pixel and 0x1FFF
            
            if (depthMm > 0) {
                // Found valid pixel! Return immediately (Early Exit)
                return depthMm / 1000.0f
            }
        }
        
        return -1f // Truly invalid
    }

    private val spiralOffsets = IntArray(450).apply {
         // Simple generator embedded in static block to keep code clean but offsets static
         // In a real optimized build we might hardcode the array, but this runs once at class load.
         var idx = 0
         var x = 0
         var y = 0
         var dx = 0
         var dy = -1
         val maxRadius = 15
         // Max iterations to cover roughly 15px radius box (~225 points * 2)
         for (j in 0 until 900) { 
             if (-maxRadius <= x && x <= maxRadius && -maxRadius <= y && y <= maxRadius) {
                 if (x != 0 || y != 0) { // Skip center (already checked)
                     if (idx < size - 1) {
                         this[idx++] = x
                         this[idx++] = y
                     } else {
                        break
                     }
                 }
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

    // --- MainActivity

    class BitmapSize(val width: Int, val height: Int)

    fun newRotation(orientation: Int): Int {
        val newRotation = when (orientation) {
            in 45..134 -> android.view.Surface.ROTATION_270 // Reversed for device rotation
            in 135..224 -> android.view.Surface.ROTATION_180
            in 225..314 -> android.view.Surface.ROTATION_90
            else -> android.view.Surface.ROTATION_0
        }
        return newRotation
    }

    fun rotationDegrees2D(deviceRotation: Int, sensorRotation: Int): Int {
        val rotationDegrees = when (deviceRotation) {
            android.view.Surface.ROTATION_0 -> sensorRotation // Portrait: Pass 90
            android.view.Surface.ROTATION_90 -> 0 // Landscape Left: Pass 0
            android.view.Surface.ROTATION_180 -> 270 // Upside Down
            android.view.Surface.ROTATION_270 -> 180 // Landscape Right
            else -> 90
        }
        return rotationDegrees
    }

    fun rotationDegrees3D(deviceRotation: Int): Float {
        val rotationDegrees = when (deviceRotation) {
            android.view.Surface.ROTATION_0 -> 90f
            android.view.Surface.ROTATION_90 -> 0f
            android.view.Surface.ROTATION_180 -> 270f
            android.view.Surface.ROTATION_270 -> 180f
            else -> 90f
        }
        return rotationDegrees
    }

    fun unrotatedPersons(persons: List<Person>, rotationDegrees: Float, bitmap: BitmapSize): List<Person> {
        val unrotatedPersons = persons.map { person ->
            val newKpts = person.keypoints.map { kpt ->
                // General Un-rotation Logic
                // The detector sees 'rotated' view. kpt.x, kpt.y are normalized 0..1 relative to that.
                // We need to map them back to the original 'bitmap' (Sensor image) coordinates 0..1.

                // 1. De-normalize to Pixels in Rotated Space
                // Note: If rotation is 90 or 270, dimensions are swapped
                val rotW = if (rotationDegrees == 90f || rotationDegrees == 270f) bitmap.height else bitmap.width
                val rotH = if (rotationDegrees == 90f || rotationDegrees == 270f) bitmap.width else bitmap.height

                val rx = kpt.x * rotW
                val ry = kpt.y * rotH

                // 2. Inverse Transform (Back to Original Bitmap Pixels)
                val ox: Float
                val oy: Float

                when (rotationDegrees) {
                    90f -> {
                        // CW 90: (x, y) -> (y, H-x)
                        // Inverse: ox = ry, oy = H - rx
                        ox = ry
                        oy = bitmap.height - rx
                    }
                    0f -> {
                        // No rotation
                        ox = rx
                        oy = ry
                    }
                    180f -> {
                        // 180 CW: (x, y) -> (W-x, H-y)
                        ox = bitmap.width - rx
                        oy = bitmap.height - ry
                    }
                    270f -> {
                        // 270 CW: (x, y) -> (w-y, x)
                        // Inverse: ox = w - ry, oy = rx
                        ox = bitmap.width - ry
                        oy = rx
                    }
                    else -> { ox = rx; oy = ry }
                }

                // 3. Normalize back to Original Bitmap Dimensions
                // Adaptive strategy: Map to Screen Coordinates (Portrait)
                val normX: Float
                val normY: Float

                // If we are in Landscape (0 or 180), we need to SWAP axes to match Portrait Overlay
                // The Bitmap is Landscape (W > H). The Screen is Portrait (H > W).
                // Always map to original bitmap dimensions (Sensor Space)
                // ARCore's transformCoordinates2d handles rotation/aspect ratio correctly
                normX = ox / bitmap.width
                normY = oy / bitmap.height

                Keypoint(normX, normY, kpt.conf)
            }
            Person(newKpts)
        }
        return unrotatedPersons
    }

    private var inferencesProcessed = 0
    private var currentIps = 0
    var lastIpsTimestamp = 0L

    /** The new text of the IPS label, or null while it stays the same. */
    fun ips(currentTime: Long): Int? {
        inferencesProcessed++
        if (currentTime - lastIpsTimestamp >= 1000) {
            currentIps = inferencesProcessed
            inferencesProcessed = 0
            lastIpsTimestamp = currentTime
            return currentIps
        }
        return null
    }

    fun checkRobustWarmup(depth: DepthImage): Boolean {
        val buffer = depth.buffer
        val width = depth.width
        val height = depth.height
        val zoneRadius = 25 // 51x51 pixels

        // Centers of 5 zones
        val zones = listOf(
            Pair(width / 2, height / 2),       // Center
            Pair(zoneRadius, zoneRadius),      // Top-Left
            Pair(width - zoneRadius, zoneRadius), // Top-Right
            Pair(zoneRadius, height - zoneRadius), // Bot-Left
            Pair(width - zoneRadius, height - zoneRadius) // Bot-Right
        )

        var centerValid = false
        var cornersValidCount = 0

        zones.forEachIndexed { index, (cx, cy) ->
            var validPixels = 0
            for (y in cy - zoneRadius..cy + zoneRadius) {
                for (x in cx - zoneRadius..cx + zoneRadius) {
                    if (x in 0 until width && y in 0 until height) {
                        val indexPx = y * width + x
                        val pixel = buffer.get(indexPx).toInt()
                        val depthMm = pixel and 0x1FFF
                        if (depthMm > 0) validPixels++
                    }
                }
            }
            val totalPixels = (zoneRadius * 2 + 1) * (zoneRadius * 2 + 1)
            val validRatio = validPixels.toFloat() / totalPixels

            // Threshold: > 40% valid
            val isValid = validRatio > 0.4f

            if (index == 0) { // Center
                if (isValid) centerValid = true
            } else { // Corners
                if (isValid) cornersValidCount++
            }
        }

        // Success: Center + at least 2 Corners
        return centerValid && (cornersValidCount >= 2)
    }
}
