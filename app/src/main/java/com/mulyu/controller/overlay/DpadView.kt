package com.mulyu.controller.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import com.mulyu.controller.core.pad.DpadDirection
import kotlin.math.abs

/** Eight-way touch D-pad that reports a single hat-switch direction. */
class DpadView(context: Context) : View(context) {
    var onDirectionChanged: ((DpadDirection) -> Unit)? = null
    private val idle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x45FFFFFF; style = Paint.Style.FILL }
    private val active = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB0FFFFFF.toInt(); style = Paint.Style.FILL }
    private var direction = DpadDirection.NONE

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val arm = minOf(width, height) * 0.32f
        val thickness = minOf(width, height) * 0.28f
        canvas.drawRoundRect(cx - thickness / 2, cy - arm, cx + thickness / 2, cy + arm, thickness * .18f, thickness * .18f, paintFor(verticalActive()))
        canvas.drawRoundRect(cx - arm, cy - thickness / 2, cx + arm, cy + thickness / 2, thickness * .18f, thickness * .18f, paintFor(horizontalActive()))
        canvas.drawCircle(cx, cy, thickness * .34f, if (direction == DpadDirection.NONE) idle else active)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val dx = event.x - width / 2f
                val dy = event.y - height / 2f
                val nx = dx / (width / 2f)
                val ny = dy / (height / 2f)
                val next = if (abs(nx) < .22f && abs(ny) < .22f) DpadDirection.NONE else {
                    val x = if (abs(nx) < .35f) 0 else if (nx < 0) -1 else 1
                    val y = if (abs(ny) < .35f) 0 else if (ny < 0) -1 else 1
                    when (x to y) {
                        0 to -1 -> DpadDirection.UP
                        0 to 1 -> DpadDirection.DOWN
                        -1 to 0 -> DpadDirection.LEFT
                        1 to 0 -> DpadDirection.RIGHT
                        -1 to -1 -> DpadDirection.UP_LEFT
                        1 to -1 -> DpadDirection.UP_RIGHT
                        -1 to 1 -> DpadDirection.DOWN_LEFT
                        1 to 1 -> DpadDirection.DOWN_RIGHT
                        else -> DpadDirection.NONE
                    }
                }
                setDirection(next)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setDirection(DpadDirection.NONE)
        }
        return true
    }

    private fun verticalActive() = direction in setOf(DpadDirection.UP, DpadDirection.DOWN, DpadDirection.UP_LEFT, DpadDirection.UP_RIGHT, DpadDirection.DOWN_LEFT, DpadDirection.DOWN_RIGHT)
    private fun horizontalActive() = direction in setOf(DpadDirection.LEFT, DpadDirection.RIGHT, DpadDirection.UP_LEFT, DpadDirection.UP_RIGHT, DpadDirection.DOWN_LEFT, DpadDirection.DOWN_RIGHT)
    private fun paintFor(activeAxis: Boolean) = if (activeAxis) active else idle
    private fun setDirection(value: DpadDirection) {
        if (direction == value) return
        direction = value
        invalidate()
        onDirectionChanged?.invoke(value)
    }
}
