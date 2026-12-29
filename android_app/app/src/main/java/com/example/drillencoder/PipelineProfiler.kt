package com.example.drillencoder

import android.util.Log
import androidx.tracing.Trace

/**
 * Per-stage pipeline profiler for IPS diagnosis.
 *
 * Two outputs from a single instrumentation point:
 *   1. logcat summary every WINDOW frames (avg/max per stage, depth hit rates)
 *   2. Perfetto / Android Studio System Trace markers (Trace.beginSection)
 *
 * Threading model:
 *   - Each Stage is owned by exactly one thread (see Stage.owner). begin/end for a
 *     given stage must come from its owning thread. Counts/samples are written by
 *     the owner only; the dump (on GL thread) reads cross-thread but accepts
 *     occasional stale values — fine for profiling.
 *   - frameComplete() must be called from the GL thread (ToF) or the camera thread of
 *     PureVision, whichever runs the per-frame loop in the active mode.
 *
 * Disabled in release builds (ENABLED = BuildConfig.DEBUG) — begin/end early-return.
 */
object PipelineProfiler {
    private const val TAG = "PipelineProfiler"
    private const val WINDOW = 60

    val ENABLED = BuildConfig.DEBUG

    enum class Stage(val owner: String) {
        FRAME_TOTAL("frame"),
        SESSION_UPDATE("GL"),
        ACQUIRE_DEPTH("GL"),
        DEPTH_FUSE("GL"),
        COORD_TRANSFORM("GL"),
        OVERLAY_POST("GL"),
        ACQUIRE_CAMERA("GL"),
        YUV_TO_RGB("prep"),
        INFERENCE_TOTAL("bgExec"),
        YOLO_PREPROCESS("prep"),
        YOLO_INFERENCE("bgExec"),
        YOLO_POSTPROCESS("bgExec"),
        JOINT_INFERENCE("bgExec"),
        ANGLE_INFERENCE("bgExec"),
        KEYPOINT_UNROTATE("bgExec"),
    }

    private val stages = Stage.values()
    private val samples = Array(stages.size) { LongArray(WINDOW) }
    private val counts = IntArray(stages.size)
    private val starts = LongArray(stages.size)

    @Volatile private var depthMedianHits = 0
    @Volatile private var depthSpiralHits = 0
    @Volatile private var depthFails = 0
    @Volatile private var depthKept = 0
    @Volatile private var depthSpread = 0f
    @Volatile private var depthPeople = 0
    @Volatile private var depthOld = 0
    @Volatile private var depthWrongSize = 0

    private var frameCounter = 0
    private var windowStartMs = System.currentTimeMillis()

    fun begin(stage: Stage) {
        if (!ENABLED) return
        starts[stage.ordinal] = System.nanoTime()
        Trace.beginSection(stage.name)
    }

    fun end(stage: Stage) {
        if (!ENABLED) return
        val elapsed = System.nanoTime() - starts[stage.ordinal]
        val idx = stage.ordinal
        val c = counts[idx]
        samples[idx][c % WINDOW] = elapsed
        counts[idx] = c + 1
        Trace.endSection()
    }

    fun depthMedianHit() { if (ENABLED) depthMedianHits++ }
    fun depthSpiralHit() { if (ENABLED) depthSpiralHits++ }
    fun depthFail()      { if (ENABLED) depthFails++ }

    /**
     * For each person: how many joints got a distance in the end, how far apart those are in meters, whether the depth
     * was too [old] to use, and whether the distance did not match the person's size in the picture.
     */
    fun depthKept(joints: Int, spread: Float, old: Boolean = false, wrongSize: Boolean = false) {
        if (!ENABLED) return
        depthPeople++
        if (old) depthOld++
        if (wrongSize) depthWrongSize++
        depthKept += joints
        if (spread > depthSpread) depthSpread = spread
    }

    fun frameComplete() {
        if (!ENABLED) return
        frameCounter++
        if (frameCounter >= WINDOW) {
            dumpSummary()
            resetWindow()
        }
    }

    private fun dumpSummary() {
        val now = System.currentTimeMillis()
        val elapsedSec = (now - windowStartMs).coerceAtLeast(1L) / 1000.0

        val frameAvgNs = avgNanos(Stage.FRAME_TOTAL)
        val infAvgNs   = avgNanos(Stage.INFERENCE_TOTAL)

        val glFps = WINDOW / elapsedSec
        val inferenceCount = minOf(counts[Stage.INFERENCE_TOTAL.ordinal], WINDOW)
        val ips = inferenceCount / elapsedSec

        val sb = StringBuilder(1024)
        sb.append("===== Pipeline Stats (")
          .append(WINDOW).append(" frames in ")
          .append(String.format("%.1fs", elapsedSec))
          .append(", GL_fps=").append(String.format("%.1f", glFps))
          .append(", IPS=").append(String.format("%.1f", ips))
          .append(") =====")

        for (s in stages) {
            val n = minOf(counts[s.ordinal], WINDOW)
            if (n == 0) {
                sb.append("\n  ").append(pad(s.name)).append("[").append(s.owner).append("] no samples")
                continue
            }
            val arr = samples[s.ordinal]
            var sum = 0L
            var max = 0L
            for (i in 0 until n) {
                val v = arr[i]
                sum += v
                if (v > max) max = v
            }
            val avgNs = sum / n
            val refNs = when (s.owner) {
                "GL"     -> frameAvgNs
                "bgExec" -> infAvgNs
                else     -> 0L
            }
            val pctStr = if (refNs > 0) String.format("%3.0f%%", avgNs * 100.0 / refNs) else "  - "
            sb.append("\n  ").append(pad(s.name))
              .append("[").append(padOwner(s.owner)).append("] ")
              .append("avg=").append(String.format("%4d", avgNs / 1_000_000)).append("ms ")
              .append("max=").append(String.format("%4d", max / 1_000_000)).append("ms ")
              .append("(").append(pctStr).append(")")
        }

        val depthTotal = depthMedianHits + depthSpiralHits + depthFails
        if (depthTotal > 0) {
            sb.append("\n  Depth lookups: median=")
              .append(depthMedianHits * 100 / depthTotal).append("%  spiral=")
              .append(depthSpiralHits * 100 / depthTotal).append("%  fail=")
              .append(depthFails * 100 / depthTotal).append("%  (n=")
              .append(depthTotal).append(")  kept=")
              .append(depthKept * 100 / depthTotal).append("%  spread=")
              .append(String.format("%.1f", depthSpread)).append("m  old=")
              .append(if (depthPeople > 0) depthOld * 100 / depthPeople else 0).append("%  size=")
              .append(if (depthPeople > 0) depthWrongSize * 100 / depthPeople else 0).append("%")
        }
        sb.append("\n  NOTE: GL, prep and bgExec overlap; IPS bound by max(FRAME_TOTAL, YUV_TO_RGB + YOLO_PREPROCESS, INFERENCE_TOTAL)")
        Log.d(TAG, sb.toString())
    }

    private fun avgNanos(stage: Stage): Long {
        val idx = stage.ordinal
        val n = minOf(counts[idx], WINDOW)
        if (n == 0) return 0
        val arr = samples[idx]
        var sum = 0L
        for (i in 0 until n) sum += arr[i]
        return sum / n
    }

    private fun resetWindow() {
        for (i in counts.indices) counts[i] = 0
        depthMedianHits = 0
        depthSpiralHits = 0
        depthFails = 0
        depthKept = 0
        depthSpread = 0f
        depthPeople = 0
        depthOld = 0
        depthWrongSize = 0
        frameCounter = 0
        windowStartMs = System.currentTimeMillis()
    }

    private fun pad(s: String): String =
        if (s.length >= 20) s else s + " ".repeat(20 - s.length)

    private fun padOwner(s: String): String =
        if (s.length >= 6) s else s + " ".repeat(6 - s.length)
}
