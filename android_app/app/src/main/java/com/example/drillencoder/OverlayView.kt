package com.example.drillencoder

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.roundToInt

data class Person(val keypoints: List<Keypoint>)
data class Keypoint(
    val x: Float, val y: Float, val conf: Float,
    var x3d: Float = 0f, var y3d: Float = 0f, var z3d: Float = 0f,
    var depthError: String? = null
)

class OverlayView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private var results: List<Person> = emptyList()
    private var angles: BodyAngles? = null

    /** Joints that are less sure are not drawn. */
    var minConfidence = 0.5f

    /** Degrees to turn the angles clockwise, so that they can be read when the phone is held sideways. */
    var labelRotation = 0f
        set(value) {
            field = value
            invalidate()
        }
    private val pointPaint = Paint().apply {
        color = Color.RED
        style = Paint.Style.FILL
        strokeWidth = 15f
    }
    private val linePaint = Paint().apply {
        color = Color.CYAN
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 18 * resources.displayMetrics.density
        isFakeBoldText = true
    }
    private val labelBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
    private val labels = Array(181) { "$it°" }

    // Skeleton connections (indices based on COCO keypoints)
    private val skeletonConnections = listOf(
        Pair(5, 6), Pair(5, 7), Pair(7, 9), Pair(6, 8), Pair(8, 10),
        Pair(11, 12), Pair(5, 11), Pair(6, 12), Pair(11, 13), Pair(13, 15),
        Pair(12, 14), Pair(14, 16), Pair(0, 1), Pair(0, 2), Pair(1, 3),
        Pair(2, 4), Pair(0, 5), Pair(0, 6)
    )

    /** @param newAngles the angles of the first person, drawn next to the joints. An angle that is not sure shows a dash */
    fun setResults(newResults: List<Person>, newAngles: BodyAngles? = null) {
        results = newResults
        angles = newAngles
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (person in results) {
            val keypoints = person.keypoints
            // Draw connections
            for ((start, end) in skeletonConnections) {
                if (start < keypoints.size && end < keypoints.size) {
                    val p1 = keypoints[start]
                    val p2 = keypoints[end]
                    // Use normalized coordinates (0..1) * view size
                    if (p1.conf > minConfidence && p2.conf > minConfidence) {
                        canvas.drawLine(p1.x * width, p1.y * height, p2.x * width, p2.y * height, linePaint)
                    }
                }
            }
            // Draw points
            for (point in keypoints) {
                if (point.conf > minConfidence) {
                    canvas.drawCircle(point.x * width, point.y * height, 10f, pointPaint)
                }
            }
        }
        val shown = angles
        if (shown != null && results.isNotEmpty()) drawAngles(canvas, results[0].keypoints, shown)
    }

    private fun drawAngles(canvas: Canvas, keypoints: List<Keypoint>, angles: BodyAngles) {
        val halfWidth = labelPaint.textSize * 1.25f
        val halfHeight = labelPaint.textSize * 0.65f
        for ((i, angle) in BodyAngle.all.withIndex()) {
            val joint = keypoints[angle.keypoint]
            if (joint.conf <= minConfidence) continue
            // Beside the body: the label of the left one of two joints goes to the left
            val other = keypoints[BodyAngle.all[i xor 1].keypoint]
            val side = if (joint.x < other.x || joint.x == other.x && i % 2 == 0) -1 else 1
            val x = joint.x * width + side * (halfWidth + 20)
            val y = joint.y * height
            canvas.save()
            canvas.rotate(labelRotation, x, y)
            canvas.drawRoundRect(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight, halfHeight, halfHeight, labelBackPaint)
            val text = if (angles.shown[i]) labels[angles.degrees[i].roundToInt().coerceIn(0, 180)] else "–"
            canvas.drawText(text, x, y - (labelPaint.ascent() + labelPaint.descent()) / 2, labelPaint)
            canvas.restore()
        }
    }
}
