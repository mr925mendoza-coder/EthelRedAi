package com.aztlan.antigravity.data.bridge

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * A spring-back stick pad: touch drags the knob, release returns to
 * centre (release = hover — the safe shape for a bridge console).
 * Reports (x, y) in stick percent, y UP positive.
 */
class StickPad @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var onStick: (x: Int, y: Int) -> Unit = { _, _ -> }

    private var kx = 0f
    private var ky = 0f

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; style = Paint.Style.STROKE; strokeWidth = 4f }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(200, 60, 60); style = Paint.Style.FILL }

    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) / 2f - 8f
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, r, bg)
        canvas.drawCircle(cx, cy, r, ring)
        canvas.drawCircle(cx + kx * r, cy + ky * r, r * 0.28f, knob)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val r = minOf(width, height) / 2f - 8f
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                var dx = (event.x - width / 2f) / r
                var dy = (event.y - height / 2f) / r
                val len = kotlin.math.hypot(dx, dy)
                if (len > 1f) { dx /= len; dy /= len }
                kx = dx; ky = dy
                onStick((dx * 100).toInt(), (-dy * 100).toInt())
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                kx = 0f; ky = 0f
                onStick(0, 0)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
