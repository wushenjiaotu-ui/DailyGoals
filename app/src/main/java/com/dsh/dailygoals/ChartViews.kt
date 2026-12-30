package com.dsh.dailygoals

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate

/**
 * 12 周（84+ 天）GitHub 风格打卡热力图。
 * 纵轴周一至周日，横轴按周推进，5 级翡翠色阶 + 超额日鎏金描边 + 触摸点选查看详情。
 */
class HeatmapView(context: Context) : View(context) {

    var onDaySelected: ((DayPoint) -> Unit)? = null

    private var points: List<DayPoint> = emptyList()
    private var palette: Ui.Palette = Ui.LIGHT
    private var selectedDate: LocalDate? = null

    private var gridLeft = 0f
    private var gridTop = 0f
    private var cellSize = 0f
    private var cellGap = 0f
    private var numWeeks = 12
    private val cells = ArrayList<CellRect>()

    private data class CellRect(val rect: RectF, val point: DayPoint)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        fontFeatureSettings = "tnum"
    }

    fun setData(data: List<DayPoint>, p: Ui.Palette) {
        points = data
        palette = p
        if (selectedDate == null && data.isNotEmpty()) {
            selectedDate = data.last().date
        }
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val weeks = computeWeeks()
        numWeeks = weeks.coerceAtLeast(1)

        val leftMargin = Ui.dpF(context, 22f)
        val topMargin = Ui.dpF(context, 20f)
        val rightPad = Ui.dpF(context, 2f)
        val bottomPad = Ui.dpF(context, 4f)
        val gap = Ui.dpF(context, 4f)

        val availW = (w - leftMargin - rightPad).coerceAtLeast(Ui.dpF(context, 120f))
        val cSize = ((availW - gap * (numWeeks - 1)) / numWeeks).coerceIn(Ui.dpF(context, 10f), Ui.dpF(context, 24f))
        val h = (topMargin + 7f * cSize + 6f * gap + bottomPad).toInt()
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    private fun computeWeeks(): Int {
        if (points.isEmpty()) return 12
        val first = points.first().date
        val last = points.last().date
        val firstDow = first.dayOfWeek.value - 1
        val totalSlots = firstDow + java.time.temporal.ChronoUnit.DAYS.between(first, last).toInt() + 1
        return ((totalSlots + 6) / 7).coerceAtLeast(1)
    }

    override fun onDraw(canvas: Canvas) {
        cells.clear()
        if (points.isEmpty()) return

        val p = palette
        val sp = context.resources.displayMetrics.scaledDensity
        val leftMargin = Ui.dpF(context, 22f)
        val topMargin = Ui.dpF(context, 20f)
        val rightPad = Ui.dpF(context, 2f)
        cellGap = Ui.dpF(context, 4f)

        val availW = (width - leftMargin - rightPad).coerceAtLeast(1f)
        cellSize = ((availW - cellGap * (numWeeks - 1)) / numWeeks).coerceIn(Ui.dpF(context, 10f), Ui.dpF(context, 24f))
        gridLeft = leftMargin
        gridTop = topMargin

        // 左侧星期标签（一 / 三 / 五）
        labelPaint.color = p.mutedSoft
        labelPaint.textSize = 10.5f * sp
        labelPaint.textAlign = Paint.Align.LEFT
        val dayLabels = mapOf(0 to "一", 2 to "三", 4 to "五")
        for ((row, txt) in dayLabels) {
            val cy = gridTop + row * (cellSize + cellGap) + cellSize / 2f
            val fm = labelPaint.fontMetrics
            canvas.drawText(txt, 0f, cy - (fm.ascent + fm.descent) / 2f, labelPaint)
        }

        val firstDate = points.first().date
        val firstDow = firstDate.dayOfWeek.value - 1
        val radius = (cellSize * 0.28f).coerceAtLeast(Ui.dpF(context, 3f))

        var lastMonth = -1
        var lastMonthX = -999f

        for (pt in points) {
            val offset = firstDow + java.time.temporal.ChronoUnit.DAYS.between(firstDate, pt.date).toInt()
            val col = offset / 7
            val row = offset % 7
            val x = gridLeft + col * (cellSize + cellGap)
            val y = gridTop + row * (cellSize + cellGap)

            // 月份标题：在新月首次出现且与上个月标间距充足时绘制
            val m = pt.date.monthValue
            if (m != lastMonth && (x - lastMonthX) >= Ui.dpF(context, 28f)) {
                labelPaint.color = p.muted
                labelPaint.textSize = 10.5f * sp
                canvas.drawText("${m}月", x, Ui.dpF(context, 12f), labelPaint)
                lastMonth = m
                lastMonthX = x
            }

            val rect = RectF(x, y, x + cellSize, y + cellSize)
            cells.add(CellRect(rect, pt))

            fillPaint.color = levelColor(pt, p)
            canvas.drawRoundRect(rect, radius, radius, fillPaint)

            if (pt.overAchieved) {
                strokePaint.color = p.gold
                strokePaint.strokeWidth = Ui.dpF(context, 1.5f)
                val inset = strokePaint.strokeWidth / 2f
                canvas.drawRoundRect(
                    RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset),
                    radius, radius, strokePaint
                )
            }

            if (pt.date == selectedDate) {
                strokePaint.color = p.ink
                strokePaint.strokeWidth = Ui.dpF(context, 1.8f)
                val out = Ui.dpF(context, 1.2f)
                canvas.drawRoundRect(
                    RectF(rect.left - out, rect.top - out, rect.right + out, rect.bottom + out),
                    radius + out * 0.5f, radius + out * 0.5f, strokePaint
                )
            }
        }
    }

    private fun levelColor(pt: DayPoint, p: Ui.Palette): Int {
        if (!pt.hasValidRecord || pt.value <= 0.001) return p.heat0
        return when {
            pt.value >= 1.0 -> p.heat4
            pt.value >= 0.7 -> p.heat3
            pt.value >= 0.35 -> p.heat2
            else -> p.heat1
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val hitPad = Ui.dpF(context, 3f)
            val x = event.x
            val y = event.y
            val hit = cells.firstOrNull { c ->
                x >= c.rect.left - hitPad && x <= c.rect.right + hitPad &&
                    y >= c.rect.top - hitPad && y <= c.rect.bottom + hitPad
            }
            if (hit != null) {
                selectedDate = hit.point.date
                Ui.hapticTick(this)
                invalidate()
                onDaySelected?.invoke(hit.point)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

/**
 * 7 天 / 30 天趋势柱状图：
 * 圆顶柱体 + 横向平均参考虚线 + 超额鎏金星点 + 触摸选中日期详情。
 */
class TrendChartView(context: Context) : View(context) {

    var onDaySelected: ((DayPoint) -> Unit)? = null

    private var points: List<DayPoint> = emptyList()
    private var avgValue: Double = 0.0
    private var palette: Ui.Palette = Ui.LIGHT
    private var selectedIndex: Int = -1

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val slotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        fontFeatureSettings = "tnum"
        textAlign = Paint.Align.CENTER
    }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        fontFeatureSettings = "tnum"
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    private val barRects = ArrayList<RectF>()

    fun setData(data: List<DayPoint>, avg: Double, p: Ui.Palette) {
        points = data
        avgValue = avg.coerceIn(0.0, 1.0)
        palette = p
        selectedIndex = data.indexOfLast { it.hasValidRecord }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = Ui.dp(context, 146f)
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        barRects.clear()
        if (points.isEmpty()) return

        val p = palette
        val sp = context.resources.displayMetrics.scaledDensity
        val topPad = Ui.dpF(context, 18f)
        val bottomPad = Ui.dpF(context, 24f)
        val sidePad = Ui.dpF(context, 4f)
        val chartH = (height - topPad - bottomPad).coerceAtLeast(Ui.dpF(context, 60f))
        val chartW = (width - sidePad * 2f).coerceAtLeast(1f)
        val n = points.size

        // 背景 50% 与 100% 极淡参考线
        dashPaint.color = p.divider
        dashPaint.strokeWidth = Ui.dpF(context, 1f)
        dashPaint.pathEffect = null
        canvas.drawLine(sidePad, topPad + chartH, width - sidePad, topPad + chartH, dashPaint)
        canvas.drawLine(sidePad, topPad, width - sidePad, topPad, dashPaint)

        val step = chartW / n
        val barW = if (n <= 10) (step * 0.48f).coerceAtMost(Ui.dpF(context, 26f))
        else (step * 0.62f).coerceAtLeast(Ui.dpF(context, 4f))
        val corner = (barW / 2f).coerceAtMost(Ui.dpF(context, 7f))

        for (i in 0 until n) {
            val pt = points[i]
            val cx = sidePad + step * i + step / 2f
            val left = cx - barW / 2f
            val right = cx + barW / 2f
            val fullSlot = RectF(left, topPad, right, topPad + chartH)
            barRects.add(fullSlot)

            // 底槽
            slotPaint.color = if (i == selectedIndex) p.mutedBg else p.track
            slotPaint.alpha = if (i == selectedIndex) 255 else 115
            canvas.drawRoundRect(fullSlot, corner, corner, slotPaint)

            if (pt.hasValidRecord && pt.value > 0.001) {
                val frac = pt.value.coerceIn(0.0, 1.0).toFloat()
                val bh = (chartH * frac).coerceAtLeast(barW.coerceAtMost(chartH))
                val barRect = RectF(left, topPad + chartH - bh, right, topPad + chartH)
                barPaint.color = when {
                    pt.value >= 1.0 -> p.ok
                    pt.value >= 0.5 -> p.accent
                    else -> p.danger
                }
                barPaint.alpha = if (selectedIndex >= 0 && selectedIndex != i) 190 else 255
                canvas.drawRoundRect(barRect, corner, corner, barPaint)
                barPaint.alpha = 255

                // 超额金色星点
                if (pt.overAchieved) {
                    barPaint.color = p.gold
                    canvas.drawCircle(cx, (barRect.top - Ui.dpF(context, 5.5f)).coerceAtLeast(Ui.dpF(context, 4f)), Ui.dpF(context, 2.8f), barPaint)
                }
            }

            // 底部日期轴标签
            val showLabel = if (n <= 10) true
            else (i == 0 || i == n - 1 || i % 6 == 0 && (n - 1 - i) >= 3)
            if (showLabel) {
                axisPaint.textSize = 10.5f * sp
                axisPaint.color = if (i == selectedIndex) p.ink else p.mutedSoft
                axisPaint.typeface = if (i == selectedIndex) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val label = "${pt.date.monthValue}/${pt.date.dayOfMonth}"
                canvas.drawText(label, cx, height - Ui.dpF(context, 6f), axisPaint)
            }
        }

        // 平均参考虚线
        if (avgValue > 0.001) {
            val ay = topPad + chartH * (1f - avgValue.toFloat())
            dashPaint.color = p.gold
            dashPaint.strokeWidth = Ui.dpF(context, 1.4f)
            dashPaint.pathEffect = DashPathEffect(floatArrayOf(Ui.dpF(context, 5f), Ui.dpF(context, 4f)), 0f)
            canvas.drawLine(sidePad, ay, width - sidePad, ay, dashPaint)
            dashPaint.pathEffect = null

            badgePaint.color = p.gold
            badgePaint.textSize = 10.5f * sp
            val textY = (ay - Ui.dpF(context, 4f)).coerceAtLeast(Ui.dpF(context, 12f))
            canvas.drawText("均 ${(avgValue * 100).toInt()}%", width - sidePad, textY, badgePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) return true
        if (event.actionMasked == MotionEvent.ACTION_UP && points.isNotEmpty()) {
            val sidePad = Ui.dpF(context, 4f)
            val chartW = (width - sidePad * 2f).coerceAtLeast(1f)
            val idx = (((event.x - sidePad) / chartW) * points.size).toInt().coerceIn(0, points.lastIndex)
            selectedIndex = idx
            Ui.hapticTick(this)
            invalidate()
            onDaySelected?.invoke(points[idx])
            return true
        }
        return super.onTouchEvent(event)
    }
}
