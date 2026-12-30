package com.dsh.dailygoals

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 主界面「今日」标签页渲染器：
 * - 顶部时光机日期切换（< 日期 > + 回今天）+ 排序开关 + 使用指南
 * - Hero 环形进度概览卡片
 * - 排序模式提示条与上下移重排
 * - 任务卡片（色标条 / 进度条 / 快捷步进胶囊 / 专注计时入口 / 一次性打勾 / 长期金条 / 提醒徽章）
 * - 可折叠「今天不出场」区域与新建目标入口
 */
object MainTodayTab {

    interface Callbacks {
        fun onShiftDate(days: Long)
        fun onPickDate()
        fun onBackToToday()
        fun onToggleSortMode()
        fun onOpenGuide()
        fun onOpenNewTask()
        fun onOpenDetail(task: Task)
        fun onOpenTimer(task: Task)
        fun onQuickAdjust(task: Task, entry: Entry, delta: Double)
        fun onToggleOnce(task: Task, entry: Entry)
        fun onOpenRecordDialog(task: Task, entry: Entry)
        fun onMoveTask(taskId: Long, delta: Int)
        fun onToggleOffDuty()
    }

    fun render(
        activity: Activity,
        parent: LinearLayout,
        p: Ui.Palette,
        db: AppDb,
        selectedDate: LocalDate,
        today: LocalDate,
        sortMode: Boolean,
        showOffDuty: Boolean,
        cb: Callbacks
    ) {
        val isToday = selectedDate == today
        val tasks = db.allTasks()
        val taskMap = tasks.associateBy { it.id }
        val dateStr = Plan.fmt(selectedDate)

        // 当日条目：今天自动补齐当日应出场任务；历史日读取已有记录（或展示该日应出场任务以便一键补记）
        val rawEntries = if (isToday) {
            Plan.ensureDay(db, today)
        } else {
            db.entriesForDate(dateStr)
        }

        // 活跃展示条目按任务的 sortOrder 排好序
        val entryByTask = HashMap<Long, Entry>()
        for (e in rawEntries) {
            if (e.status != "voided") {
                entryByTask[e.taskId] = e
            }
        }

        // 组装本页要呈现的主列表与「不出场」列表
        val activeRows = ArrayList<Pair<Task, Entry?>>()
        val offDutyTasks = ArrayList<Task>()
        for (t in tasks) {
            val e = entryByTask[t.id]
            if (e != null) {
                activeRows.add(Pair(t, e))
            } else if (!isToday && t.enabled && Plan.shouldAppear(t, selectedDate)) {
                // 历史日按排程本该出现但尚未记录：允许直接点击补记
                activeRows.add(Pair(t, null))
            } else {
                offDutyTasks.add(t)
            }
        }

        val totals = db.doneTotals()
        val validEntries = rawEntries.filter { it.status != "voided" && taskMap[it.taskId]?.enabled == true }
        val dayRatio = Plan.dayValue(validEntries, taskMap)
        val hasOverAchieve = validEntries.any { it.target > 0.0 && it.done > it.target }
        val doneCount = validEntries.count { it.target > 0.0 && it.done >= it.target }
        val totalActive = activeRows.count { it.first.enabled }

        // 1. 顶栏（时光机 + 工具按钮）
        parent.addView(buildTopBar(activity, p, selectedDate, today, sortMode, tasks.size > 1, cb))

        // 2. Hero 环形概览卡片
        parent.addView(
            buildHeroCard(
                activity = activity,
                p = p,
                selectedDate = selectedDate,
                today = today,
                dayRatio = dayRatio,
                hasOverAchieve = hasOverAchieve,
                doneCount = doneCount,
                totalActive = totalActive
            )
        )

        // 3. 排序模式提示横幅
        if (sortMode) {
            parent.addView(buildSortBanner(activity, p, cb))
        }

        // 4. 任务列表 / 空态
        val sectionTitle = TextView(activity).apply {
            text = when {
                sortMode -> "调整顺序（共 ${tasks.size} 项）"
                isToday -> "今日清单"
                else -> "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 清单"
            }
            Ui.styleSection(this, p)
            setPadding(dp(activity, 4), dp(activity, 18), dp(activity, 4), dp(activity, 8))
        }
        parent.addView(sectionTitle)

        if (sortMode) {
            // 排序模式下展示全部任务（按 sortOrder），方便统一拖拽/上下移动
            if (tasks.isEmpty()) {
                parent.addView(buildEmptyCard(activity, p, isToday, cb))
            } else {
                for ((idx, t) in tasks.withIndex()) {
                    val e = entryByTask[t.id]
                    parent.addView(
                        buildTaskCard(
                            activity = activity,
                            p = p,
                            task = t,
                            entry = e,
                            longTermDone = totals[t.id] ?: 0.0,
                            sortMode = true,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < tasks.size - 1,
                            isToday = isToday,
                            cb = cb
                        )
                    )
                }
            }
        } else if (activeRows.isEmpty()) {
            parent.addView(buildEmptyCard(activity, p, isToday, cb))
        } else {
            for ((t, e) in activeRows) {
                parent.addView(
                    buildTaskCard(
                        activity = activity,
                        p = p,
                        task = t,
                        entry = e,
                        longTermDone = totals[t.id] ?: 0.0,
                        sortMode = false,
                        canMoveUp = false,
                        canMoveDown = false,
                        isToday = isToday,
                        cb = cb
                    )
                )
            }
        }

        // 5. 「今天不出场」可折叠区（非排序模式且存在不出场任务时显示）
        if (!sortMode && offDutyTasks.isNotEmpty()) {
            parent.addView(buildOffDutySection(activity, p, offDutyTasks, isToday, showOffDuty, cb))
        }

        // 6. 底部「+ 新目标」宽卡片（有任务时放在列表末尾，不喧宾夺主）
        if (!sortMode && tasks.isNotEmpty()) {
            parent.addView(buildAddTaskFooter(activity, p, cb))
        }
    }

    private fun buildTopBar(
        activity: Activity,
        p: Ui.Palette,
        selectedDate: LocalDate,
        today: LocalDate,
        sortMode: Boolean,
        canSort: Boolean,
        cb: Callbacks
    ): LinearLayout {
        val isToday = selectedDate == today
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(activity, 2), 0, dp(activity, 12))
        }

        // 时光机日期胶囊
        val capsule = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardSurface(activity, p, 20f)
            setPadding(dp(activity, 4), dp(activity, 4), dp(activity, 4), dp(activity, 4))
        }

        val prevBtn = iconCircle(activity, Icons.Kind.CHEVRON_LEFT, p.inkSoft, 34, p.ripple) {
            cb.onShiftDate(-1L)
        }
        val dateLabel = TextView(activity).apply {
            text = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 ${weekdayCn(selectedDate.dayOfWeek)}"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            Ui.tabular(this)
            Ui.singleLineEnd(this)
            setPadding(dp(activity, 8), dp(activity, 6), dp(activity, 8), dp(activity, 6))
            background = Ui.ripple(activity, 0x00000000, 12f, p.ripple)
            setOnClickListener { cb.onPickDate() }
        }
        val nextBtn = iconCircle(
            activity,
            Icons.Kind.CHEVRON_RIGHT,
            if (isToday) p.mutedSoft else p.inkSoft,
            34,
            p.ripple
        ) {
            if (!isToday) cb.onShiftDate(1L)
        }.apply {
            isEnabled = !isToday
            alpha = if (isToday) 0.45f else 1f
        }

        capsule.addView(prevBtn)
        capsule.addView(dateLabel)
        capsule.addView(nextBtn)
        bar.addView(capsule)

        // 若不在今天，显示「回今天」快捷小胶囊
        if (!isToday) {
            val backToday = TextView(activity).apply {
                text = "回今天"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(p.accent)
                setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6))
                background = Ui.rippleOn(
                    Ui.rounded(p.accentSoft, Ui.dpF(activity, 14f)),
                    p.ripple,
                    Ui.dpF(activity, 14f)
                )
                Ui.attachPressScale(this)
                setOnClickListener { cb.onBackToToday() }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(activity, 8) }
            bar.addView(backToday, lp)
        }

        // 弹性留白
        bar.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))

        // 排序按钮（至少 2 个目标时展示）
        if (canSort) {
            val sortBtn = FrameLayout(activity).apply {
                val bgFill = if (sortMode) p.accent else p.card
                val bg = if (sortMode) {
                    Ui.rounded(bgFill, Ui.dpF(activity, 20f))
                } else {
                    Ui.cardSurface(activity, p, 20f)
                }
                background = Ui.rippleOn(bg, p.ripple, Ui.dpF(activity, 20f))
                val iv = ImageView(activity).apply {
                    setImageDrawable(
                        Icons.drawable(
                            activity,
                            Icons.Kind.SORT,
                            if (sortMode) p.onAccent else p.inkSoft,
                            18f,
                            sortMode
                        )
                    )
                }
                addView(iv, FrameLayout.LayoutParams(dp(activity, 18), dp(activity, 18), Gravity.CENTER))
                Ui.attachPressScale(this)
                setOnClickListener { cb.onToggleSortMode() }
            }
            val lp = LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)).apply {
                rightMargin = dp(activity, 8)
            }
            bar.addView(sortBtn, lp)
        }

        // 帮助按钮
        val helpBtn = FrameLayout(activity).apply {
            background = Ui.rippleOn(Ui.cardSurface(activity, p, 20f), p.ripple, Ui.dpF(activity, 20f))
            val iv = ImageView(activity).apply {
                setImageDrawable(Icons.drawable(activity, Icons.Kind.HELP, p.inkSoft, 18f))
            }
            addView(iv, FrameLayout.LayoutParams(dp(activity, 18), dp(activity, 18), Gravity.CENTER))
            Ui.attachPressScale(this)
            setOnClickListener { cb.onOpenGuide() }
        }
        bar.addView(helpBtn, LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)))

        return bar
    }

    private fun buildHeroCard(
        activity: Activity,
        p: Ui.Palette,
        selectedDate: LocalDate,
        today: LocalDate,
        dayRatio: Double,
        hasOverAchieve: Boolean,
        doneCount: Int,
        totalActive: Int
    ): LinearLayout {
        val isToday = selectedDate == today
        val pct = (dayRatio * 100.0).roundToInt().coerceIn(0, 100)

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardSurface(activity, p, 22f)
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18))
        }

        // 左侧环形进度
        val ring = RingProgressView(activity).apply {
            trackColor = p.track
            fillColor = if (pct >= 100) p.ok else p.accent
            overColor = p.gold
            strokeWidthDp = 8.5f
            centerText = "$pct%"
            centerSubText = if (hasOverAchieve) "超额" else if (isToday) "今日" else "当日"
            centerTextColor = p.ink
            centerSubColor = if (hasOverAchieve) p.gold else p.muted
            centerTextSizeSp = 21f
            centerSubSizeSp = 10.5f
            ratio = if (hasOverAchieve && dayRatio >= 1.0) 1.05f else dayRatio.toFloat()
        }
        card.addView(ring, LinearLayout.LayoutParams(dp(activity, 88), dp(activity, 88)))

        // 右侧信息柱
        val right = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), 0, 0, 0)
        }

        // 状态小徽标
        val badgeText = when {
            !isToday -> "历史补记 · ${selectedDate.monthValue}月${selectedDate.dayOfMonth}日"
            totalActive == 0 -> "今天的目标"
            doneCount == totalActive && hasOverAchieve -> "全部达标 · 超额冲刺"
            doneCount == totalActive -> "今日全部达标"
            else -> "今天的目标"
        }
        val badgeBg = when {
            !isToday -> p.accentSoft
            totalActive > 0 && doneCount == totalActive && hasOverAchieve -> p.goldSoft
            totalActive > 0 && doneCount == totalActive -> p.okSoft
            else -> p.accentSoft
        }
        val badgeFg = when {
            !isToday -> p.accent
            totalActive > 0 && doneCount == totalActive && hasOverAchieve -> p.gold
            totalActive > 0 && doneCount == totalActive -> p.ok
            else -> p.accent
        }

        val badge = TextView(activity).apply {
            text = badgeText
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(badgeFg)
            setPadding(dp(activity, 9), dp(activity, 3), dp(activity, 9), dp(activity, 3))
            background = Ui.rounded(badgeBg, Ui.dpF(activity, 10f))
        }
        right.addView(
            badge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // 主标题数字
        val headline = TextView(activity).apply {
            text = when {
                totalActive == 0 -> "还没有安排目标"
                doneCount == totalActive -> "已完成 $doneCount / $totalActive 项"
                else -> "已完成 $doneCount / $totalActive 项"
            }
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            Ui.tabular(this)
            setPadding(0, dp(activity, 8), 0, dp(activity, 4))
        }
        right.addView(headline)

        // 副文案
        val remindText = Prefs.remindSummaryText(activity).let {
            if (it == "没开") "提醒未开" else "提醒 $it"
        }
        val sub = TextView(activity).apply {
            text = if (isToday) {
                "翻篇 ${Prefs.rolloverText(activity)} · $remindText"
            } else {
                "点击下方任意目标即可补记或调整这一天的进度"
            }
            Ui.styleCaption(this, p)
            Ui.tabular(this)
            Ui.singleLineEnd(this)
        }
        right.addView(sub)

        card.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    private fun buildSortBanner(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(p.accentSoft, Ui.dpF(activity, 14f))
            setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 10), dp(activity, 10))
        }
        val tip = TextView(activity).apply {
            text = "排序模式 · 点击上下箭头调整顺序"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
        }
        val doneBtn = TextView(activity).apply {
            text = "完成"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.onAccent)
            setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
            background = Ui.rippleOn(
                Ui.rounded(p.accent, Ui.dpF(activity, 10f)),
                p.ripple,
                Ui.dpF(activity, 10f)
            )
            Ui.attachPressScale(this)
            setOnClickListener { cb.onToggleSortMode() }
        }
        bar.addView(tip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(doneBtn)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 12) }
        bar.layoutParams = lp
        return bar
    }

    private fun buildTaskCard(
        activity: Activity,
        p: Ui.Palette,
        task: Task,
        entry: Entry?,
        longTermDone: Double,
        sortMode: Boolean,
        canMoveUp: Boolean,
        canMoveDown: Boolean,
        isToday: Boolean,
        cb: Callbacks
    ): LinearLayout {
        val tagCol = Ui.tagColor(p, task.accentTag)
        val effectiveTarget = entry?.target ?: if (task.type == "once") 1.0 else task.dailyTarget
        val effectiveDone = entry?.done ?: 0.0
        val ratio = if (effectiveTarget <= 0.0) 0.0 else maxOf(0.0, effectiveDone) / effectiveTarget
        val isDone = effectiveTarget > 0.0 && effectiveDone >= effectiveTarget
        val isOver = effectiveTarget > 0.0 && effectiveDone > effectiveTarget

        val outer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rippleOn(Ui.cardSurface(activity, p, 18f), p.ripple, Ui.dpF(activity, 18f))
            alpha = if (task.enabled) 1f else 0.62f
            if (!sortMode) {
                setOnClickListener { cb.onOpenDetail(task) }
            }
        }
        outer.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 10) }

        // 左侧 4dp 竖直色标条
        val strip = View(activity).apply {
            background = Ui.rounded(tagCol, Ui.dpF(activity, 2f))
        }
        val stripLp = LinearLayout.LayoutParams(dp(activity, 4), LinearLayout.LayoutParams.MATCH_PARENT).apply {
            leftMargin = dp(activity, 10)
            topMargin = dp(activity, 14)
            bottomMargin = dp(activity, 14)
        }
        outer.addView(strip, stripLp)

        // 右侧主内容区
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 12), dp(activity, 14), dp(activity, 14), dp(activity, 14))
        }

        // 第一行：标题 + 提醒小标 + 右侧数值/操作
        val topRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val nameTv = TextView(activity).apply {
            text = task.name
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            Ui.singleLineEnd(this)
        }
        titleCol.addView(nameTv)

        // 副标签行（周期 / 单任务提醒 / 停用标识）
        val metaParts = ArrayList<String>()
        if (!task.enabled) metaParts.add("已停用")
        metaParts.add(task.scheduleLabel())
        if (task.reminderTime.isNotBlank()) metaParts.add("提醒 ${task.reminderTime}")
        if (entry == null && !isToday && !sortMode) metaParts.add("未记")

        val metaTv = TextView(activity).apply {
            text = metaParts.joinToString(" · ")
            textSize = 11.5f
            setTextColor(p.muted)
            Ui.tabular(this)
            Ui.singleLineEnd(this)
            setPadding(0, dp(activity, 2), 0, 0)
        }
        titleCol.addView(metaTv)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (sortMode) {
            // 排序上下箭头
            val upBtn = sortArrowButton(activity, p, "↑", canMoveUp) { cb.onMoveTask(task.id, -1) }
            val downBtn = sortArrowButton(activity, p, "↓", canMoveDown) { cb.onMoveTask(task.id, 1) }
            topRow.addView(upBtn, LinearLayout.LayoutParams(dp(activity, 34), dp(activity, 34)).apply {
                leftMargin = dp(activity, 8)
            })
            topRow.addView(downBtn, LinearLayout.LayoutParams(dp(activity, 34), dp(activity, 34)).apply {
                leftMargin = dp(activity, 6)
            })
        } else if (task.type == "once") {
            // 一次性圆勾按钮
            val checkBtn = FrameLayout(activity).apply {
                val bg = if (isDone) {
                    Ui.rounded(p.ok, Ui.dpF(activity, 18f))
                } else {
                    Ui.stroke(p.cardSubtle, p.mutedSoft, dp(activity, 2), Ui.dpF(activity, 18f))
                }
                background = Ui.rippleOn(bg, p.ripple, Ui.dpF(activity, 18f))
                if (isDone) {
                    val iv = ImageView(activity).apply {
                        setImageDrawable(Icons.drawable(activity, Icons.Kind.CHECK, p.onAccent, 18f))
                    }
                    addView(iv, FrameLayout.LayoutParams(dp(activity, 18), dp(activity, 18), Gravity.CENTER))
                }
                Ui.attachPressScale(this)
                setOnClickListener {
                    Ui.hapticConfirm(this)
                    val targetEntry = entry ?: Entry(
                        id = 0L,
                        taskId = task.id,
                        date = "",
                        target = 1.0,
                        done = 0.0,
                        status = "active"
                    )
                    cb.onToggleOnce(task, targetEntry)
                }
            }
            topRow.addView(checkBtn, LinearLayout.LayoutParams(dp(activity, 36), dp(activity, 36)).apply {
                leftMargin = dp(activity, 10)
            })
        } else {
            // 计数 / 时长：右侧等宽数字 + 精确录入 '+' 按钮
            val unitSuffix = if (task.unit.isBlank()) "" else " ${task.unit}"
            val progressTv = TextView(activity).apply {
                text = "${Plan.numberText(effectiveDone)} / ${Plan.numberText(effectiveTarget)}$unitSuffix"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    when {
                        isOver -> p.gold
                        isDone -> p.ok
                        else -> p.inkSoft
                    }
                )
                Ui.tabular(this)
                setPadding(dp(activity, 8), 0, dp(activity, 8), 0)
            }
            topRow.addView(progressTv)

            val addBtn = FrameLayout(activity).apply {
                background = Ui.rippleOn(
                    Ui.rounded(p.accentSoft, Ui.dpF(activity, 16f)),
                    p.ripple,
                    Ui.dpF(activity, 16f)
                )
                val iv = ImageView(activity).apply {
                    setImageDrawable(Icons.drawable(activity, Icons.Kind.PLUS, p.accent, 16f))
                }
                addView(iv, FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16), Gravity.CENTER))
                Ui.attachPressScale(this)
                setOnClickListener {
                    val targetEntry = entry ?: Entry(
                        id = 0L,
                        taskId = task.id,
                        date = "",
                        target = task.dailyTarget,
                        done = 0.0,
                        status = "active"
                    )
                    cb.onOpenRecordDialog(task, targetEntry)
                }
            }
            topRow.addView(addBtn, LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32)))
        }
        body.addView(topRow)

        // 第二行：进度条（排序模式下精简跳过，保持排序列表紧凑清晰）
        if (!sortMode) {
            val bar = BarView(activity).apply {
                trackColor = p.track
                fillColor = if (isDone) p.ok else tagCol
                overColor = p.gold
                thicknessDp = 6.5f
                this.ratio = ratio.toFloat()
            }
            body.addView(
                bar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(activity, 7)
                ).apply { topMargin = dp(activity, 10) }
            )

            // 第三行：快捷步进胶囊 + 时长专属专注计时按钮
            if (task.type != "once") {
                val actionRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val steps = task.resolvedQuickSteps()
                for ((idx, step) in steps.withIndex()) {
                    val pill = TextView(activity).apply {
                        text = "+${Plan.numberText(step)}"
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(p.inkSoft)
                        Ui.tabular(this)
                        setPadding(dp(activity, 11), dp(activity, 5), dp(activity, 11), dp(activity, 5))
                        background = Ui.rippleOn(
                            Ui.subtleSurface(activity, p, 10f),
                            p.ripple,
                            Ui.dpF(activity, 10f)
                        )
                        Ui.attachPressScale(this)
                        setOnClickListener {
                            val targetEntry = entry ?: Entry(
                                id = 0L,
                                taskId = task.id,
                                date = "",
                                target = task.dailyTarget,
                                done = 0.0,
                                status = "active"
                            )
                            cb.onQuickAdjust(task, targetEntry, step)
                        }
                    }
                    actionRow.addView(
                        pill,
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (idx > 0) leftMargin = dp(activity, 6)
                        }
                    )
                }

                actionRow.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))

                if (task.type == "time") {
                    val timerPill = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 11), dp(activity, 5))
                        background = Ui.rippleOn(
                            Ui.rounded(p.accentSoft, Ui.dpF(activity, 10f)),
                            p.ripple,
                            Ui.dpF(activity, 10f)
                        )
                        Ui.attachPressScale(this)
                        setOnClickListener { cb.onOpenTimer(task) }
                    }
                    val tIcon = ImageView(activity).apply {
                        setImageDrawable(Icons.drawable(activity, Icons.Kind.TIMER, p.accent, 14f))
                    }
                    val tText = TextView(activity).apply {
                        text = "专注"
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(p.accent)
                        setPadding(dp(activity, 4), 0, 0, 0)
                    }
                    timerPill.addView(tIcon, LinearLayout.LayoutParams(dp(activity, 14), dp(activity, 14)))
                    timerPill.addView(tText)
                    actionRow.addView(timerPill)
                }

                body.addView(
                    actionRow,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(activity, 10) }
                )
            }

            // 第四行：长期目标小金条（有设长期目标时展示）
            if (task.longTermGoal > 0.0) {
                val ltRatio = (longTermDone / task.longTermGoal).coerceAtLeast(0.0)
                val ltPct = (ltRatio * 100.0).roundToInt()
                val ltRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(activity, 9), 0, 0)
                }
                val ltBar = BarView(activity).apply {
                    trackColor = p.track
                    fillColor = p.gold
                    overColor = p.gold
                    thicknessDp = 4f
                    animate = false
                    this.ratio = ltRatio.toFloat()
                }
                val unit = if (task.unit.isBlank()) "" else task.unit
                val ltTv = TextView(activity).apply {
                    text = "长期 ${Plan.numberText(longTermDone)}/${Plan.numberText(task.longTermGoal)}$unit · $ltPct%"
                    textSize = 11f
                    setTextColor(p.gold)
                    Ui.tabular(this)
                    setPadding(dp(activity, 8), 0, 0, 0)
                }
                ltRow.addView(ltBar, LinearLayout.LayoutParams(0, dp(activity, 4), 1f))
                ltRow.addView(ltTv)
                body.addView(ltRow)
            }
        }

        outer.addView(body, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return outer
    }

    private fun buildEmptyCard(
        activity: Activity,
        p: Ui.Palette,
        isToday: Boolean,
        cb: Callbacks
    ): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardSurface(activity, p, 20f)
            setPadding(dp(activity, 24), dp(activity, 32), dp(activity, 24), dp(activity, 28))
        }
        val iconWrap = FrameLayout(activity).apply {
            background = Ui.rounded(p.accentSoft, Ui.dpF(activity, 24f))
            val iv = ImageView(activity).apply {
                setImageDrawable(Icons.drawable(activity, Icons.Kind.TODAY, p.accent, 22f, filled = true))
            }
            addView(iv, FrameLayout.LayoutParams(dp(activity, 22), dp(activity, 22), Gravity.CENTER))
        }
        card.addView(iconWrap, LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)))

        val title = TextView(activity).apply {
            text = if (isToday) "今天还没有目标" else "这一天没有目标记录"
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            gravity = Gravity.CENTER
            setPadding(0, dp(activity, 14), 0, dp(activity, 6))
        }
        card.addView(title)

        val sub = TextView(activity).apply {
            text = if (isToday) {
                "定一两个小而具体的目标，每天推进一点点就很棒。"
            } else {
                "可返回今天继续记录，或先创建你的日常目标。"
            }
            Ui.styleCaption(this, p)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(activity, 18))
        }
        card.addView(sub)

        val cta = TextView(activity).apply {
            text = "+ 新建目标"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.onAccent)
            gravity = Gravity.CENTER
            setPadding(dp(activity, 24), dp(activity, 12), dp(activity, 24), dp(activity, 12))
            background = Ui.rippleOn(
                Ui.rounded(p.accent, Ui.dpF(activity, 14f)),
                p.ripple,
                Ui.dpF(activity, 14f)
            )
            Ui.attachPressScale(this)
            setOnClickListener { cb.onOpenNewTask() }
        }
        card.addView(cta)
        return card
    }

    private fun buildOffDutySection(
        activity: Activity,
        p: Ui.Palette,
        offDuty: List<Task>,
        isToday: Boolean,
        expanded: Boolean,
        cb: Callbacks
    ): LinearLayout {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(activity, 10), 0, 0)
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 6), dp(activity, 10), dp(activity, 6), dp(activity, 10))
            background = Ui.ripple(activity, 0x00000000, 12f, p.ripple)
            setOnClickListener { cb.onToggleOffDuty() }
        }
        val label = TextView(activity).apply {
            text = (if (isToday) "今天不出场" else "当日未排程") + "（${offDuty.size}）"
            Ui.styleSection(this, p)
        }
        val toggle = TextView(activity).apply {
            text = if (expanded) "收起" else "展开"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
        }
        header.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(toggle)
        wrap.addView(header)

        if (expanded) {
            for (t in offDuty) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.rippleOn(Ui.subtleSurface(activity, p, 14f), p.ripple, Ui.dpF(activity, 14f))
                    setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
                    setOnClickListener { cb.onOpenDetail(t) }
                }
                val dot = View(activity).apply {
                    background = Ui.rounded(Ui.tagColor(p, t.accentTag), Ui.dpF(activity, 4f))
                    alpha = if (t.enabled) 0.7f else 0.35f
                }
                row.addView(dot, LinearLayout.LayoutParams(dp(activity, 8), dp(activity, 8)))

                val name = TextView(activity).apply {
                    text = t.name
                    textSize = 14f
                    setTextColor(if (t.enabled) p.inkSoft else p.muted)
                    Ui.singleLineEnd(this)
                    setPadding(dp(activity, 10), 0, dp(activity, 8), 0)
                }
                row.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val tag = TextView(activity).apply {
                    text = if (t.enabled) t.scheduleLabel() else "已停用"
                    textSize = 11.5f
                    setTextColor(p.muted)
                }
                row.addView(tag)
                wrap.addView(
                    row,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 8) }
                )
            }
        }
        return wrap
    }

    private fun buildAddTaskFooter(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val btn = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.rippleOn(
                Ui.stroke(p.cardSubtle, p.cardStroke, dp(activity, 1), Ui.dpF(activity, 16f)),
                p.ripple,
                Ui.dpF(activity, 16f)
            )
            setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 14))
            Ui.attachPressScale(this)
            setOnClickListener { cb.onOpenNewTask() }
        }
        val iv = ImageView(activity).apply {
            setImageDrawable(Icons.drawable(activity, Icons.Kind.PLUS, p.accent, 16f))
        }
        val tv = TextView(activity).apply {
            text = "新建目标"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
            setPadding(dp(activity, 6), 0, 0, 0)
        }
        btn.addView(iv, LinearLayout.LayoutParams(dp(activity, 16), dp(activity, 16)))
        btn.addView(tv)
        btn.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 10) }
        return btn
    }

    private fun iconCircle(
        activity: Activity,
        kind: Icons.Kind,
        tint: Int,
        sizeDp: Int,
        rippleColor: Int,
        onClick: () -> Unit
    ): FrameLayout = FrameLayout(activity).apply {
        layoutParams = LinearLayout.LayoutParams(dp(activity, sizeDp), dp(activity, sizeDp))
        background = Ui.ripple(activity, 0x00000000, sizeDp / 2f, rippleColor)
        val iv = ImageView(activity).apply {
            setImageDrawable(Icons.drawable(activity, kind, tint, 16f))
        }
        addView(iv, FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16), Gravity.CENTER))
        setOnClickListener { onClick() }
    }

    private fun sortArrowButton(
        activity: Activity,
        p: Ui.Palette,
        symbol: String,
        enabled: Boolean,
        onClick: () -> Unit
    ): TextView = TextView(activity).apply {
        text = symbol
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        isEnabled = enabled
        alpha = if (enabled) 1f else 0.32f
        setTextColor(p.accent)
        background = Ui.rippleOn(
            Ui.rounded(p.accentSoft, Ui.dpF(activity, 10f)),
            p.ripple,
            Ui.dpF(activity, 10f)
        )
        if (enabled) {
            Ui.attachPressScale(this)
            setOnClickListener { onClick() }
        }
    }

    private fun weekdayCn(d: DayOfWeek): String = when (d) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    private fun dp(activity: Activity, v: Int): Int = Ui.dp(activity, v.toFloat())
}
