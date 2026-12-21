package com.mulyu.controller.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** Vertical analog trigger: drag upward to pull, release to reset. */
class TriggerView(context: Context, private val label: String) : View(context) {
    var onValueChanged: ((Float) -> Unit)? = null
    private var value = 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x45FFFFFF; style = Paint.Style.FILL }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xA0FFFFFF.toInt(); style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 24f
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val left = width * .28f
        val right = width - left
        val top = height * .12f
        val bottom = height * .88f
        canvas.drawRoundRect(left, top, right, bottom, width * .2f, width * .2f, track)
        val thumbY = bottom - (bottom - top) * value
        canvas.drawRoundRect(left, thumbY, right, bottom, width * .2f, width * .2f, fill)
        canvas.drawText(label, cx, height - 3f, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val next = (1f - (event.y / height)).coerceIn(0f, 1f)
                if (next != value) {
                    value = next
                    invalidate()
                    onValueChanged?.invoke(value)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                value = 0f
                invalidate()
                onValueChanged?.invoke(0f)
            }
        }
        return true
    }
}
