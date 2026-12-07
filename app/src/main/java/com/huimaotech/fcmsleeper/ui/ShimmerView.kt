package com.huimaotech.fcmsleeper.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.google.android.material.color.MaterialColors
import com.huimaotech.fcmsleeper.R

class ShimmerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = -1f
    private val animator = ValueAnimator.ofFloat(-1f, 1f).apply {
        duration = 1250L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { progress = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!animator.isStarted) animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val base = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceVariant)
        val shine = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
        val travel = width * 2f
        val center = progress * travel
        paint.shader = LinearGradient(
            center - width, 0f, center + width, 0f,
            intArrayOf(base, blend(base, shine, .22f), base),
            floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, paint)
    }

    private fun blend(a: Int, b: Int, amount: Float): Int = android.graphics.Color.rgb(
        (android.graphics.Color.red(a) * (1 - amount) + android.graphics.Color.red(b) * amount).toInt(),
        (android.graphics.Color.green(a) * (1 - amount) + android.graphics.Color.green(b) * amount).toInt(),
        (android.graphics.Color.blue(a) * (1 - amount) + android.graphics.Color.blue(b) * amount).toInt()
    )
}
