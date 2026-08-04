package com.sleepguard.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** 锁定期间的离线呼吸引导动画。 */
class MindfulnessView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Star(val x: Float, val y: Float, val radius: Float, val phase: Float)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stars = List(90) {
        Star(Random.nextFloat(), Random.nextFloat(), 0.8f + Random.nextFloat() * 2.2f, Random.nextFloat())
    }
    private var startedAt = System.currentTimeMillis()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startedAt = System.currentTimeMillis()
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.currentTimeMillis()
        val elapsed = (now - startedAt) / 1000f

        canvas.drawColor(Color.rgb(4, 8, 24))
        drawStars(canvas, elapsed)
        drawBreath(canvas, elapsed)
        postInvalidateOnAnimation()
    }

    private fun drawStars(canvas: Canvas, elapsed: Float) {
        stars.forEach { star ->
            val twinkle = 0.45f + 0.55f * ((sin((elapsed * 0.65f + star.phase) * 2f * PI).toFloat() + 1f) / 2f)
            paint.color = Color.argb((70 + twinkle * 150).toInt(), 220, 232, 255)
            canvas.drawCircle(star.x * width, star.y * height, star.radius, paint)
        }
    }

    private fun drawBreath(canvas: Canvas, elapsed: Float) {
        // 4秒吸气、2秒静心、6秒吐气、2秒放松。
        val cycle = elapsed % 14f
        val expansion = when {
            cycle < 4f -> smooth(cycle / 4f)
            cycle < 6f -> 1f
            cycle < 12f -> 1f - smooth((cycle - 6f) / 6f)
            else -> 0f
        }
        val base = min(width, height) * 0.13f
        val radius = base * (0.72f + expansion * 0.78f)
        val cx = width / 2f
        val cy = height * 0.46f

        paint.shader = RadialGradient(
            cx,
            cy,
            radius * 1.35f,
            intArrayOf(Color.argb(210, 129, 140, 248), Color.argb(90, 52, 211, 153), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius * 1.35f, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.argb(150, 241, 245, 249)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.style = Paint.Style.FILL

        val inner = radius * 0.54f
        paint.color = Color.argb(95, 255, 255, 255)
        repeat(6) { index ->
            val angle = index * PI / 3.0
            canvas.drawCircle(
                cx + cos(angle).toFloat() * inner * 0.52f,
                cy + sin(angle).toFloat() * inner * 0.52f,
                inner * 0.55f,
                paint
            )
        }
    }

    fun phaseText(): String {
        val cycle = ((System.currentTimeMillis() - startedAt) / 1000f) % 14f
        return when {
            cycle < 4f -> "吸气"
            cycle < 6f -> "静心"
            cycle < 12f -> "吐气"
            else -> "放松"
        }
    }

    private fun smooth(value: Float): Float = value * value * (3f - 2f * value)
}
