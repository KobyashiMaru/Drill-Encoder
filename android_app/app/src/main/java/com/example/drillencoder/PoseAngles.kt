package com.example.drillencoder

import android.content.Context
import java.nio.ByteBuffer

/**
 * What the engine has to know about a picture besides its pixels. Sizes are those of the upright picture.
 *
 * @param focal focal length in pixels
 * @param up as from [CameraGeometry.up]
 */
class PictureInfo(var width: Int = 0, var height: Int = 0, var focal: Float = 1f, var timeNanos: Long = 0, val up: FloatArray = floatArrayOf(0f, 1f, 0f))

/** One person in one picture: joints in 0..1 of the upright picture, and the angles. */
class MeasuredPose(val person: Person, val angles: BodyAngles)

/**
 * Joint angles from the camera alone, for one person: YOLO finds the person, a joint model looks at the cut-out around it, and the
 * angle model reads the joints of the last pictures.
 *
 * Making one takes seconds when the phone sees the models for the first time. It reuses its buffers and has no locks, so one
 * instance belongs to one thread. Call [close] on that thread. Only [cutOut] can be read by others.
 *
 * @param useGpu false to compare with the CPU
 */
class PoseAngles(context: Context, private val solution: Solution, useGpu: Boolean = true) : AutoCloseable {
    private val finder = YoloDetector(context, Solution.FINDER, useGpu)
    private val yoloJoints = solution.jointModel == Solution.FINDER // then the finder does this too
    private val jointModel = if (yoloJoints) null else opened(finder) { ModelRunner(context, solution.jointModel, useGpu) }
    private val angleModel = opened(finder, jointModel) { ModelRunner(context, solution.angleModel, useGpu = false, threads = 2) }

    /** Side of the picture that [find] takes, and size of the one that [measure] takes. */
    val wholeSize = finder.inputSize
    val cutWidth = jointModel?.inputShape?.get(2) ?: finder.inputSize
    val cutHeight = jointModel?.inputShape?.get(1) ?: finder.inputSize

    /** What runs the joint model: "GPU" or "CPU". */
    val hardware = jointModel?.hardware ?: finder.hardware

    /** Where the person is, for cutting out the next picture. Null as long as nobody is there. */
    @Volatile
    var cutOut: CutOut? = null
        private set

    private val maps = jointModel?.newOutput()
    private val joints = FloatArray(3 * (jointModel?.outputShape?.get(1) ?: PoseDecoder.JOINTS))
    private val pictures = angleModel.inputShape[1]
    private val window = JointWindow(pictures, JointWindow.jointsFor(angleModel.inputShape[2]))
    private val numbers = FloatArray(pictures * angleModel.inputShape[2])
    private val angleInput = angleModel.newInput()
    private val angleOutput = angleModel.newOutput()

    init {
        if (jointModel != null && jointModel.outputShape.size != 4 || angleOutput.size < 2 * BodyAngle.all.size) {
            close()
            throw IllegalArgumentException("The models of ${solution.title} do not have the form that the app can read")
        }
    }

    /** Looks for a person in the whole picture. If there is one, [cutOut] says where. */
    fun find(whole: ByteBuffer, picture: PictureInfo) {
        if (cutOut != null) return // found in the picture before, while this one was on its way
        val box = Follow.largest(finder.detect(whole), picture.width, picture.height) ?: return
        cutOut = CutOut.around(box, cutWidth, cutHeight, solution.room)
    }

    /**
     * The joints and angles of the person in [cut], or null when nobody is there any more.
     *
     * @param seen which part of the picture [cut] shows
     */
    fun measure(cut: ByteBuffer, seen: CutOut, picture: PictureInfo): MeasuredPose? {
        if (!findJoints(cut) || !Follow.isPerson(joints)) {
            cutOut = null
            return null
        }
        for (j in 0 until joints.size / 3) {
            joints[3 * j] = seen.pictureX(joints[3 * j])
            joints[3 * j + 1] = seen.pictureY(joints[3 * j + 1])
        }
        cutOut = CutOut.around(Follow.around(joints), cutWidth, cutHeight, solution.room)
        window.add(joints, picture.timeNanos, picture.focal, picture.width / 2f, picture.height / 2f)
        val person = Person(List(PoseDecoder.JOINTS) { Keypoint(joints[3 * it] / picture.width, joints[3 * it + 1] / picture.height, joints[3 * it + 2]) })
        return MeasuredPose(person, angles(picture.up))
    }

    /** Forgets the person and the pictures before, for example after the phone was turned. */
    fun forget() {
        cutOut = null
        window.clear()
    }

    /** Fills [joints] with 0..1 of the cut-out. */
    private fun findJoints(cut: ByteBuffer): Boolean {
        if (jointModel == null) {
            val person = Follow.middle(finder.detect(cut)) ?: return false
            person.keypoints.forEachIndexed { j, kpt ->
                joints[3 * j] = kpt.x
                joints[3 * j + 1] = kpt.y
                joints[3 * j + 2] = kpt.conf
            }
            return true
        }
        PipelineProfiler.begin(PipelineProfiler.Stage.JOINT_INFERENCE)
        try {
            jointModel.run(cut, maps!!)
            val (_, count, height, width) = jointModel.outputShape
            Heatmaps.joints(maps, count, height, width, joints)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.JOINT_INFERENCE)
        }
        return true
    }

    private fun angles(up: FloatArray): BodyAngles {
        PipelineProfiler.begin(PipelineProfiler.Stage.ANGLE_INFERENCE)
        try {
            window.write(up, PHONE_HEIGHT, numbers)
            angleInput.rewind()
            angleInput.asFloatBuffer().put(numbers)
            angleModel.run(angleInput, angleOutput)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.ANGLE_INFERENCE)
        }
        // The model answers for every picture of the window. The newest one is last
        val count = BodyAngle.all.size
        val start = angleOutput.size - 2 * count
        val degrees = FloatArray(count) { angleOutput[start + it] }
        val missBy = FloatArray(count) { angleOutput[start + count + it] }
        val side = window.fromSide()
        return BodyAngles(degrees, missBy, BooleanArray(count) { solution.limits.allows(BodyAngle.all[it], degrees[it], missBy[it], side) })
    }

    override fun close() {
        finder.close()
        jointModel?.close()
        angleModel.close()
    }

    companion object {
        /** Usual height of a phone on a stand, in meters. If it is 30% wrong, about 1 of 100 angles more is wrong. */
        const val PHONE_HEIGHT = 1.3f

        /** Opens a model, and closes the ones before if that fails. */
        private fun <T> opened(vararg before: AutoCloseable?, open: () -> T): T = try {
            open()
        } catch (t: Throwable) {
            before.forEach { it?.close() }
            throw t
        }
    }
}
