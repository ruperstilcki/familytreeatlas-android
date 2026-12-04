package app.familytreeatlas.core.layout

import kotlin.test.assertTrue
import kotlin.test.fail

/** No two boxes overlap, and every box is inside the chart. */
internal fun assertNoOverlap(l: TreeLayout, context: String = "") {
    val w = l.style.boxWidth
    val h = l.style.boxHeight
    val boxes = l.boxes.sortedBy { it.x }
    for (i in boxes.indices) {
        var j = i + 1
        while (j < boxes.size && boxes[j].x < boxes[i].x + w - 1e-6) {
            val a = boxes[i]
            val b = boxes[j]
            if (a.y < b.y + h - 1e-6 && b.y < a.y + h - 1e-6) fail("$context: boxes overlap: $a and $b")
            j++
        }
    }
    for (b in boxes) {
        assertTrue(b.x >= -1e-6 && b.y >= -1e-6 && b.x + w <= l.width + 1e-6 && b.y + h <= l.height + 1e-6, "$context: box outside bounds: $b")
    }
}
