package au.chompchamp

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.hypot

/**
 * The Measure tool drawn over the map ([Measure]): a line from the start to the end, a ring through the end
 * and the bearing and distance beside the line. Drag either end. Touches anywhere else go on to the map.
 */
class MeasureView(ctx: Context) : View(ctx) {

    interface Host {
        fun toScreen(p: LatLon): PointF?
        fun toLatLon(x: Float, y: Float): LatLon?
        fun boat(): LatLon?
        /** An end was dragged: refresh the readout. */
        fun moved()
    }

    var host: Host? = null
    var measure: Measure? = null
        set(v) { field = v; drag = Drag.NONE; invalidate() }
    var showRing = true
        set(v) { field = v; invalidate() }
    /** Size of the lines, ends and label (Display → Map symbols). */
    var scale = 1f
        set(v) { field = v; invalidate() }

    private enum class Drag { NONE, START, END }
    private var drag = Drag.NONE
    private var grabDx = 0f
    private var grabDy = 0f

    private val dp = ctx.resources.displayMetrics.density
    private val ink = ContextCompat.getColor(ctx, R.color.measure_line)
    private val casing = ContextCompat.getColor(ctx, R.color.measure_casing)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val ring = Path()

    override fun onDraw(c: Canvas) {
        val m = measure ?: return
        val h = host ?: return
        val boat = h.boat()
        val o = m.origin(boat)
        val a = h.toScreen(o) ?: return
        val b = h.toScreen(m.end(boat)) ?: return
        val w = 2f * dp * scale

        if (showRing && m.rangeNm > 0) {
            ring.reset()
            Geo.circle(o, m.rangeNm, 120).forEachIndexed { i, p ->
                val s = h.toScreen(p) ?: return@forEachIndexed
                if (i == 0) ring.moveTo(s.x, s.y) else ring.lineTo(s.x, s.y)
            }
            line(c, w * 0.8f, dashed = true) { c.drawPath(ring, it) }
        }
        line(c, w, dashed = false) { c.drawLine(a.x, a.y, b.x, b.y, it) }

        // Ends: a ring round the start (the boat shows through it), a solid dot at the end.
        val r = 7f * dp * scale
        fill.color = casing
        c.drawCircle(b.x, b.y, r + 2 * dp, fill)
        fill.color = ink
        c.drawCircle(b.x, b.y, r, fill)
        stroke.pathEffect = null
        stroke.color = casing; stroke.strokeWidth = w + 3 * dp
        c.drawCircle(a.x, a.y, r * 1.6f, stroke)
        stroke.color = ink; stroke.strokeWidth = w
        c.drawCircle(a.x, a.y, r * 1.6f, stroke)

        // The label beside the middle of the line, on the side away from the bottom of the screen.
        text.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f * scale, resources.displayMetrics)
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        val (lx, ly) = if (len < 80 * dp) b.x to b.y - r - 12 * dp
        else {
            var nx = -dy / len
            var ny = dx / len
            if (ny > 0) { nx = -nx; ny = -ny }
            val off = 10 * dp + text.textSize / 2
            (a.x + dx / 2 + nx * off) to (a.y + dy / 2 + ny * off)
        }
        val label = m.label()
        val base = ly + text.textSize / 3
        text.style = Paint.Style.STROKE; text.strokeWidth = 4 * dp; text.color = casing
        c.drawText(label, lx, base, text)
        text.style = Paint.Style.FILL; text.color = ink
        c.drawText(label, lx, base, text)
    }

    private inline fun line(c: Canvas, width: Float, dashed: Boolean, draw: (Paint) -> Unit) {
        stroke.pathEffect = if (dashed) DashPathEffect(floatArrayOf(8 * dp * scale, 6 * dp * scale), 0f) else null
        stroke.color = casing; stroke.strokeWidth = width + 3 * dp
        draw(stroke)
        stroke.color = ink; stroke.strokeWidth = width
        draw(stroke)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val m = measure ?: return false
        val h = host ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val boat = h.boat()
                val a = h.toScreen(m.origin(boat)) ?: return false
                val b = h.toScreen(m.end(boat)) ?: return false
                val reach = 28 * dp * maxOf(1f, scale)
                val toEnd = hypot(e.x - b.x, e.y - b.y)
                val toStart = hypot(e.x - a.x, e.y - a.y)
                // The end first: the start is often under the boat, which is easy to grab by accident.
                val (which, at) = when {
                    toEnd <= reach && toEnd <= toStart + 8 * dp -> Drag.END to b
                    toStart <= reach -> Drag.START to a
                    else -> return false
                }
                drag = which
                grabDx = at.x - e.x
                grabDy = at.y - e.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (drag == Drag.NONE) return false
                val p = h.toLatLon(e.x + grabDx, e.y + grabDy) ?: return true
                if (drag == Drag.END) m.moveEnd(p, h.boat()) else m.moveStart(p, h.boat())
                invalidate()
                h.moved()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = drag != Drag.NONE
                drag = Drag.NONE
                return was
            }
        }
        return drag != Drag.NONE
    }
}
