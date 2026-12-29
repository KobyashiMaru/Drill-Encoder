package com.example.drillencoder

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

// The calculations of Pure-Vision mode. Free of Android, so that their tests run on the JVM.
// The models learned from exactly these numbers. A change here needs a new training, or the angles are wrong without any error.

/** The angles that the app measures, in the order of the angle model. A straight joint has 180 degrees. */
enum class BodyAngle(val label: String, val keypoint: Int) {
    LEFT_ELBOW("L elbow", 7), RIGHT_ELBOW("R elbow", 8),
    LEFT_SHOULDER("L shoulder", 5), RIGHT_SHOULDER("R shoulder", 6),
    LEFT_HIP("L hip", 11), RIGHT_HIP("R hip", 12),
    LEFT_KNEE("L knee", 13), RIGHT_KNEE("R knee", 14);

    companion object {
        val all: List<BodyAngle> = values().toList()
    }
}

/**
 * The angles of one person, one value for each [BodyAngle].
 *
 * @param missBy by how many degrees the model expects to be wrong
 * @param shown whether the angle is sure enough to tell the user. The others are kept for tests and logs only
 */
class BodyAngles(val degrees: FloatArray, val missBy: FloatArray, val shown: BooleanArray)

/** A rectangle in the upright picture, in pixels. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/** The part of the upright picture that the joint model sees: what lies at the middle, enlarged by [zoom]. */
data class CutOut(val middleX: Float, val middleY: Float, val zoom: Float, val width: Int, val height: Int) {
    /** @param x 0 to 1 in the cut-out. @return pixels in the upright picture */
    fun pictureX(x: Float) = (x * width - width / 2f) / zoom + middleX
    fun pictureY(y: Float) = (y * height - height / 2f) / zoom + middleY

    companion object {
        /** @param room how much larger than [box] the cut-out is */
        fun around(box: Box, width: Int, height: Int, room: Float): CutOut {
            val tall = max(max(box.height, box.width * height / width) * room, 1f)
            return CutOut((box.left + box.right) / 2, (box.top + box.bottom) / 2, height / tall, width, height)
        }
    }
}

/** Reads the output of a joint model that gives one map for each joint. */
object Heatmaps {
    /**
     * @param maps [joints] maps in a row, each with [height] rows of [width]
     * @param into for each joint x and y (0 to 1 of the cut-out), then how sure
     */
    fun joints(maps: FloatArray, joints: Int, height: Int, width: Int, into: FloatArray) {
        for (j in 0 until joints) {
            val start = j * height * width
            var best = start
            for (i in start until start + height * width) if (maps[i] > maps[best]) best = i
            val x = (best - start) % width
            val y = (best - start) / width
            // The true place is a quarter of a point towards the higher neighbor
            val dx = if (x in 1 until width - 1) sign(maps[best + 1] - maps[best - 1]) / 4 else 0f
            val dy = if (y in 1 until height - 1) sign(maps[best + width] - maps[best - width]) / 4 else 0f
            into[3 * j] = (x + dx) / width
            into[3 * j + 1] = (y + dy) / height
            into[3 * j + 2] = maps[best].coerceIn(0f, 1f)
        }
    }
}

/** Keeps the cut-out on the same person from picture to picture. Joints are x and y in pixels, then how sure. */
object Follow {
    private const val FIRST_BODY_JOINT = 5 // the ones before are in the face
    private const val SEEN = 0.2f
    private const val FOUND = 0.3f

    /** The largest of the [people] that YOLO found, or null. Coordinates are 0 to 1 of the picture. */
    fun largest(people: List<Person>, width: Int, height: Int): Box? =
        people.mapNotNull { person ->
            val sure = person.keypoints.filter { it.conf > FOUND }
            if (sure.size < 2) null else Box(sure.minOf { it.x } * width, sure.minOf { it.y } * height,
                sure.maxOf { it.x } * width, sure.maxOf { it.y } * height)
        }.maxByOrNull { it.height }

    /** Of the [people] found in a cut-out the one in the middle, because it was placed around the person. */
    fun middle(people: List<Person>): Person? {
        fun away(person: Person): Float {
            val x = (person.keypoints.minOf { it.x } + person.keypoints.maxOf { it.x }) / 2
            val y = (person.keypoints.minOf { it.y } + person.keypoints.maxOf { it.y }) / 2
            return abs(x - 0.5f) + abs(y - 0.5f)
        }
        val nearest = people.minOfOrNull { away(it) } ?: return null
        return people.first { away(it) < nearest + 0.1f } // the surest ones come first
    }

    /** Whether these joints are a person, and not what is left when the person has gone. */
    fun isPerson(joints: FloatArray): Boolean {
        var sum = 0f
        var seen = 0
        val count = joints.size / 3 - FIRST_BODY_JOINT
        for (j in FIRST_BODY_JOINT until joints.size / 3) {
            sum += joints[3 * j + 2]
            if (joints[3 * j + 2] > SEEN) seen++
        }
        return sum / count >= FOUND && seen >= count / 2
    }

    /** Where to look in the next picture. */
    fun around(joints: FloatArray): Box {
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (j in 0 until joints.size / 3) if (joints[3 * j + 2] > SEEN) {
            left = min(left, joints[3 * j]); right = max(right, joints[3 * j])
            top = min(top, joints[3 * j + 1]); bottom = max(bottom, joints[3 * j + 1])
        }
        val x = (right - left) * 0.10f + 4
        val y = (bottom - top) * 0.06f + 4
        return Box(left - x, top - y, right + x, bottom + y)
    }
}

/**
 * The joints of the last pictures, and the numbers that the angle model reads from them.
 *
 * The model learned from pictures that are [STEP] apart. A longer gap is filled with the joints before it. After a
 * gap of more than [LONGEST_GAP], or at the start, the first picture stands for all the ones before.
 * One instance belongs to one thread.
 *
 * @param joints how many joints the model reads: shoulders, elbows, wrists, hips, knees and ankles, left before right
 */
class JointWindow(private val pictures: Int, val joints: Int = 12) {
    private val rows = Array(pictures) { FloatArray(3 * joints) } // x and y in focal lengths from the middle, how sure
    private var newest = -1
    private var newestTime = 0L
    private val heights = FloatArray(pictures)

    /** The numbers for one picture. */
    val values = values(joints)

    /**
     * @param all x and y in pixels of the upright picture and how sure, for every joint of the joint model. The
     * window takes those after the five of the face
     */
    fun add(all: FloatArray, timeNanos: Long, focal: Float, centerX: Float, centerY: Float) {
        val gap = timeNanos - newestTime
        val steps = if (newest < 0 || gap <= 0 || gap > LONGEST_GAP) pictures else max((gap / STEP.toFloat()).roundToInt(), 1)
        val before = if (newest >= 0) rows[newest] else null
        repeat(min(steps, pictures) - 1) {
            newest = (newest + 1) % pictures
            if (steps < pictures && before !== rows[newest]) before!!.copyInto(rows[newest])
        }
        newest = (newest + 1) % pictures
        val row = rows[newest]
        for (j in 0 until joints) {
            row[3 * j] = (all[3 * (j + FACE)] - centerX) / focal
            row[3 * j + 1] = (all[3 * (j + FACE) + 1] - centerY) / focal
            row[3 * j + 2] = all[3 * (j + FACE) + 2]
        }
        if (steps >= pictures) for (other in rows) if (other !== row) row.copyInto(other)
        newestTime = timeNanos
    }

    fun clear() {
        newest = -1
    }

    /** The row [age] pictures before the newest one. */
    private fun row(age: Int) = rows[(newest - age + pictures) % pictures]

    /**
     * Whether one looks at the person from the side in the newest picture: then shoulders and hips are narrow compared with the
     * length of the trunk. The limit lies about 30 degrees beside the view from in front.
     */
    fun fromSide(): Boolean {
        val p = row(0)
        val trunk = hypot((p[0] + p[3] - p[18] - p[21]) / 2, (p[1] + p[4] - p[19] - p[22]) / 2)
        val wide = (abs(p[0] - p[3]) + abs(p[18] - p[21])) / 2
        return wide / max(trunk, 1e-6f) < SIDE
    }

    /**
     * Writes the input of the angle model, the oldest picture first.
     *
     * @param up the direction up, seen from the phone: right, up, and back towards the user
     * @param height of the phone over the floor in meters
     */
    fun write(up: FloatArray, height: Float, into: FloatArray) {
        val c = row(pictures - 1 - pictures / 2)
        val cx = (c[HIP_X] + c[HIP_X + 3]) / 2
        val cy = (c[HIP_X + 1] + c[HIP_X + 4]) / 2
        for (t in 0 until pictures) {
            var low = Float.MAX_VALUE
            var high = -Float.MAX_VALUE
            for (j in 0 until joints) {
                low = min(low, rows[t][3 * j + 1])
                high = max(high, rows[t][3 * j + 1])
            }
            heights[t] = high - low
        }
        heights.sort()
        val size = max(heights[(pictures - 1) / 2], 0.02f)

        var n = 0
        for (t in 0 until pictures) {
            val p = row(pictures - 1 - t)
            val mx = (p[HIP_X] + p[HIP_X + 3]) / 2
            val my = (p[HIP_X + 1] + p[HIP_X + 4]) / 2
            for (j in 0 until joints) {
                into[n++] = (p[3 * j] - cx) / size
                into[n++] = (p[3 * j + 1] - cy) / size
            }
            for (j in 0 until joints) {
                into[n++] = (p[3 * j] - mx) / size
                into[n++] = (p[3 * j + 1] - my) / size
            }
            for (j in 0 until joints) into[n++] = p[3 * j + 2]
            into[n++] = cx
            into[n++] = cy
            into[n++] = ln(size)
            for (k in 0..2) into[n++] = up[k]
            into[n++] = height
            into[n++] = height * size
            n = ground(p, up, height, into, n)
        }
    }

    private val down = FloatArray(joints)
    private val forward = FloatArray(joints)
    private val aside = FloatArray(joints)

    /** Where the joints are in meters if the feet stand on the floor. Follows from how high and how tilted the phone is. */
    private fun ground(p: FloatArray, up: FloatArray, height: Float, into: FloatArray, start: Int): Int {
        // The view towards joint j is (x, -y, -1). Its part along "up" is v, the rest lies flat
        fun v(j: Int) = p[3 * j] * up[0] - p[3 * j + 1] * up[1] - up[2]
        val v6 = v(HIP)
        val v7 = v(HIP + 1)
        var fx = (p[HIP_X] - v6 * up[0] + p[HIP_X + 3] - v7 * up[0]) / 2
        var fy = (-p[HIP_X + 1] - v6 * up[1] - p[HIP_X + 4] - v7 * up[1]) / 2
        var fz = (-1 - v6 * up[2] - 1 - v7 * up[2]) / 2
        val length = sqrt(fx * fx + fy * fy + fz * fz) + 1e-6f
        fx /= length; fy /= length; fz /= length // forward over the floor, towards the hips
        val rx = fy * up[2] - fz * up[1]
        val ry = fz * up[0] - fx * up[2]
        val rz = fx * up[1] - fy * up[0] // and to the right of it
        for (j in 0 until joints) {
            val vj = v(j)
            val hx = p[3 * j] - vj * up[0]
            val hy = -p[3 * j + 1] - vj * up[1]
            val hz = -1 - vj * up[2]
            down[j] = vj
            forward[j] = max(hx * fx + hy * fy + hz * fz, 0.15f)
            aside[j] = hx * rx + hy * ry + hz * rz
        }
        fun reach(foot: Int) = max(height - ANKLE_HEIGHT, 0.05f) / max(-down[foot], 0.012f)
        val away1 = (reach(ANKLE) * forward[ANKLE]).coerceIn(0.5f, 15f)
        val away2 = (reach(ANKLE + 1) * forward[ANKLE + 1]).coerceIn(0.5f, 15f)
        val side1 = (reach(ANKLE) * aside[ANKLE]).coerceIn(-8f, 8f)
        val side2 = (reach(ANKLE + 1) * aside[ANKLE + 1]).coerceIn(-8f, 8f)
        val distance = min(away1, away2)

        var n = start
        for (j in 0 until joints) into[n++] = (height + distance * down[j] / forward[j]).coerceIn(-1f, 4f)
        fun x(j: Int) = (distance * aside[j] / forward[j]).coerceIn(-8f, 8f)
        val middle = (x(HIP) + x(HIP + 1)) / 2
        for (j in 0 until joints) into[n++] = (x(j) - middle).coerceIn(-3f, 3f)
        into[n++] = ln(distance)
        into[n++] = min((away1 - distance) / 2, 2f)
        into[n++] = min((away2 - distance) / 2, 2f)
        into[n++] = (side1 - (side1 + side2) / 2).coerceIn(-3f, 3f)
        into[n++] = (side2 - (side1 + side2) / 2).coerceIn(-3f, 3f)
        into[n++] = 1 / distance
        into[n++] = height
        return n
    }

    companion object {
        const val STEP = 1_000_000_000L / 15
        const val LONGEST_GAP = 500_000_000L
        private const val FACE = 5
        private const val HIP = 6
        private const val HIP_X = 3 * HIP
        private const val ANKLE = 10
        private const val ANKLE_HEIGHT = 0.09f
        private const val SIDE = 0.5f

        fun values(joints: Int) = 7 * joints + 15

        /** How many joints an angle model reads, from the number of values that it takes for each picture. */
        fun jointsFor(values: Int): Int {
            require(values >= values(12) && (values - 15) % 7 == 0) { "No angle model of this app takes $values values" }
            return (values - 15) / 7
        }
    }
}

/** How the camera is held and what it sees. */
object CameraGeometry {
    /**
     * The direction up, seen from the upright picture: right, up, and back towards the user. All 0 stays "straight up".
     *
     * @param gravity what Android's gravity sensor gives, in the axes of the phone held upright
     * @param deviceRotation as in [Rotation]
     */
    fun up(gravity: FloatArray, deviceRotation: Int, into: FloatArray) {
        val (x, y, z) = gravity
        val length = sqrt(x * x + y * y + z * z)
        if (!(length > 1f)) { // no sensor, or the phone falls
            into[0] = 0f; into[1] = 1f; into[2] = 0f
            return
        }
        into[0] = when (deviceRotation) { 1 -> -y; 2 -> -x; 3 -> y; else -> x } / length
        into[1] = when (deviceRotation) { 1 -> x; 2 -> -y; 3 -> -x; else -> y } / length
        into[2] = z / length
    }

    /** Most phones have about this focal length, in lengths of the longer side of the picture. */
    const val USUAL_FOCAL = 0.75f

    /**
     * The focal length in pixels of a picture of [width] x [height] that shows as much of the sensor as fits.
     *
     * @param focal focal length in mm. @param sensorWidth width of all [allPixels] in mm
     * @param activeWidth and [activeHeight]: the pixels of the sensor that make pictures
     */
    fun focalPixels(focal: Float, sensorWidth: Float, allPixels: Int, activeWidth: Int, activeHeight: Int, width: Int, height: Int): Float {
        val result = focal / sensorWidth * allPixels * max(width / activeWidth.toFloat(), height / activeHeight.toFloat())
        val usual = USUAL_FOCAL * max(width, height)
        return if (result > usual / 3 && result < usual * 4) result else usual // a phone with wrong data
    }
}

/** Lets at most 15 pictures a second through, because the angle model learned from that many. */
class Pace {
    private var last = Long.MIN_VALUE

    fun isDue(timeNanos: Long) = last == Long.MIN_VALUE || timeNanos < last || timeNanos - last >= JointWindow.STEP - TOLERANCE

    fun taken(timeNanos: Long) {
        last = timeNanos
    }

    private companion object {
        const val TOLERANCE = 10_000_000L // cameras are not exactly on time
    }
}
