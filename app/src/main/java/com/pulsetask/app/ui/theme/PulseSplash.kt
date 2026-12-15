// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.ui.theme

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.view.ViewGroup
import com.pulsetask.app.R
import kotlin.math.min

internal fun Activity.preparePulseSplash() {
    if (Build.VERSION.SDK_INT < 31 || !ValueAnimator.areAnimatorsEnabled()) return
    splashScreen.setOnExitAnimationListener { splash ->
        val host = window.decorView as ViewGroup
        val artwork = PulseSplashView(this)
        host.addView(artwork, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        splash.remove()
        artwork.animate().alpha(0f).setDuration(320).withEndAction {
            host.removeView(artwork)
        }.start()
    }
}

private class PulseSplashView(context: Context) : View(context) {
    private val navy = 0xff101c30.toInt()
    private val gold = 0xffd8bd83.toInt()
    private val logo = requireNotNull(context.getDrawable(R.drawable.ic_app_logo)).mutate()
    private val pulse = context.getString(R.string.brand_pulse)
    private val task = context.getString(R.string.brand_task)
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x426482aa }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = gold
        strokeWidth = 1.3f * resources.displayMetrics.density
        style = Paint.Style.STROKE
    }
    private val wordmark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val upper = Path()
    private val upperEdge = Path()
    private val lower = Path()
    private val lowerEdge = Path()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val width = w.toFloat()
        val height = h.toFloat()
        backgroundPaint.shader = LinearGradient(
            0f, 0f, width, height,
            intArrayOf(0xff243b56.toInt(), navy, 0xff080f1c.toInt()), null, Shader.TileMode.CLAMP
        )
        upperEdge.rewind()
        upperEdge.moveTo(-0.1f * width, 0.30f * height)
        upperEdge.cubicTo(0.23f * width, 0.25f * height, 0.36f * width, 0.05f * height, 0.82f * width, -0.02f * height)
        upper.set(upperEdge)
        upper.lineTo(0f, 0f)
        upper.close()

        lowerEdge.rewind()
        lowerEdge.moveTo(0f, 0.98f * height)
        lowerEdge.cubicTo(0.36f * width, 0.79f * height, 0.57f * width, 0.99f * height, 1.04f * width, 0.73f * height)
        lower.set(lowerEdge)
        lower.lineTo(width, height)
        lower.lineTo(0f, height)
        lower.close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)
        canvas.drawPath(upper, ribbon)
        canvas.drawPath(lower, ribbon)
        canvas.drawPath(upperEdge, edge)
        canvas.drawPath(lowerEdge, edge)
        val scale = min(width, height).toFloat()
        val center = width * 0.5f
        val logoSize = scale * 0.42f
        val top = height * 0.44f - logoSize * 0.5f
        logo.setBounds((center - logoSize / 2).toInt(), top.toInt(),
            (center + logoSize / 2).toInt(), (top + logoSize).toInt())
        logo.draw(canvas)
        wordmark.textSize = scale * 0.095f
        val pulseWidth = wordmark.measureText(pulse)
        val start = center - (pulseWidth + wordmark.measureText(task)) / 2
        val baseline = top + logoSize + wordmark.textSize * 0.74f
        wordmark.color = Color.WHITE
        canvas.drawText(pulse, start, baseline, wordmark)
        wordmark.color = gold
        canvas.drawText(task, start + pulseWidth, baseline, wordmark)
    }
}
