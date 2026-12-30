package com.dsh.dailygoals

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * 圆角进度条（better-motion：320ms cubic-bezier(0.2, 0, 0, 1) 无回弹缓出，遵守系统减弱动效开关）。
 * 超额（ratio > 1）自动切换鎏金色并在末端点亮微光点。
 */
class BarView(context: Context) : View(context) {

    private var shown = 0f
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    var trackColor: Int = Ui.LIGHT.track
        set(v) { field = v; invalidate() }

    var fillColor: Int = Ui.LIGHT.accent
        set(v) { field = v; invalidate() }

    var overColor: Int = Ui.LIGHT.gold
        set(v) { field = v; invalidate() }

    var thicknessDp: Float = 8f
        set(v) { field = v; requestLayout() }

    var animate: Boolean = true

    var ratio: Float = 0f
        set(v) {
            val target = v.coerceAtLeast(0f)
            val prev = field
            field = target
            if (!animate || Ui.reducedMotion(context) || !isAttachedToWindow) {
                shown = target
                invalidate()
            } else if (prev != target) {
                glideTo(target)
            }
        }

    private fun glideTo(target: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(shown, target).apply {
            duration = 320L
            interpolator = Ui.EASE_OUT
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animate && !Ui.reducedMotion(context) && ratio > 0f && shown == 0f) {
            glideTo(ratio)
        } else {
            shown = ratio
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = Ui.dp(context, thicknessDp).coerceAtLeast(Ui.dp(context, 4f))
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f

        paint.color = trackColor
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)

        val clamped = shown.coerceIn(0f, 1f)
        if (clamped > 0f) {
            val fw = (w * clamped).coerceAtLeast(h.coerceAtMost(w))
            paint.color = if (shown > 1.001f) overColor else fillColor
            rect.set(0f, 0f, fw, h)
            canvas.drawRoundRect(rect, r, r, paint)
            // 超额时在进度条右端绘一颗柔和光泽高亮点
            if (shown > 1.001f && fw > h * 1.4f) {
                paint.color = 0x66FFFFFF
                canvas.drawCircle(fw - r, r, (r * 0.42f).coerceAtLeast(1.5f), paint)
            }
        }
    }
}

/**
 * 高 DPI 抗锯齿圆形进度环：用于首页总览进度环与专注计时器大表盘。
 * 遵循 better-motion 缓出曲线与 better-typography 等宽数字。
 */
class RingProgressView(context: Context) : View(context) {

    private var shown = 0f
    private var anim: ValueAnimator? = null
    private val arcRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val mainTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }

    var trackColor: Int = Ui.LIGHT.track
        set(v) { field = v; invalidate() }

    var fillColor: Int = Ui.LIGHT.accent
        set(v) { field = v; invalidate() }

    var overColor: Int = Ui.LIGHT.gold
        set(v) { field = v; invalidate() }

    var strokeWidthDp: Float = 9f
        set(v) { field = v; invalidate() }

    var centerText: String = ""
        set(v) { field = v; invalidate() }

    var centerSubText: String = ""
        set(v) { field = v; invalidate() }

    var centerTextColor: Int = Ui.LIGHT.ink
        set(v) { field = v; invalidate() }

    var centerSubColor: Int = Ui.LIGHT.muted
        set(v) { field = v; invalidate() }

    var centerTextSizeSp: Float = 20f
        set(v) { field = v; invalidate() }

    var centerSubSizeSp: Float = 11.5f
        set(v) { field = v; invalidate() }

    var animate: Boolean = true

    var ratio: Float = 0f
        set(v) {
            val target = v.coerceAtLeast(0f)
            val prev = field
            field = target
            if (!animate || Ui.reducedMotion(context) || !isAttachedToWindow) {
                shown = target
                invalidate()
            } else if (prev != target) {
                glideTo(target)
            }
        }

    private fun glideTo(target: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(shown, target).apply {
            duration = 360L
            interpolator = Ui.EASE_OUT
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animate && !Ui.reducedMotion(context) && ratio > 0f && shown == 0f) {
            glideTo(ratio)
        } else {
            shown = ratio
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val side = minOf(width, height).toFloat()
        if (side <= 0f) return
        val sw = Ui.dpF(context, strokeWidthDp)
        val pad = sw / 2f + Ui.dpF(context, 2f)
        val left = (width - side) / 2f + pad
        val top = (height - side) / 2f + pad
        arcRect.set(left, top, left + side - pad * 2f, top + side - pad * 2f)

        trackPaint.strokeWidth = sw
        trackPaint.color = trackColor
        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        val sweep = (shown.coerceIn(0f, 1f) * 360f)
        if (sweep > 0.5f) {
            fillPaint.strokeWidth = sw
            fillPaint.color = if (shown > 1.001f) overColor else fillColor
            canvas.drawArc(arcRect, -90f, sweep, false, fillPaint)
        }

        val cx = width / 2f
        val cy = height / 2f
        val scaledDensity = context.resources.displayMetrics.scaledDensity
        if (centerText.isNotEmpty()) {
            mainTextPaint.color = centerTextColor
            mainTextPaint.textSize = centerTextSizeSp * scaledDensity
            val fm = mainTextPaint.fontMetrics
            val mainH = fm.descent - fm.ascent
            if (centerSubText.isNotEmpty()) {
                subTextPaint.color = centerSubColor
                subTextPaint.textSize = centerSubSizeSp * scaledDensity
                val sfm = subTextPaint.fontMetrics
                val subH = sfm.descent - sfm.ascent
                val gap = Ui.dpF(context, 2f)
                val totalH = mainH + gap + subH
                val mainBase = cy - totalH / 2f - fm.ascent
                val subBase = mainBase + fm.descent + gap - sfm.ascent
                canvas.drawText(centerText, cx, mainBase, mainTextPaint)
                canvas.drawText(centerSubText, cx, subBase, subTextPaint)
            } else {
                val base = cy - (fm.ascent + fm.descent) / 2f
                canvas.drawText(centerText, cx, base, mainTextPaint)
            }
        }
    }
}
