package teleprompter.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import teleprompter.Script
import kotlin.math.abs
import kotlin.math.exp

/** Draws the script over the camera and glides so the current line stays near the top, by the lens. */
class PromptView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    var onWordTapped: (Int) -> Unit = {}

    var script = Script("")
        set(value) { field = value; rebuild() }

    var textSp = 30f
        set(value) { field = value.coerceIn(16f, 64f); rebuild() }

    var shade = 90
        set(value) { field = value; invalidate() }

    var word = 0
        set(value) { field = value; restyle(); invalidate() }

    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(6f, 0f, 1f, Color.BLACK)
    }
    private val said = ForegroundColorSpan(Color.argb(120, 255, 255, 255))
    private val next = ForegroundColorSpan(Color.rgb(255, 213, 79))
    private var text = SpannableString("")
    private var layout: Layout? = null
    private var offset = 0f
    private var lastFrame = 0L
    private val pad = 16 * resources.displayMetrics.density

    private fun rebuild() {
        val w = (width - 2 * pad).toInt()
        if (w <= 0) return
        paint.textSize = textSp * resources.displayMetrics.scaledDensity
        text = SpannableString(script.text)
        restyle()
        layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, w).setLineSpacing(0f, 1.15f).build()
        offset = target()
        invalidate()
    }

    /** Only colors change, so the layout stays valid. */
    private fun restyle() {
        text.removeSpan(said)
        text.removeSpan(next)
        val current = script.words.getOrNull(word)
        val start = current?.start ?: text.length
        // Until the first layout there is no text to color; rebuild() calls this again.
        if (text.length != script.text.length) return
        text.setSpan(said, 0, start, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (current != null) text.setSpan(next, start, current.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun target(): Float {
        val l = layout ?: return 0f
        val at = script.words.getOrNull(word)?.start ?: script.text.length
        val line = l.getLineForOffset(at)
        // One finished line stays visible above the current one.
        return l.getLineTop(maxOf(0, line - 1)).toFloat()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = rebuild()

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.argb(shade, 0, 0, 0))
        val l = layout ?: return
        val now = System.nanoTime()
        val dt = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
        lastFrame = now
        val goal = target()
        offset += (goal - offset) * (1 - exp(-dt * 5f))
        if (abs(goal - offset) < 0.5f) offset = goal else postInvalidateOnAnimation()
        canvas.save()
        canvas.clipRect(0, 0, width, height)
        canvas.translate(pad, pad / 2 - offset)
        l.draw(canvas)
        canvas.restore()
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val l = layout ?: return false
            val line = l.getLineForVertical((e.y - pad / 2 + offset).toInt())
            val at = l.getOffsetForHorizontal(line, e.x - pad)
            val tapped = script.words.indexOfFirst { it.end > at }
            if (tapped >= 0) onWordTapped(tapped)
            return true
        }
    })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = gestures.onTouchEvent(event)
}
