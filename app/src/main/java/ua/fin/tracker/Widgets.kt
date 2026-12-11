package ua.fin.tracker

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Іконки нижнього меню, намальовані кодом (без зовнішніх файлів). */
class NavIcon(ctx: Context, private val kind: String) : View(ctx) {
    var tint: Int = 0xFF888888.toInt()
        set(value) {
            field = value
            invalidate()
        }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        p.color = tint
        p.style = Paint.Style.FILL
        when (kind) {
            "home" -> {
                val path = Path()
                path.moveTo(w * 0.50f, h * 0.10f)
                path.lineTo(w * 0.94f, h * 0.50f)
                path.lineTo(w * 0.82f, h * 0.50f)
                path.lineTo(w * 0.82f, h * 0.90f)
                path.lineTo(w * 0.60f, h * 0.90f)
                path.lineTo(w * 0.60f, h * 0.64f)
                path.lineTo(w * 0.40f, h * 0.64f)
                path.lineTo(w * 0.40f, h * 0.90f)
                path.lineTo(w * 0.18f, h * 0.90f)
                path.lineTo(w * 0.18f, h * 0.50f)
                path.lineTo(w * 0.06f, h * 0.50f)
                path.close()
                canvas.drawPath(path, p)
            }
            "chart" -> {
                val r = w * 0.07f
                canvas.drawRoundRect(RectF(w * 0.14f, h * 0.52f, w * 0.34f, h * 0.90f), r, r, p)
                canvas.drawRoundRect(RectF(w * 0.40f, h * 0.12f, w * 0.60f, h * 0.90f), r, r, p)
                canvas.drawRoundRect(RectF(w * 0.66f, h * 0.36f, w * 0.86f, h * 0.90f), r, r, p)
            }
            "folder" -> {
                val r = w * 0.09f
                canvas.drawRoundRect(RectF(w * 0.08f, h * 0.16f, w * 0.46f, h * 0.40f), r, r, p)
                canvas.drawRoundRect(RectF(w * 0.08f, h * 0.28f, w * 0.92f, h * 0.86f), r, r, p)
            }
            else -> {
                val r = h * 0.05f
                canvas.drawRoundRect(RectF(w * 0.08f, h * 0.22f, w * 0.92f, h * 0.30f), r, r, p)
                canvas.drawRoundRect(RectF(w * 0.08f, h * 0.48f, w * 0.92f, h * 0.56f), r, r, p)
                canvas.drawRoundRect(RectF(w * 0.08f, h * 0.74f, w * 0.92f, h * 0.82f), r, r, p)
                canvas.drawCircle(w * 0.68f, h * 0.26f, h * 0.12f, p)
                canvas.drawCircle(w * 0.30f, h * 0.52f, h * 0.12f, p)
                canvas.drawCircle(w * 0.62f, h * 0.78f, h * 0.12f, p)
            }
        }
    }
}

/** Кільце прогресу (використовується для «Безпечного дня»). */
class RingView(ctx: Context) : View(ctx) {
    var progress: Float = 0f
        set(value) {
            field = value
            invalidate()
        }
    var ringColor: Int = 0xFF1B9E6B.toInt()
    var trackColor: Int = 0x22888888

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = Math.min(width, height).toFloat()
        val stroke = s * 0.12f
        val left = (width - s) / 2f + stroke / 2f
        val top = (height - s) / 2f + stroke / 2f
        val rect = RectF(left, top, left + s - stroke, top + s - stroke)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        p.color = trackColor
        canvas.drawArc(rect, 0f, 360f, false, p)
        val sweep = 360f * Math.min(Math.max(progress, 0f), 1f)
        if (sweep > 0f) {
            p.color = ringColor
            canvas.drawArc(rect, -90f, sweep, false, p)
        }
    }
}

/** Кільцева діаграма витрат за категоріями. */
class DonutView(ctx: Context) : View(ctx) {
    var slices: List<Pair<Int, Long>> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        var total = 0L
        for (s in slices) total += s.second
        if (total <= 0L) return
        val side = Math.min(width, height).toFloat()
        val stroke = side * 0.16f
        val left = (width - side) / 2f + stroke / 2f
        val top = (height - side) / 2f + stroke / 2f
        val rect = RectF(left, top, left + side - stroke, top + side - stroke)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.BUTT
        var start = -90f
        for (s in slices) {
            val sweep = 360f * s.second.toFloat() / total.toFloat()
            p.color = s.first
            val draw = if (slices.size > 1) Math.max(sweep - 2f, 0.5f) else sweep
            canvas.drawArc(rect, start, draw, false, p)
            start += sweep
        }
    }
}
