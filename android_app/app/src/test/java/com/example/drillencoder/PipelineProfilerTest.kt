package com.example.drillencoder

import android.util.Log
import com.example.drillencoder.PipelineProfiler.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private const val WINDOW = 60

/** The profiler is one object for the whole app, so each test starts with a fresh window. */
abstract class ProfilerTest {
    @Before
    fun startFreshWindow() {
        Log.messages.clear()
        while (Log.messages.isEmpty()) PipelineProfiler.frameComplete()
        Log.messages.clear()
    }

    protected fun frames(count: Int) = repeat(count) { PipelineProfiler.frameComplete() }

    protected fun stage(stage: Stage, milliseconds: Long = 0) {
        PipelineProfiler.begin(stage)
        if (milliseconds > 0) Thread.sleep(milliseconds)
        PipelineProfiler.end(stage)
    }

    /** Ends the window and gives its report. */
    protected fun report(): String {
        frames(WINDOW)
        return Log.messages.single()
    }

    protected fun String.line(stage: Stage) = lines().single { it.trim().startsWith(stage.name) }
    protected fun String.number(name: String) = Regex("$name= *(\\d+)").find(this)!!.groupValues[1].toInt()
}

class PipelineProfilerNormalTest : ProfilerTest() {

    @Test
    fun `a report comes every 60 frames`() {
        frames(WINDOW * 3)
        assertEquals(3, Log.messages.size)
    }

    @Test
    fun `the report names its window and its log tag`() {
        assertTrue(report().startsWith("PipelineProfiler: ===== Pipeline Stats (60 frames in "))
    }

    @Test
    fun `every stage has one line`() {
        val report = report()
        for (stage in Stage.values()) report.line(stage)
    }

    @Test
    fun `a stage shows its average and its longest time`() {
        stage(Stage.DEPTH_FUSE, 10)
        stage(Stage.DEPTH_FUSE, 40)
        val line = report().line(Stage.DEPTH_FUSE)
        assertTrue(line, line.number("avg") in 25..45)
        assertTrue(line, line.number("max") in 40..70)
    }

    @Test
    fun `stages are timed apart`() {
        stage(Stage.YUV_TO_RGB, 30)
        stage(Stage.YOLO_INFERENCE)
        val report = report()
        assertTrue(report.line(Stage.YUV_TO_RGB).number("avg") >= 30)
        assertEquals(0, report.line(Stage.YOLO_INFERENCE).number("avg"))
    }

    @Test
    fun `a stage can run inside another`() {
        PipelineProfiler.begin(Stage.INFERENCE_TOTAL)
        stage(Stage.YOLO_INFERENCE, 20)
        PipelineProfiler.end(Stage.INFERENCE_TOTAL)
        val report = report()
        assertTrue(report.line(Stage.INFERENCE_TOTAL).number("avg") >= report.line(Stage.YOLO_INFERENCE).number("avg"))
    }

    @Test
    fun `a stage shows its share of the whole frame`() {
        PipelineProfiler.begin(Stage.FRAME_TOTAL)
        stage(Stage.SESSION_UPDATE, 30)
        Thread.sleep(30)
        PipelineProfiler.end(Stage.FRAME_TOTAL)
        val line = report().line(Stage.SESSION_UPDATE)
        val share = Regex("\\( *(\\d+)%\\)").find(line)!!.groupValues[1].toInt()
        assertTrue(line, share in 35..65)
    }

    @Test
    fun `depth lookups are shown as shares`() {
        repeat(6) { PipelineProfiler.depthMedianHit() }
        repeat(3) { PipelineProfiler.depthSpiralHit() }
        PipelineProfiler.depthFail()
        assertTrue(report().contains("Depth lookups: median=60%  spiral=30%  fail=10%  (n=10)"))
    }

    @Test
    fun `the report tells how many joints kept their depth and the largest spread in one person`() {
        repeat(20) { PipelineProfiler.depthMedianHit() }
        PipelineProfiler.depthKept(10, 0.4f)
        PipelineProfiler.depthKept(5, 1.26f)
        PipelineProfiler.depthKept(0, 0f)
        assertTrue(report().contains("(n=20)  kept=75%  spread=1.3m"))
        Log.messages.clear()
        PipelineProfiler.depthFail()
        assertTrue(report().contains("(n=1)  kept=0%  spread=0.0m"))
    }

    @Test
    fun `the report tells for how many people the depth was too old`() {
        PipelineProfiler.depthMedianHit()
        repeat(3) { PipelineProfiler.depthKept(0, 0f, old = true) }
        PipelineProfiler.depthKept(10, 0.4f)
        assertTrue(report().contains("spread=0.4m  old=75%"))
        Log.messages.clear()
        PipelineProfiler.depthFail()
        assertTrue(report().contains("old=0%"))
    }

    @Test
    fun `the report tells how many people did not match their distance in size`() {
        PipelineProfiler.depthMedianHit()
        repeat(3) { PipelineProfiler.depthKept(10, 0.4f) }
        PipelineProfiler.depthKept(0, 0f, wrongSize = true)
        assertTrue(report().contains("old=0%  size=25%"))
        Log.messages.clear()
        PipelineProfiler.depthFail()
        assertTrue(report().contains("size=0%"))
    }

    @Test
    fun `IPS counts the inferences, not the frames`() {
        repeat(15) { stage(Stage.INFERENCE_TOTAL, 2) }
        val header = report().lines().first()
        val fps = Regex("GL_fps=([\\d.]+)").find(header)!!.groupValues[1].toDouble()
        val ips = Regex("IPS=([\\d.]+)").find(header)!!.groupValues[1].toDouble()
        assertEquals(header, fps / 4, ips, fps * 0.01 + 0.1)
    }
}

class PipelineProfilerEdgeTest : ProfilerTest() {

    @Test
    fun `59 frames are not enough for a report`() {
        frames(WINDOW - 1)
        assertTrue(Log.messages.isEmpty())
        frames(1)
        assertEquals(1, Log.messages.size)
    }

    @Test
    fun `a stage that never ran says so`() {
        assertTrue(report().line(Stage.ACQUIRE_DEPTH).endsWith("no samples"))
    }

    @Test
    fun `a window without depth lookups does not mention them`() {
        assertFalse(report().contains("Depth lookups"))
    }

    @Test
    fun `times do not carry over to the next window`() {
        stage(Stage.DEPTH_FUSE, 5)
        report()
        Log.messages.clear()
        assertTrue(report().line(Stage.DEPTH_FUSE).endsWith("no samples"))
    }

    @Test
    fun `depth lookups do not carry over to the next window`() {
        PipelineProfiler.depthFail()
        report()
        Log.messages.clear()
        assertFalse(report().contains("Depth lookups"))
    }

    @Test
    fun `more samples than frames keep the last 60`() {
        stage(Stage.YOLO_INFERENCE, 60)
        repeat(WINDOW) { stage(Stage.YOLO_INFERENCE) }
        assertTrue(report().line(Stage.YOLO_INFERENCE).number("max") < 60)
    }

    @Test
    fun `IPS is limited to the window`() {
        repeat(WINDOW * 3) { stage(Stage.INFERENCE_TOTAL) }
        val header = report().lines().first()
        val fps = Regex("GL_fps=([\\d.]+)").find(header)!!.groupValues[1]
        assertTrue(header, header.contains("IPS=$fps"))
    }

    @Test
    fun `uneven shares are rounded down`() {
        PipelineProfiler.depthMedianHit()
        PipelineProfiler.depthSpiralHit()
        PipelineProfiler.depthFail()
        assertTrue(report().contains("median=33%  spiral=33%  fail=33%  (n=3)"))
    }

    @Test
    fun `a stage without a frame time has no share`() {
        stage(Stage.DEPTH_FUSE, 5)
        assertTrue(report().line(Stage.DEPTH_FUSE).endsWith("(  - )"))
    }

    @Test
    fun `profile_summary can read the report`() {
        stage(Stage.FRAME_TOTAL, 5)
        PipelineProfiler.depthMedianHit()
        val report = report()
        assertTrue(Regex("\\((\\d+) frames in ([\\d.]+)s, GL_fps=([\\d.]+), IPS=([\\d.]+)\\)").containsMatchIn(report))
        assertTrue(Regex("FRAME_TOTAL +\\[frame *] avg= *\\d+ms max= *\\d+ms").containsMatchIn(report))
    }
}
