package com.dsh.dailygoals

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * 统一笔宽矢量图标引擎（better-ui 规范：1.75dp 线宽、圆端圆折、光学居中、实心激活态）。
 * 零外部图标库依赖，随主题颜色实时着色。
 */
object Icons {

    enum class Kind {
        TODAY, STATS, SETTINGS,
        PLUS, CHECK, TIMER, DRAG, BELL, CALENDAR,
        CHEVRON_LEFT, CHEVRON_RIGHT, HELP, EDIT, TRASH,
        SUN, MOON, BACKUP, RESTORE, UNDO, ARROW_BACK, CLOSE, SORT, FLAME
    }

    fun drawable(
        context: Context,
        kind: Kind,
        color: Int,
        sizeDp: Float = 20f,
        filled: Boolean = false
    ): Drawable = VectorIconDrawable(context, kind, color, sizeDp, filled)

    private class VectorIconDrawable(
        context: Context,
        private val kind: Kind,
        color: Int,
        sizeDp: Float,
        private val filled: Boolean
    ) : Drawable() {

        private val sizePx = Ui.dp(context, sizeDp)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }

        override fun getIntrinsicWidth(): Int = sizePx
        override fun getIntrinsicHeight(): Int = sizePx

        override fun draw(canvas: Canvas) {
            val b = bounds
            val side = minOf(b.width(), b.height()).toFloat()
            if (side <= 0f) return

            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            val scale = side / 24f

            canvas.save()
            canvas.translate(cx - 12f * scale, cy - 12f * scale)
            canvas.scale(scale, scale)

            strokePaint.strokeWidth = 1.9f
            val sp = strokePaint
            val fp = fillPaint

            when (kind) {
                Kind.TODAY -> {
                    val r = RectF(4f, 4f, 20f, 20f)
                    if (filled) {
                        canvas.drawRoundRect(r, 5.5f, 5.5f, fp)
                        val cut = Paint(sp).apply {
                            color = if (isLightColor(fp.color)) 0xFF0C111B.toInt() else 0xFFFFFFFF.toInt()
                            strokeWidth = 2.2f
                        }
                        val p = Path().apply {
                            moveTo(8.2f, 12.2f)
                            lineTo(10.9f, 14.9f)
                            lineTo(16.0f, 9.4f)
                        }
                        canvas.drawPath(p, cut)
                    } else {
                        canvas.drawRoundRect(r, 5.5f, 5.5f, sp)
                        val p = Path().apply {
                            moveTo(8.5f, 12.2f)
                            lineTo(10.9f, 14.6f)
                            lineTo(15.6f, 9.6f)
                        }
                        canvas.drawPath(p, sp)
                    }
                }
                Kind.STATS -> {
                    val b1 = RectF(4.2f, 12.5f, 8.0f, 19.5f)
                    val b2 = RectF(10.1f, 5.2f, 13.9f, 19.5f)
                    val b3 = RectF(16.0f, 9.2f, 19.8f, 19.5f)
                    val paint = if (filled) fp else sp
                    canvas.drawRoundRect(b1, 1.8f, 1.8f, paint)
                    canvas.drawRoundRect(b2, 1.8f, 1.8f, paint)
                    canvas.drawRoundRect(b3, 1.8f, 1.8f, paint)
                }
                Kind.SETTINGS -> {
                    if (filled) {
                        canvas.drawCircle(12f, 12f, 7.6f, fp)
                        val cut = Paint(fp).apply {
                            color = if (isLightColor(fp.color)) 0xFF0C111B.toInt() else 0xFFFFFFFF.toInt()
                        }
                        canvas.drawCircle(12f, 12f, 3.0f, cut)
                        // 4 个外齿装饰
                        for (i in 0 until 8) {
                            canvas.save()
                            canvas.rotate(i * 45f, 12f, 12f)
                            canvas.drawRoundRect(RectF(10.7f, 2.2f, 13.3f, 5.4f), 1.1f, 1.1f, fp)
                            canvas.restore()
                        }
                    } else {
                        canvas.drawCircle(12f, 12f, 3.2f, sp)
                        canvas.drawCircle(12f, 12f, 7.2f, sp)
                        for (i in 0 until 6) {
                            canvas.save()
                            canvas.rotate(i * 60f, 12f, 12f)
                            canvas.drawLine(12f, 2.8f, 12f, 4.6f, sp)
                            canvas.restore()
                        }
                    }
                }
                Kind.PLUS -> {
                    sp.strokeWidth = 2.1f
                    canvas.drawLine(12f, 5.5f, 12f, 18.5f, sp)
                    canvas.drawLine(5.5f, 12f, 18.5f, 12f, sp)
                }
                Kind.CHECK -> {
                    sp.strokeWidth = 2.3f
                    val p = Path().apply {
                        moveTo(5.5f, 12.4f)
                        lineTo(10.0f, 16.9f)
                        lineTo(18.8f, 7.5f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.TIMER -> {
                    canvas.drawCircle(12f, 13.2f, 7.4f, sp)
                    canvas.drawLine(9.5f, 3.2f, 14.5f, 3.2f, sp)
                    canvas.drawLine(12f, 3.2f, 12f, 5.8f, sp)
                    if (filled) {
                        // 光学右移播放小三角
                        val p = Path().apply {
                            moveTo(10.4f, 10.1f)
                            lineTo(15.6f, 13.2f)
                            lineTo(10.4f, 16.3f)
                            close()
                        }
                        canvas.drawPath(p, fp)
                    } else {
                        canvas.drawLine(12f, 13.2f, 12f, 9.5f, sp)
                        canvas.drawLine(12f, 13.2f, 15.0f, 14.8f, sp)
                    }
                }
                Kind.DRAG -> {
                    val xs = floatArrayOf(9.2f, 14.8f)
                    val ys = floatArrayOf(6.8f, 12.0f, 17.2f)
                    for (x in xs) for (y in ys) {
                        canvas.drawCircle(x, y, 1.35f, fp)
                    }
                }
                Kind.BELL -> {
                    val p = Path().apply {
                        moveTo(6.5f, 15.5f)
                        lineTo(6.5f, 10.5f)
                        arcTo(RectF(6.5f, 5.0f, 17.5f, 16.0f), 180f, 180f, false)
                        lineTo(17.5f, 15.5f)
                        lineTo(19.2f, 17.5f)
                        lineTo(4.8f, 17.5f)
                        close()
                    }
                    canvas.drawPath(p, if (filled) fp else sp)
                    canvas.drawArc(RectF(9.8f, 17.5f, 14.2f, 20.8f), 0f, 180f, false, sp)
                }
                Kind.CALENDAR -> {
                    canvas.drawRoundRect(RectF(4f, 5.5f, 20f, 19.8f), 3.2f, 3.2f, sp)
                    canvas.drawLine(4f, 10.2f, 20f, 10.2f, sp)
                    canvas.drawLine(8.5f, 3.5f, 8.5f, 6.8f, sp)
                    canvas.drawLine(15.5f, 3.5f, 15.5f, 6.8f, sp)
                    canvas.drawCircle(9.0f, 14.5f, 1.1f, fp)
                    canvas.drawCircle(15.0f, 14.5f, 1.1f, fp)
                }
                Kind.CHEVRON_LEFT -> {
                    sp.strokeWidth = 2.1f
                    val p = Path().apply {
                        moveTo(14.5f, 6.5f)
                        lineTo(9.0f, 12.0f)
                        lineTo(14.5f, 17.5f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.CHEVRON_RIGHT -> {
                    sp.strokeWidth = 2.1f
                    val p = Path().apply {
                        moveTo(9.5f, 6.5f)
                        lineTo(15.0f, 12.0f)
                        lineTo(9.5f, 17.5f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.HELP -> {
                    val p = Path().apply {
                        moveTo(9.3f, 8.8f)
                        cubicTo(9.3f, 6.6f, 14.8f, 6.4f, 14.8f, 9.0f)
                        cubicTo(14.8f, 11.2f, 12.0f, 11.4f, 12.0f, 13.7f)
                    }
                    sp.strokeWidth = 2.1f
                    canvas.drawPath(p, sp)
                    canvas.drawCircle(12.0f, 17.2f, 1.2f, fp)
                }
                Kind.EDIT -> {
                    val p = Path().apply {
                        moveTo(5.0f, 19.0f)
                        lineTo(6.3f, 14.5f)
                        lineTo(15.6f, 5.2f)
                        lineTo(18.8f, 8.4f)
                        lineTo(9.5f, 17.7f)
                        close()
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.TRASH -> {
                    canvas.drawLine(4.8f, 7.0f, 19.2f, 7.0f, sp)
                    canvas.drawLine(9.2f, 4.3f, 14.8f, 4.3f, sp)
                    val p = Path().apply {
                        moveTo(6.8f, 7.0f)
                        lineTo(7.7f, 18.8f)
                        lineTo(16.3f, 18.8f)
                        lineTo(17.2f, 7.0f)
                    }
                    canvas.drawPath(p, sp)
                    canvas.drawLine(10.3f, 10.6f, 10.3f, 15.6f, sp)
                    canvas.drawLine(13.7f, 10.6f, 13.7f, 15.6f, sp)
                }
                Kind.SUN -> {
                    canvas.drawCircle(12f, 12f, 4.2f, if (filled) fp else sp)
                    for (i in 0 until 8) {
                        canvas.save()
                        canvas.rotate(i * 45f, 12f, 12f)
                        canvas.drawLine(12f, 3.0f, 12f, 5.0f, sp)
                        canvas.restore()
                    }
                }
                Kind.MOON -> {
                    val p = Path().apply {
                        moveTo(15.8f, 16.2f)
                        cubicTo(11.0f, 16.2f, 7.8f, 12.6f, 8.6f, 7.6f)
                        cubicTo(8.9f, 5.8f, 9.8f, 4.4f, 10.9f, 3.6f)
                        cubicTo(6.2f, 4.2f, 3.4f, 8.7f, 4.6f, 13.5f)
                        cubicTo(5.8f, 18.3f, 11.2f, 20.8f, 15.9f, 19.0f)
                        cubicTo(17.4f, 18.4f, 18.6f, 17.3f, 19.4f, 15.9f)
                        cubicTo(18.3f, 16.2f, 17.0f, 16.2f, 15.8f, 16.2f)
                        close()
                    }
                    canvas.drawPath(p, if (filled) fp else sp)
                }
                Kind.BACKUP -> {
                    val p = Path().apply {
                        moveTo(12f, 15.2f)
                        lineTo(12f, 4.5f)
                        moveTo(8.0f, 8.5f)
                        lineTo(12f, 4.5f)
                        lineTo(16.0f, 8.5f)
                        moveTo(5.0f, 15.2f)
                        lineTo(5.0f, 18.5f)
                        lineTo(19.0f, 18.5f)
                        lineTo(19.0f, 15.2f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.RESTORE -> {
                    val p = Path().apply {
                        moveTo(12f, 4.5f)
                        lineTo(12f, 14.8f)
                        moveTo(8.0f, 10.8f)
                        lineTo(12f, 14.8f)
                        lineTo(16.0f, 10.8f)
                        moveTo(5.0f, 15.2f)
                        lineTo(5.0f, 18.5f)
                        lineTo(19.0f, 18.5f)
                        lineTo(19.0f, 15.2f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.UNDO -> {
                    val p = Path().apply {
                        moveTo(8.5f, 8.5f)
                        lineTo(4.8f, 12.0f)
                        lineTo(8.5f, 15.5f)
                        moveTo(5.2f, 12.0f)
                        lineTo(14.0f, 12.0f)
                        arcTo(RectF(10.5f, 12.0f, 19.2f, 19.0f), -90f, 180f, false)
                        lineTo(11.5f, 19.0f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.ARROW_BACK -> {
                    sp.strokeWidth = 2.1f
                    val p = Path().apply {
                        moveTo(10.5f, 6.2f)
                        lineTo(4.8f, 12.0f)
                        lineTo(10.5f, 17.8f)
                        moveTo(5.5f, 12.0f)
                        lineTo(19.2f, 12.0f)
                    }
                    canvas.drawPath(p, sp)
                }
                Kind.CLOSE -> {
                    sp.strokeWidth = 2.1f
                    canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, sp)
                    canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, sp)
                }
                Kind.SORT -> {
                    sp.strokeWidth = 2.0f
                    canvas.drawLine(5.0f, 7.2f, 19.0f, 7.2f, sp)
                    canvas.drawLine(5.0f, 12.0f, 15.2f, 12.0f, sp)
                    canvas.drawLine(5.0f, 16.8f, 11.4f, 16.8f, sp)
                }
                Kind.FLAME -> {
                    val p = Path().apply {
                        moveTo(12.2f, 3.8f)
                        cubicTo(15.6f, 7.4f, 18.0f, 10.6f, 18.0f, 14.0f)
                        cubicTo(18.0f, 17.4f, 15.3f, 20.0f, 12.0f, 20.0f)
                        cubicTo(8.7f, 20.0f, 6.0f, 17.4f, 6.0f, 14.0f)
                        cubicTo(6.0f, 11.4f, 7.6f, 9.2f, 9.2f, 7.5f)
                        cubicTo(9.1f, 9.4f, 10.0f, 10.5f, 10.9f, 10.5f)
                        cubicTo(10.5f, 8.2f, 11.2f, 5.6f, 12.2f, 3.8f)
                        close()
                    }
                    canvas.drawPath(p, if (filled) fp else sp)
                }
            }

            canvas.restore()
        }

        private fun isLightColor(c: Int): Boolean {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            return (0.299 * r + 0.587 * g + 0.114 * b) > 165
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
            fillPaint.alpha = alpha
        }

        override fun setColorFilter(cf: ColorFilter?) {
            strokePaint.colorFilter = cf
            fillPaint.colorFilter = cf
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
