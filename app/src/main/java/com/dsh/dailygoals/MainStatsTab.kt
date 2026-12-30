package com.dsh.dailygoals

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 主界面「统计」标签页渲染器：
 * - 7天 / 30天 / 长期 分段切换
 * - 7/30天双口径总览（有记录日均 + 自然周期均分），彻底消除旧版分母歧义
 * - 交互式趋势柱状图（TrendChartView）与 12 周打卡热力图（HeatmapView），支持点击日期跳转时光机
 * - 长期总览与各目标明细严格过滤 enabled && longTermGoal > 0
 */
object MainStatsTab {

    const val PERIOD_7 = 0
    const val PERIOD_30 = 1
    const val PERIOD_LONG = 2

    interface Callbacks {
        fun onSelectPeriod(period: Int)
        fun onJumpToDate(date: LocalDate)
        fun onOpenDetail(task: Task)
    }

    fun render(
        activity: Activity,
        parent: LinearLayout,
        p: Ui.Palette,
        db: AppDb,
        today: LocalDate,
        period: Int,
        cb: Callbacks
    ) {
        val tasks = db.allTasks()
        val totals = db.doneTotals()

        // 1. 页头
        val title = TextView(activity).apply {
            text = "统计复盘"
            Ui.styleTitle(this, p)
            setPadding(dp(activity, 2), dp(activity, 4), 0, dp(activity, 2))
        }
        val subtitle = TextView(activity).apply {
            text = "清晰口径 · 看懂你的推进节奏"
            Ui.styleCaption(this, p)
            setPadding(dp(activity, 2), 0, 0, dp(activity, 14))
        }
        parent.addView(title)
        parent.addView(subtitle)

        // 2. 分段控制器（同心圆角 14dp / 11dp）
        parent.addView(buildSegmented(activity, p, period, cb))

        if (period == PERIOD_LONG) {
            renderLongTerm(activity, parent, p, db, tasks, totals, cb)
        } else {
            val days = if (period == PERIOD_7) 7 else 30
            renderWindow(activity, parent, p, db, tasks, today, days, cb)
        }
    }

    private fun buildSegmented(
        activity: Activity,
        p: Ui.Palette,
        current: Int,
        cb: Callbacks
    ): LinearLayout {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.subtleSurface(activity, p, 14f)
            setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3))
        }
        box.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 14) }

        val labels = listOf("近 7 天", "近 30 天", "长期目标")
        for ((idx, label) in labels.withIndex()) {
            val selected = idx == current
            val item = TextView(activity).apply {
                text = label
                textSize = 13.5f
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) p.ink else p.muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 9), 0, dp(activity, 9))
                background = if (selected) {
                    Ui.cardSurface(activity, p, 11f)
                } else {
                    Ui.ripple(activity, 0x00000000, 11f, p.ripple)
                }
                setOnClickListener {
                    if (!selected) {
                        Ui.hapticTick(this)
                        cb.onSelectPeriod(idx)
                    }
                }
            }
            box.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return box
    }

    private fun renderWindow(
        activity: Activity,
        parent: LinearLayout,
        p: Ui.Palette,
        db: AppDb,
        tasks: List<Task>,
        today: LocalDate,
        days: Int,
        cb: Callbacks
    ) {
        val summary = Plan.periodSummary(db, tasks, today, days)
        val recPct = (summary.recordedAvg * 100.0).roundToInt().coerceIn(0, 100)
        val calPct = (summary.calendarAvg * 100.0).roundToInt().coerceIn(0, 100)

        // 双口径总览卡片
        val overview = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardSurface(activity, p, 22f)
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18))
        }
        overview.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 12) }

        val ring = RingProgressView(activity).apply {
            trackColor = p.track
            fillColor = if (recPct >= 80) p.ok else p.accent
            overColor = p.gold
            strokeWidthDp = 8f
            centerText = "$recPct%"
            centerSubText = "有记录均分"
            centerTextColor = p.ink
            centerSubColor = p.muted
            centerTextSizeSp = 20f
            centerSubSizeSp = 10f
            ratio = summary.recordedAvg.toFloat()
        }
        overview.addView(ring, LinearLayout.LayoutParams(dp(activity, 86), dp(activity, 86)))

        val kpiWrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), 0, 0, 0)
        }
        val kpiTitle = TextView(activity).apply {
            text = "近 $days 天推进概览"
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
        }
        kpiWrap.addView(kpiTitle)

        val kpiRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(activity, 10), 0, 0)
        }
        kpiRow.addView(
            miniKpi(activity, p, "有记录日均", "$recPct%", "${summary.recordedDays} 天有记录", p.accent),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(activity, 8)
            }
        )
        kpiRow.addView(
            miniKpi(activity, p, "自然周期均分", "$calPct%", "按 $days 天计", p.inkSoft),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        kpiWrap.addView(kpiRow)
        overview.addView(kpiWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        parent.addView(overview)

        // 趋势柱状图卡片
        val trendCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(activity, p, 20f)
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 14))
        }
        trendCard.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 12) }

        val trendHead = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val trendTitle = TextView(activity).apply {
            text = "每日完成率趋势"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
        }
        val lastRec = summary.dailyPoints.lastOrNull { it.hasValidRecord } ?: summary.dailyPoints.lastOrNull()
        val trendHint = TextView(activity).apply {
            text = formatPointTip(lastRec)
            textSize = 12f
            setTextColor(p.accent)
            Ui.tabular(this)
        }
        trendHead.addView(trendTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        trendHead.addView(trendHint)
        trendCard.addView(trendHead)

        val trendChart = TrendChartView(activity).apply {
            setData(summary.dailyPoints, summary.recordedAvg, p)
            onDaySelected = { pt ->
                trendHint.text = formatPointTip(pt)
            }
        }
        trendCard.addView(
            trendChart,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(activity, 146)
            ).apply { topMargin = dp(activity, 8) }
        )
        parent.addView(trendCard)

        // 12 周打卡热力图卡片
        val heatPoints = Plan.heatmapSeries(db, tasks, today, 12)
        val heatCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(activity, p, 20f)
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16))
        }
        heatCard.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 16) }

        val heatHead = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val heatTitle = TextView(activity).apply {
            text = "12 周打卡热力图"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
        }
        heatHead.addView(heatTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        heatHead.addView(buildHeatLegend(activity, p))
        heatCard.addView(heatHead)

        var selectedHeatDate: LocalDate = today
        val heatFooter = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(activity, 10), 0, 0)
        }
        val heatInfo = TextView(activity).apply {
            text = formatPointTip(heatPoints.lastOrNull())
            Ui.styleCaption(this, p)
            Ui.tabular(this)
        }
        val jumpBtn = TextView(activity).apply {
            text = "查看该日 →"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
            setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5))
            background = Ui.rippleOn(
                Ui.rounded(p.accentSoft, Ui.dpF(activity, 10f)),
                p.ripple,
                Ui.dpF(activity, 10f)
            )
            Ui.attachPressScale(this)
            setOnClickListener { cb.onJumpToDate(selectedHeatDate) }
        }
        heatFooter.addView(heatInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        heatFooter.addView(jumpBtn)

        val heatmap = HeatmapView(activity).apply {
            setData(heatPoints, p)
            onDaySelected = { pt ->
                selectedHeatDate = pt.date
                heatInfo.text = formatPointTip(pt)
            }
        }
        heatCard.addView(
            heatmap,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(activity, 10) }
        )
        heatCard.addView(heatFooter)
        parent.addView(heatCard)

        // 各目标明细（窗口期统计）
        val enabledTasks = tasks.filter { it.enabled }
        val sec = TextView(activity).apply {
            text = "各目标近 $days 天表现（${enabledTasks.size}）"
            Ui.styleSection(this, p)
            setPadding(dp(activity, 4), dp(activity, 2), dp(activity, 4), dp(activity, 8))
        }
        parent.addView(sec)

        if (enabledTasks.isEmpty()) {
            parent.addView(emptyHintCard(activity, p, "还没有启用中的目标", "在今日页创建一个目标后，这里会自动汇总每日表现。"))
            return
        }

        val fromStr = Plan.fmt(today.minusDays((days - 1).toLong()))
        val toStr = Plan.fmt(today)
        val entriesByTask = db.entriesBetween(fromStr, toStr)
            .filter { it.status != "voided" }
            .groupBy { it.taskId }

        for (t in enabledTasks) {
            val list = entriesByTask[t.id] ?: emptyList()
            val validCount = list.size
            val reachedCount = list.count { it.target > 0.0 && it.done >= it.target }
            val avgRatio = if (validCount == 0) 0.0 else {
                list.sumOf { e ->
                    if (e.target <= 0.0) 0.0 else (e.done / e.target).coerceIn(0.0, 1.0)
                } / validCount
            }
            val sumDone = list.sumOf { maxOf(0.0, it.done) }
            val unit = if (t.unit.isBlank()) "" else " ${t.unit}"
            val pct = (avgRatio * 100.0).roundToInt()

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rippleOn(Ui.cardSurface(activity, p, 16f), p.ripple, Ui.dpF(activity, 16f))
                setPadding(dp(activity, 16), dp(activity, 13), dp(activity, 16), dp(activity, 13))
                setOnClickListener { cb.onOpenDetail(t) }
            }
            card.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 8) }

            val top = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val dot = View(activity).apply {
                background = Ui.rounded(Ui.tagColor(p, t.accentTag), Ui.dpF(activity, 4f))
            }
            top.addView(dot, LinearLayout.LayoutParams(dp(activity, 8), dp(activity, 8)))

            val name = TextView(activity).apply {
                text = t.name
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(p.ink)
                Ui.singleLineEnd(this)
                setPadding(dp(activity, 8), 0, dp(activity, 8), 0)
            }
            top.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val pctTv = TextView(activity).apply {
                text = "$pct%"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (pct >= 80) p.ok else p.inkSoft)
                Ui.tabular(this)
            }
            top.addView(pctTv)
            card.addView(top)

            val bar = BarView(activity).apply {
                trackColor = p.track
                fillColor = Ui.tagColor(p, t.accentTag)
                overColor = p.gold
                thicknessDp = 5.5f
                ratio = avgRatio.toFloat()
            }
            card.addView(
                bar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(activity, 6)
                ).apply { topMargin = dp(activity, 8); bottomMargin = dp(activity, 7) }
            )

            val sub = TextView(activity).apply {
                text = "达标 $reachedCount / $validCount 天 · 累计 ${Plan.numberText(sumDone)}$unit"
                Ui.styleCaption(this, p)
                Ui.tabular(this)
            }
            card.addView(sub)
            parent.addView(card)
        }
    }

    private fun renderLongTerm(
        activity: Activity,
        parent: LinearLayout,
        p: Ui.Palette,
        db: AppDb,
        tasks: List<Task>,
        totals: Map<Long, Double>,
        cb: Callbacks
    ) {
        // 严格只统计启用中且设了长期目标的任务（总分与列表口径 100% 一致）
        val ltTasks = tasks.filter { it.enabled && it.longTermGoal > 0.0 }
        val overall = Plan.lifetimeValue(tasks, totals)
        val overallPct = (overall * 100.0).roundToInt()

        val hero = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardSurface(activity, p, 22f)
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18))
        }
        hero.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 14) }

        val ring = RingProgressView(activity).apply {
            trackColor = p.track
            fillColor = p.gold
            overColor = p.gold
            strokeWidthDp = 8.5f
            centerText = "$overallPct%"
            centerSubText = "长期合计"
            centerTextColor = p.ink
            centerSubColor = p.gold
            centerTextSizeSp = 20f
            centerSubSizeSp = 10f
            ratio = overall.toFloat()
        }
        hero.addView(ring, LinearLayout.LayoutParams(dp(activity, 88), dp(activity, 88)))

        val right = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), 0, 0, 0)
        }
        val hTitle = TextView(activity).apply {
            text = "长期里程碑总览"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
        }
        val reachedAll = ltTasks.count { (totals[it.id] ?: 0.0) >= it.longTermGoal }
        val hSub = TextView(activity).apply {
            text = if (ltTasks.isEmpty()) {
                "尚未设置长期总目标"
            } else {
                "进行中 ${ltTasks.size} 项 · 已达成 $reachedAll 项（仅计启用中目标）"
            }
            Ui.styleCaption(this, p)
            Ui.tabular(this)
            setPadding(0, dp(activity, 6), 0, 0)
        }
        right.addView(hTitle)
        right.addView(hSub)
        hero.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        parent.addView(hero)

        if (ltTasks.isEmpty()) {
            parent.addView(
                emptyHintCard(
                    activity,
                    p,
                    "还没有长期目标",
                    "编辑任意目标并填上「长期总目标」（例如累计背诵 3000 词或专注 1000 分钟），即可在这里追踪长线积累。"
                )
            )
            return
        }

        val sec = TextView(activity).apply {
            text = "长期目标清单（${ltTasks.size}）"
            Ui.styleSection(this, p)
            setPadding(dp(activity, 4), dp(activity, 2), dp(activity, 4), dp(activity, 8))
        }
        parent.addView(sec)

        for (t in ltTasks) {
            val done = totals[t.id] ?: 0.0
            val ratio = (done / t.longTermGoal).coerceAtLeast(0.0)
            val pct = (ratio * 100.0).roundToInt()
            val (reachedDays, totalDays) = db.taskDayCounts(t.id)
            val unit = if (t.unit.isBlank()) "" else " ${t.unit}"

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rippleOn(Ui.cardSurface(activity, p, 18f), p.ripple, Ui.dpF(activity, 18f))
                setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 14))
                setOnClickListener { cb.onOpenDetail(t) }
            }
            card.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 10) }

            val top = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = TextView(activity).apply {
                text = t.name
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(p.ink)
                Ui.singleLineEnd(this)
            }
            val pctTv = TextView(activity).apply {
                text = "$pct%"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(p.gold)
                Ui.tabular(this)
            }
            top.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(pctTv)
            card.addView(top)

            val bar = BarView(activity).apply {
                trackColor = p.track
                fillColor = p.gold
                overColor = p.gold
                thicknessDp = 7f
                this.ratio = ratio.toFloat()
            }
            card.addView(
                bar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(activity, 7)
                ).apply { topMargin = dp(activity, 10); bottomMargin = dp(activity, 8) }
            )

            val sub = TextView(activity).apply {
                text = "累计 ${Plan.numberText(done)} / ${Plan.numberText(t.longTermGoal)}$unit · 达标 $reachedDays/$totalDays 天"
                Ui.styleCaption(this, p)
                Ui.tabular(this)
            }
            card.addView(sub)
            parent.addView(card)
        }
    }

    private fun miniKpi(
        activity: Activity,
        p: Ui.Palette,
        label: String,
        value: String,
        hint: String,
        valueColor: Int
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.subtleSurface(activity, p, 12f)
        setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8))

        addView(TextView(activity).apply {
            text = label
            textSize = 11f
            setTextColor(p.muted)
        })
        addView(TextView(activity).apply {
            text = value
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(valueColor)
            Ui.tabular(this)
            setPadding(0, dp(activity, 2), 0, dp(activity, 1))
        })
        addView(TextView(activity).apply {
            text = hint
            textSize = 10.5f
            setTextColor(p.mutedSoft)
            Ui.tabular(this)
        })
    }

    private fun buildHeatLegend(activity: Activity, p: Ui.Palette): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val colors = listOf(p.heat0, p.heat1, p.heat2, p.heat3, p.heat4)
        for ((idx, c) in colors.withIndex()) {
            val sq = View(activity).apply {
                background = Ui.rounded(c, Ui.dpF(activity, 2.5f))
            }
            row.addView(sq, LinearLayout.LayoutParams(dp(activity, 10), dp(activity, 10)).apply {
                if (idx > 0) leftMargin = dp(activity, 3)
            })
        }
        return row
    }

    private fun emptyHintCard(
        activity: Activity,
        p: Ui.Palette,
        title: String,
        desc: String
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Ui.cardSurface(activity, p, 18f)
        setPadding(dp(activity, 22), dp(activity, 26), dp(activity, 22), dp(activity, 26))

        addView(TextView(activity).apply {
            text = title
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(activity, 6))
        })
        addView(TextView(activity).apply {
            text = desc
            Ui.styleCaption(this, p)
            gravity = Gravity.CENTER
        })
    }

    private fun formatPointTip(pt: DayPoint?): String {
        if (pt == null) return "暂无记录"
        val dateText = "${pt.date.monthValue}月${pt.date.dayOfMonth}日"
        if (!pt.hasValidRecord) return "$dateText · 无记录"
        val pct = (pt.value * 100.0).roundToInt()
        val extra = if (pt.overAchieved) " · 超额" else ""
        return "$dateText · $pct%$extra"
    }

    private fun dp(activity: Activity, v: Int): Int = Ui.dp(activity, v.toFloat())
}
