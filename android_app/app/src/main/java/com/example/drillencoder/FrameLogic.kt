package com.example.drillencoder

import java.nio.ShortBuffer

// The calculations of the frame loop in MainActivity. Free of Android, so that their tests run on the JVM.

/**
 * How the phone is held, and what that means for the image.
 *
 * A device rotation is one of `Surface.ROTATION_0`, `_90`, `_180` and `_270`, which are 0, 1, 2 and 3.
 */
object Rotation {
    private const val ROTATION_0 = 0
    private const val ROTATION_90 = 1
    private const val ROTATION_180 = 2
    private const val ROTATION_270 = 3

    /** @param orientation degrees clockwise from upright, 0 to 359, as `OrientationEventListener` gives them */
    fun ofDevice(orientation: Int): Int = when (orientation) {
        in 45..134 -> ROTATION_270 // Reversed for device rotation
        in 135..224 -> ROTATION_180
        in 225..314 -> ROTATION_90
        else -> ROTATION_0
    }

    /**
     * Degrees to turn the camera image clockwise so that a person stands upright in it.
     *
     * @param portrait the answer for a phone held upright: 90 for the back camera of every supported phone
     */
    fun ofImage(deviceRotation: Int, portrait: Int = 90): Int = when (deviceRotation) {
        ROTATION_0 -> portrait
        ROTATION_90 -> 0 // Landscape Left
        ROTATION_180 -> 270 // Upside Down
        ROTATION_270 -> 180 // Landscape Right
        else -> 90
    }

    /** Degrees to turn text on the screen clockwise so that it can be read. The screen itself stays in portrait. */
    fun ofLabels(deviceRotation: Int): Float = when (deviceRotation) {
        ROTATION_90 -> 90f
        ROTATION_180 -> 180f
        ROTATION_270 -> -90f
        else -> 0f
    }

    /**
     * Maps keypoints from the turned image that the model saw back to the camera image.
     *
     * @param rotation what [ofImage] gave for this image
     * @param width size of the camera image, before turning
     * @return new people without 3D values. Coordinates stay normalized to 0..1
     */
    fun toCameraImage(persons: List<Person>, rotation: Int, width: Int, height: Int): List<Person> =
        persons.map { person ->
            Person(person.keypoints.map { kpt ->
                // 1. De-normalize to pixels of the turned image. At 90 and 270 its sides are swapped
                val swapped = rotation == 90 || rotation == 270
                val rx = kpt.x * (if (swapped) height else width)
                val ry = kpt.y * (if (swapped) width else height)

                // 2. Turn back to pixels of the camera image
                val ox: Float
                val oy: Float
                when (rotation) {
                    90 -> { ox = ry; oy = height - rx }
                    180 -> { ox = width - rx; oy = height - ry }
                    270 -> { ox = width - ry; oy = rx }
                    else -> { ox = rx; oy = ry }
                }

                // 3. Normalize again
                Keypoint(ox / width, oy / height, kpt.conf)
            })
        }
}

/**
 * Where a point of the camera image is on the screen when the preview fills the view, as `PreviewView` does it: centered,
 * and what does not fit is cut off.
 */
object PreviewFit {
    /**
     * @param person coordinates 0..1 of the camera image
     * @param width size of the camera image, before turning
     * @param rotation degrees to turn the camera image clockwise so that it is upright on the screen
     * @return a new person with coordinates 0..1 of the view. Outside of that is what the view cuts off
     */
    fun toView(person: Person, width: Int, height: Int, rotation: Int, viewWidth: Int, viewHeight: Int): Person {
        if (viewWidth <= 0 || viewHeight <= 0) return person
        val turned = rotation == 90 || rotation == 270
        val w = if (turned) height else width
        val h = if (turned) width else height
        val scale = maxOf(viewWidth / w.toFloat(), viewHeight / h.toFloat())
        val shareX = w * scale / viewWidth
        val shareY = h * scale / viewHeight
        return Person(person.keypoints.map { kpt ->
            val x = when (rotation) { 90 -> 1 - kpt.y; 180 -> 1 - kpt.x; 270 -> kpt.y; else -> kpt.x }
            val y = when (rotation) { 90 -> kpt.x; 180 -> 1 - kpt.y; 270 -> 1 - kpt.x; else -> kpt.y }
            Keypoint((x - 0.5f) * shareX + 0.5f, (y - 0.5f) * shareY + 0.5f, kpt.conf)
        })
    }
}

/** Decides when the depth sensor has started to give usable depth. */
object Warmup {
    private const val ZONE_RADIUS = 25 // 51x51 pixels
    private const val MIN_VALID_SHARE = 0.4f

    /**
     * Looks at five zones: the center and the four corners. A zone is valid when more than 40% of its
     * pixels have depth.
     *
     * @param buffer a raw depth image in row order
     * @return true with a valid center and at least two valid corners
     */
    fun isDone(buffer: ShortBuffer, width: Int, height: Int): Boolean {
        if (!isZoneValid(buffer, width, height, width / 2, height / 2)) return false
        var validCorners = 0
        if (isZoneValid(buffer, width, height, ZONE_RADIUS, ZONE_RADIUS)) validCorners++
        if (isZoneValid(buffer, width, height, width - ZONE_RADIUS, ZONE_RADIUS)) validCorners++
        if (isZoneValid(buffer, width, height, ZONE_RADIUS, height - ZONE_RADIUS)) validCorners++
        if (isZoneValid(buffer, width, height, width - ZONE_RADIUS, height - ZONE_RADIUS)) validCorners++
        return validCorners >= 2
    }

    private fun isZoneValid(buffer: ShortBuffer, width: Int, height: Int, cx: Int, cy: Int): Boolean {
        var validPixels = 0
        for (y in cy - ZONE_RADIUS..cy + ZONE_RADIUS) {
            for (x in cx - ZONE_RADIUS..cx + ZONE_RADIUS) {
                if (x in 0 until width && y in 0 until height) {
                    if (DepthSampler.millimeters(buffer.get(y * width + x)) > 0) validPixels++
                }
            }
        }
        // Pixels outside the image count as missing
        val totalPixels = (ZONE_RADIUS * 2 + 1) * (ZONE_RADIUS * 2 + 1)
        return validPixels.toFloat() / totalPixels > MIN_VALID_SHARE
    }
}

/** Counts inferences per second (IPS). One instance belongs to one thread. */
class IpsCounter(startMillis: Long) {
    private var inferences = 0
    private var windowStart = startMillis

    /**
     * Call once for each inference.
     *
     * @return the inferences since the last answer, once at least a second has passed, otherwise null.
     * It does not divide by the time, so after a slow frame it is the count of a longer window.
     */
    fun count(nowMillis: Long): Int? {
        inferences++
        if (nowMillis - windowStart < 1000) return null
        val ips = inferences
        inferences = 0
        windowStart = nowMillis
        return ips
    }
}
