package dev.maestro.demo
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class TrailCanvasView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    data class Stroke(val path: Path, val color: Int)
    private val strokes = mutableListOf<Stroke>()
    private var current: Path? = null
    private var startX = 0f; private var startY = 0f
    private val paint = Paint().apply { strokeWidth = 10f; style = Paint.Style.STROKE; isAntiAlias = true }
    var onStroke: ((dirColor: Int, dir: String) -> Unit)? = null

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { current = Path().apply { moveTo(e.x, e.y) }; startX = e.x; startY = e.y }
            MotionEvent.ACTION_MOVE -> current?.lineTo(e.x, e.y)
            MotionEvent.ACTION_UP -> {
                val dx = e.x - startX; val dy = e.y - startY
                val dir = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) (if (dx > 0) "RIGHT" else "LEFT") else (if (dy > 0) "DOWN" else "UP")
                val color = when (dir) { "UP" -> Color.GREEN; "DOWN" -> Color.BLUE; "LEFT" -> Color.rgb(255,140,0); else -> Color.MAGENTA }
                current?.let { strokes += Stroke(it, color) }
                current = null; invalidate(); onStroke?.invoke(color, dir)
            }
        }
        invalidate(); return true
    }
    override fun onDraw(canvas: Canvas) {
        strokes.forEach { paint.color = it.color; canvas.drawPath(it.path, paint) }
        current?.let { paint.color = Color.GRAY; canvas.drawPath(it, paint) }
    }
    fun clear() { strokes.clear(); current = null; invalidate() }
}
