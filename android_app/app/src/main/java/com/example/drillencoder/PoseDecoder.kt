package com.example.drillencoder

import kotlin.math.max
import kotlin.math.min

/**
 * Turns the raw output of the YOLO pose model into people. Free of Android, so that its tests run on
 * the JVM.
 */
object PoseDecoder {
    /** The values of one candidate: 4 for the box, 1 score, 17 keypoints with 3 each. */
    const val VALUES = 56

    /** The joints of a person, as in the COCO dataset: 5 in the face, then left before right from the shoulders to the ankles. */
    const val JOINTS = 17
    private const val CONF_THRESHOLD = 0.3f
    private const val IOU_THRESHOLD = 0.5f

    /**
     * @param output the model output as [56][candidates]: 0-3 box, 4 score, 5-55 keypoints. All coordinates
     * are 0..1 of the picture, and a little outside for a joint that the model places beyond the edge. The
     * number of candidates depends on the input size: 8400 at 640, 3552 at 416.
     * @return one [Person] for each detection that is left after NMS, keypoints as in the output
     */
    fun decode(output: Array<FloatArray>): List<Person> {
        val candidates = mutableListOf<Candidate>()
        val scores = output[4]

        for (i in scores.indices) {
            val score = scores[i]
            if (score > CONF_THRESHOLD) {
                val cx = output[0][i]
                val cy = output[1][i]
                val w = output[2][i]
                val h = output[3][i]
                val x1 = cx - w / 2
                val y1 = cy - h / 2
                val x2 = cx + w / 2
                val y2 = cy + h / 2
                
                val keypoints = mutableListOf<Keypoint>()
                for (k in 0 until JOINTS) {
                    keypoints.add(Keypoint(output[5 + k * 3][i], output[6 + k * 3][i], output[7 + k * 3][i]))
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
                        if (iou > IOU_THRESHOLD) {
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

    private data class Candidate(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val score: Float, val keypoints: List<Keypoint>
    )
}
