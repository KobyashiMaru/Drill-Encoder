package com.example.drillencoder

/**
 * The ways to get joint angles from the camera alone. The owner chose these three on 2026-12-30.
 *
 * @param title what the menu shows. It is also the value of the intent extra `MODEL_TYPE`
 * @param jointModel finds the joints in a cut-out around the person
 * @param angleModel reads the joints of the last pictures and gives the angles. It was trained on the mistakes of
 * [jointModel], so the two belong together
 * @param room how much larger than the person the cut-out is
 * @param background gray value around the picture, 0 to 255. Both as in the training of [jointModel]
 * @param limits see [AngleLimits]
 */
enum class Solution(
    val title: String, val jointModel: String, val angleModel: String, val room: Float, val background: Int,
    val limits: AngleLimits
) {
    LARGE_HRNET("Large HRNet + Transformer", "hrnetw32.tflite", "trans2.tflite", 1.25f, 0, AngleLimits(
        elbow = floatArrayOf(NO, NO, 9.1f, 7.0f),
        shoulder = floatArrayOf(8.1f, 6.6f, NO, NO),
        hip = floatArrayOf(NO, 4.3f, 3.9f, 7.2f, 13.9f, 15.1f),
        knee = floatArrayOf(4.7f, 3.8f, NO, 3.7f, NO, 5.1f))),
    SMALL_HRNET("Small HRNet + Transformer", "lite30c.tflite", "trans2-small.tflite", 1.25f, 0, AngleLimits(
        elbow = floatArrayOf(NO, 7.0f, 6.6f, 6.6f),
        shoulder = floatArrayOf(8.1f, 6.6f, NO, NO),
        hip = floatArrayOf(NO, 4.2f, 3.9f, 5.3f, 5.4f, 23.3f),
        knee = floatArrayOf(NO, 3.7f, NO, 3.8f, NO, 4.3f))),
    YOLO_POSE("YOLO Pose + Transformer", "yolov26n-640.tflite", "trans2-yolo.tflite", 1.5f, 114, AngleLimits(
        elbow = floatArrayOf(NO, 7.5f, 7.1f, 6.6f),
        shoulder = floatArrayOf(7.9f, 6.4f, NO, NO),
        hip = floatArrayOf(NO, 4.3f, NO, 5.3f, 7.5f, 27.7f),
        knee = floatArrayOf(NO, 4.2f, NO, NO, NO, 5.2f)));

    companion object {
        /** Finds the person in the whole picture, at the start and when the person was lost. The same for all three. */
        const val FINDER = "yolov26n-640.tflite"

        fun named(title: String?): Solution = values().firstOrNull { it.title == title } ?: LARGE_HRNET
    }
}

private const val NO = AngleLimits.NEVER

/**
 * When an angle is sure enough to be shown: the angle model says by how many degrees it may be wrong, and that has to
 * be below a limit. 80% of the angles that pass were within 10 degrees of the truth on the pictures that the limits
 * were chosen on (`limits_phone.py` in `simulation/s1` of the drill library).
 *
 * Each list has pairs: seen from in front or behind, then from the side. Elbow and shoulder have a pair for an angle under
 * 140 degrees and one for the rest. Hip and knee have three pairs: under 140, 140 to 155, and over 155.
 */
class AngleLimits(private val elbow: FloatArray, private val shoulder: FloatArray, private val hip: FloatArray, private val knee: FloatArray) {
    init {
        require(elbow.size == 4 && shoulder.size == 4 && hip.size == 6 && knee.size == 6)
    }

    /** @param missBy by how many degrees the model expects to be wrong */
    fun allows(angle: BodyAngle, degrees: Float, missBy: Float, fromSide: Boolean): Boolean {
        val limit = when (angle) {
            BodyAngle.LEFT_ELBOW, BodyAngle.RIGHT_ELBOW -> elbow
            BodyAngle.LEFT_SHOULDER, BodyAngle.RIGHT_SHOULDER -> shoulder
            BodyAngle.LEFT_HIP, BodyAngle.RIGHT_HIP -> hip
            BodyAngle.LEFT_KNEE, BodyAngle.RIGHT_KNEE -> knee
        }
        val bend = if (degrees < 140) 0 else if (limit.size == 4 || degrees < 155) 1 else 2
        return missBy <= limit[bend * 2 + if (fromSide) 1 else 0] // also false when one of them is not a number
    }

    companion object {
        const val NEVER = -1f
    }
}
