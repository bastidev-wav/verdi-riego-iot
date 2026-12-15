package cl.bastidev.verdi.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import cl.bastidev.verdi.R

class HumidityChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var values: List<Float?> = emptyList()
    private var threshold = 35f

    private val density = resources.displayMetrics.density
    private val barOk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.verdi_blue) }
    private val barLow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFCC80.toInt() }
    private val axis = Paint().apply { color = 0xFFBBBBBB.toInt(); strokeWidth = density }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.verdi_amber)
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        pathEffect = DashPathEffect(floatArrayOf(10 * density, 6 * density), 0f)
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.verdi_amber_dark)
        textSize = 10 * density
        textAlign = Paint.Align.RIGHT
    }

    fun setData(values: List<Float?>, threshold: Float) {
        this.values = values
        this.threshold = threshold
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val bottom = h - density
        canvas.drawLine(0f, bottom, w, bottom, axis)

        if (values.isNotEmpty()) {
            val slot = w / values.size
            val gap = 4 * density
            values.forEachIndexed { i, v ->
                if (v != null) {
                    val top = bottom - (v.coerceIn(0f, 100f) / 100f) * (h - 2 * density)
                    val paint = if (v >= threshold) barOk else barLow
                    canvas.drawRoundRect(i * slot + gap / 2, top, (i + 1) * slot - gap / 2, bottom, 3 * density, 3 * density, paint)
                }
            }
        }

        val y = bottom - (threshold.coerceIn(0f, 100f) / 100f) * (h - 2 * density)
        val path = Path().apply { moveTo(0f, y); lineTo(w, y) }
        canvas.drawPath(path, line)
        canvas.drawText("umbral ${threshold.toInt()}%", w - 4 * density, y - 4 * density, label)
    }
}
