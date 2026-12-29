package com.example.drillencoder

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Pure-Vision mode without its screen: camera pictures in, joints and angles out.
 *
 * Two pictures are on their way at the same time: while the models work on one, the camera thread prepares the next. The
 * models load, run and close on their own thread. The [listener] is called on that thread too.
 */
class PureVision(private val context: Context, private val solution: Solution, private val listener: Listener) : AutoCloseable {
    interface Listener {
        /** The models are loaded. @param hardware what runs the joint model: "GPU" or "CPU" */
        fun onReady(hardware: String)

        /** Once for each picture. @param pose joints in 0..1 of the camera image, or null when nobody was found */
        fun onPicture(pose: MeasuredPose?, width: Int, height: Int)

        fun onProblem(what: String, problem: Throwable)
    }

    /** The camera has to give its pictures on this thread. */
    val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val modelExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var engine: PoseAngles? = null // null until the models are loaded

    /** Focal length in pixels for a picture of this size. Until the camera is known, that of most phones. */
    @Volatile
    var focalPixels: (width: Int, height: Int) -> Float = { width, height -> CameraGeometry.USUAL_FOCAL * maxOf(width, height) }

    /** How the phone is held, as in [Rotation]. */
    @Volatile
    var deviceRotation = 0

    /** One picture on its way to the models. It belongs to the thread that works on it. */
    private class Prepared {
        var whole: ByteBuffer? = null
        var cut: ByteBuffer? = null
        var seen: CutOut? = null // null: look for a person in the whole picture
        var cameraWidth = 0
        var cameraHeight = 0
        var rotation = 0
        val info = PictureInfo()
    }

    private val free = ArrayBlockingQueue<Prepared>(2).apply { repeat(2) { add(Prepared()) } }

    // Camera thread only
    private val pace = Pace()
    private val converter by lazy { YuvToRgbConverter(context) }
    private var bitmap: Bitmap? = null
    private var wholePreparer: ImagePreparer? = null
    private var cutPreparer: ImagePreparer? = null

    private var lastRotation = -1 // model thread only

    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravity = FloatArray(3)
    private val gravityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) = synchronized(gravity) { event.values.copyInto(gravity, 0, 0, 3); Unit }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    init {
        // Without this sensor the phone counts as held straight
        sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sensors.registerListener(gravityListener, it, SensorManager.SENSOR_DELAY_UI) }
        modelExecutor.execute {
            try {
                val loaded = PoseAngles(context, solution)
                engine = loaded
                listener.onReady(loaded.hardware)
            } catch (t: Throwable) {
                listener.onProblem("Error loading the models", t)
            }
        }
    }

    /** Camera thread: takes a picture if it is time for one and one of the two places is free. Always closes [image]. */
    fun take(image: ImageProxy) = image.use {
        val engine = engine ?: return
        val time = image.imageInfo.timestamp
        if (!pace.isDue(time)) return
        val next = free.poll() ?: return
        PipelineProfiler.begin(PipelineProfiler.Stage.FRAME_TOTAL)
        try {
            prepare(engine, image, time, next)
            modelExecutor.execute { work(engine, next) }
            pace.taken(time)
        } catch (t: Throwable) {
            free.add(next)
            if (t !is RejectedExecutionException) listener.onProblem("Error preparing a picture", t) // else the screen is closing
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.FRAME_TOTAL)
            PipelineProfiler.frameComplete()
        }
    }

    private fun prepare(engine: PoseAngles, image: ImageProxy, time: Long, next: Prepared) {
        val picture = bitmap?.takeIf { it.width == image.width && it.height == image.height }
            ?: Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
        PipelineProfiler.begin(PipelineProfiler.Stage.YUV_TO_RGB)
        try {
            converter.yuvToRgb(image, picture)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.YUV_TO_RGB)
        }
        PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_PREPROCESS)
        try {
            val held = deviceRotation
            next.rotation = Rotation.ofImage(held, portrait = image.imageInfo.rotationDegrees)
            next.cameraWidth = image.width
            next.cameraHeight = image.height
            val turned = next.rotation == 90 || next.rotation == 270
            next.info.width = if (turned) image.height else image.width
            next.info.height = if (turned) image.width else image.height
            next.info.focal = focalPixels(image.width, image.height)
            next.info.timeNanos = time
            synchronized(gravity) { CameraGeometry.up(gravity, held, next.info.up) }
            next.seen = engine.cutOut
            val seen = next.seen
            if (seen == null) {
                val preparer = wholePreparer ?: ImagePreparer(engine.wholeSize).also { wholePreparer = it }
                val input = next.whole ?: preparer.newInput().also { next.whole = it }
                preparer.prepare(picture, next.rotation, input)
            } else {
                val preparer = cutPreparer ?: ImagePreparer(engine.cutWidth, engine.cutHeight).also { cutPreparer = it }
                val input = next.cut ?: preparer.newInput().also { next.cut = it }
                preparer.prepareCutOut(picture, next.rotation, seen, solution.background, input)
            }
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.YOLO_PREPROCESS)
        }
    }

    /** Model thread: input to joints and angles. */
    private fun work(engine: PoseAngles, next: Prepared) {
        PipelineProfiler.begin(PipelineProfiler.Stage.INFERENCE_TOTAL)
        try {
            var pose: MeasuredPose? = null
            val seen = next.seen
            if (next.rotation != lastRotation) { // the places of the joints before belong to another picture
                lastRotation = next.rotation
                engine.forget()
                if (seen == null) engine.find(next.whole!!, next.info)
            } else if (seen == null) {
                engine.find(next.whole!!, next.info)
            } else {
                pose = engine.measure(next.cut!!, seen, next.info)
            }
            val upright = pose
            listener.onPicture(upright?.let { MeasuredPose(Rotation.toCameraImage(listOf(it.person), next.rotation, next.cameraWidth, next.cameraHeight).single(), it.angles) },
                next.cameraWidth, next.cameraHeight)
        } catch (t: Throwable) {
            listener.onProblem("Error measuring a picture", t)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.INFERENCE_TOTAL)
            free.add(next) // the place is always free again
        }
    }

    /** Can be called on any thread. The models close after the pictures that are still on their way. */
    override fun close() {
        sensors.unregisterListener(gravityListener)
        cameraExecutor.shutdown()
        modelExecutor.execute {
            engine?.close()
            engine = null
        }
        modelExecutor.shutdown()
    }
}
