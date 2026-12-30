package com.dsh.dailygoals

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 目标详情页（v0.5.0 Neon 精修版）：
 * - 头部进度环 + 长期累计金条 + 3 格等宽统计指标
 * - 新增「补记任意历史日期」与「专注计时历史」
 */
class DetailActivity : Activity() {

    private lateinit var db: AppDb
    private lateinit var p: Ui.Palette
    private var taskId: Long = 0L
    private lateinit var content: LinearLayout
    private var activeDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this)
        p = Ui.palette(this)
        taskId = intent.getLongExtra("task_id", 0L)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.paper)
        }

        // 顶栏
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), Ui.topSafe(this@DetailActivity), dp(16), dp(10))
        }
        val back = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            background = Ui.rippleOn(Ui.cardSurface(this@DetailActivity, p, 20f), p.ripple, Ui.dpF(this@DetailActivity, 20f))
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { finish() }
        }
        back.addView(ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@DetailActivity, Icons.Kind.ARROW_BACK, p.ink, 20f))
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        })
        topBar.addView(back)

        topBar.addView(TextView(this).apply {
            text = "目标详情"
            Ui.styleTitle(this, p)
            setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val editBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            background = Ui.rippleOn(Ui.cardSurface(this@DetailActivity, p, 20f), p.ripple, Ui.dpF(this@DetailActivity, 20f))
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener {
                startActivity(Intent(this@DetailActivity, EditActivity::class.java).putExtra("task_id", taskId))
            }
        }
        editBtn.addView(ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@DetailActivity, Icons.Kind.EDIT, p.ink, 18f))
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
        })
        topBar.addView(editBtn)
        root.addView(topBar)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), Ui.bottomSafe(this@DetailActivity) + dp(28))
        }
        scroll.addView(content)
        root.addView(scroll)

        setContentView(root)
        Ui.setupEdgeToEdge(this, p)
    }

    override fun onResume() {
        super.onResume()
        p = Ui.palette(this)
        Ui.setupEdgeToEdge(this, p)
        render()
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        activeDialog = null
        db.close()
        super.onDestroy()
    }

    private fun render() {
        content.removeAllViews()
        val t = db.taskById(taskId)
        if (t == null) {
            finish()
            return
        }

        val today = Prefs.today(this)
        val todayEntry = db.entryForTaskDate(t.id, Plan.fmt(today))
        val totals = db.doneTotals()
        val totalDone = totals[t.id] ?: 0.0
        val counts = db.taskDayCounts(t.id)
        val history = db.entriesForTask(t.id, 60)
        val sessions = if (t.type == "time") db.sessionsForTask(t.id, 15) else emptyList()
        val tagCol = Ui.tagColor(p, t.accentTag)

        // 1. 头部总览卡
        val headCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(this@DetailActivity, p, 22f)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            elevation = if (p.isDark) 0f else Ui.dpF(this@DetailActivity, 2f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(14)
            }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(View(this).apply {
            background = Ui.rounded(tagCol, Ui.dpF(this@DetailActivity, 4f))
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(18)).apply { marginEnd = dp(8) }
        })
        titleRow.addView(TextView(this).apply {
            text = t.name
            Ui.styleTitle(this, p)
            if (!t.enabled) setTextColor(p.muted)
        })
        infoCol.addView(titleRow)

        val metaParts = ArrayList<String>()
        metaParts.add(t.typeLabel())
        if (t.type != "once") metaParts.add(t.scheduleLabel())
        if (t.reminderTime.isNotBlank()) metaParts.add("提醒 ${t.reminderTime}")
        if (!t.enabled) metaParts.add("已停用")
        infoCol.addView(TextView(this).apply {
            text = metaParts.joinToString(" · ")
            Ui.styleCaption(this, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        })

        val todayText = if (todayEntry != null) {
            val u = if (t.unit.isBlank()) "" else " ${t.unit}"
            if (t.type == "once") {
                if (todayEntry.done >= todayEntry.target) "今天已完成" else "今天待完成"
            } else {
                "今天 ${Plan.numberText(todayEntry.done)} / ${Plan.numberText(todayEntry.target)}$u"
            }
        } else {
            "今天未上场"
        }
        infoCol.addView(TextView(this).apply {
            text = todayText
            Ui.tabular(this)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (todayEntry != null && todayEntry.done >= todayEntry.target) p.ok else p.inkSoft)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        })
        topRow.addView(infoCol)

        val todayRatio = if (todayEntry != null) Plan.taskRatio(todayEntry).toFloat() else 0f
        val ring = RingProgressView(this).apply {
            ratio = todayRatio
            trackColor = p.track
            fillColor = if (todayRatio >= 1f) p.ok else tagCol
            overColor = p.gold
            strokeWidthDp = 7.5f
            centerText = "${(todayRatio * 100).toInt()}%"
            centerTextColor = p.ink
            centerTextSizeSp = 15.5f
            layoutParams = LinearLayout.LayoutParams(dp(74), dp(74))
        }
        topRow.addView(ring)
        headCard.addView(topRow)

        if (t.longTermGoal > 0.0) {
            val lr = (totalDone / t.longTermGoal).toFloat()
            val u = if (t.unit.isBlank()) "" else " ${t.unit}"
            headCard.addView(View(this).apply {
                setBackgroundColor(p.divider)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    topMargin = dp(14); bottomMargin = dp(12)
                }
            })
            val lRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            lRow.addView(TextView(this).apply {
                text = "长期累计 ${Plan.numberText(totalDone)} / ${Plan.numberText(t.longTermGoal)}$u"
                Ui.styleCaption(this, p)
                Ui.tabular(this)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            lRow.addView(TextView(this).apply {
                text = "${(lr * 100).toInt()}%"
                Ui.tabular(this)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(p.gold)
            })
            headCard.addView(lRow)
            headCard.addView(BarView(this).apply {
                ratio = lr
                trackColor = p.track
                fillColor = p.gold
                overColor = p.gold
                thicknessDp = 6f
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).apply {
                    topMargin = dp(6)
                }
            })
        }
        content.addView(headCard)

        // 2. 三格 KPI
        val kpiRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val uSuffix = if (t.unit.isBlank()) "" else " ${t.unit}"
        kpiRow.addView(kpiTile("有记录", "${counts.first} 天", p.ink, false))
        kpiRow.addView(kpiTile("已达标", "${counts.second} 天", p.ok, true))
        kpiRow.addView(kpiTile("总累计", "${Plan.numberText(totalDone)}$uSuffix", p.gold, true))
        content.addView(kpiRow)

        // 3. 快捷操作条：补记历史 / 专注计时（时长类）
        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        actionBar.addView(pillAction(Icons.Kind.CALENDAR, "补记历史日期", p.accent, p.accentSoft, false) {
            askBackfillDate(t)
        })
        if (t.type == "time") {
            actionBar.addView(pillAction(Icons.Kind.TIMER, "开启专注计时", p.ok, p.okSoft, true) {
                startActivity(Intent(this@DetailActivity, TimerActivity::class.java).apply {
                    putExtra(TimerActivity.EXTRA_TASK_ID, t.id)
                    putExtra(TimerActivity.EXTRA_TASK_NAME, t.name)
                    putExtra(TimerActivity.EXTRA_DATE, Plan.fmt(today))
                })
            })
        }
        content.addView(actionBar)

        // 4. 专注计时记录（仅时长类且有记录）
        if (sessions.isNotEmpty()) {
            content.addView(sectionHeader("专注计时记录"))
            val sCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardSurface(this@DetailActivity, p, 18f)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(16) }
            }
            val tf = DateTimeFormatter.ofPattern("HH:mm")
            sessions.forEachIndexed { idx, s ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(10), 0, dp(10))
                }
                val startClock = try {
                    Instant.ofEpochMilli(s.startedAt).atZone(ZoneId.systemDefault()).format(tf)
                } catch (_: Exception) {
                    ""
                }
                val modeName = if (s.mode == "up") "正向" else "番茄"
                row.addView(TextView(this).apply {
                    text = "${s.date}  $startClock · $modeName"
                    Ui.styleCaption(this, p)
                    Ui.tabular(this)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                val mins = kotlin.math.round((s.durationSec / 60.0) * 10.0) / 10.0
                row.addView(TextView(this).apply {
                    text = "${Plan.numberText(mins)} 分钟"
                    Ui.tabular(this)
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(p.ink)
                })
                sCard.addView(row)
                if (idx < sessions.lastIndex) {
                    sCard.addView(View(this).apply {
                        setBackgroundColor(p.divider)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                    })
                }
            }
            content.addView(sCard)
        }

        // 5. 最近 60 条历史
        content.addView(sectionHeader("最近记录（点任意行可修改）"))
        val hCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(this@DetailActivity, p, 18f)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(18) }
        }
        if (history.isEmpty()) {
            hCard.addView(TextView(this).apply {
                text = "还没有记录，点上方「补记历史日期」可随时补充。"
                Ui.styleCaption(this, p)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(22), dp(8), dp(22))
            })
        } else {
            history.forEachIndexed { idx, e ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(11), 0, dp(11))
                    setOnClickListener { askEditHistoryEntry(t, e) }
                }
                row.addView(TextView(this).apply {
                    text = e.date
                    Ui.tabular(this)
                    textSize = 14f
                    setTextColor(p.ink)
                    layoutParams = LinearLayout.LayoutParams(dp(98), ViewGroup.LayoutParams.WRAP_CONTENT)
                })
                val (stLabel, stColor, stBg) = when (e.status) {
                    "done" -> Triple(if (e.done > e.target) "超额" else "达标", if (e.done > e.target) p.gold else p.ok, if (e.done > e.target) p.goldSoft else p.okSoft)
                    "failed" -> Triple("未完", p.danger, p.dangerSoft)
                    "voided" -> Triple("作废", p.mutedSoft, p.mutedBg)
                    else -> Triple("进行中", p.accent, p.accentSoft)
                }
                row.addView(TextView(this).apply {
                    text = stLabel
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(stColor)
                    background = Ui.rounded(stBg, Ui.dpF(this@DetailActivity, 8f))
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                })
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
                row.addView(TextView(this).apply {
                    text = "${Plan.numberText(e.done)} / ${Plan.numberText(e.target)}$uSuffix"
                    Ui.tabular(this)
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (e.status == "voided") p.mutedSoft else p.inkSoft)
                })
                hCard.addView(row)
                if (idx < history.lastIndex) {
                    hCard.addView(View(this).apply {
                        setBackgroundColor(p.divider)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                    })
                }
            }
        }
        content.addView(hCard)

        // 6. 底部删除按钮
        content.addView(TextView(this).apply {
            text = "删除这个目标"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.danger)
            gravity = Gravity.CENTER
            background = Ui.rippleOn(
                Ui.stroke(p.dangerSoft, p.cardStroke, dp(1).coerceAtLeast(1), Ui.dpF(this@DetailActivity, 16f)),
                p.ripple,
                Ui.dpF(this@DetailActivity, 16f)
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { confirmDelete(t) }
        })
    }

    private fun kpiTile(label: String, value: String, valueColor: Int, hasLeftMargin: Boolean): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardSurface(this@DetailActivity, p, 16f)
            setPadding(dp(10), dp(14), dp(10), dp(14))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (hasLeftMargin) marginStart = dp(8)
            }
            addView(TextView(this@DetailActivity).apply {
                text = value
                Ui.tabular(this)
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(valueColor)
                Ui.singleLineEnd(this)
            })
            addView(TextView(this@DetailActivity).apply {
                text = label
                Ui.styleCaption(this, p)
                textSize = 11.5f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            })
        }

    private fun pillAction(
        icon: Icons.Kind,
        label: String,
        fg: Int,
        bg: Int,
        hasLeftMargin: Boolean,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = Ui.rippleOn(Ui.rounded(bg, Ui.dpF(this@DetailActivity, 14f)), p.ripple, Ui.dpF(this@DetailActivity, 14f))
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (hasLeftMargin) marginStart = dp(10)
        }
        Ui.attachPressScale(this, 0.96f)
        setOnClickListener { onClick() }
        addView(ImageView(this@DetailActivity).apply {
            setImageDrawable(Icons.drawable(this@DetailActivity, icon, fg, 17f))
            layoutParams = LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginEnd = dp(7) }
        })
        addView(TextView(this@DetailActivity).apply {
            text = label
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(fg)
        })
    }

    private fun sectionHeader(title: String): TextView = TextView(this).apply {
        text = title
        Ui.styleSection(this, p)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8); marginStart = dp(4) }
    }

    private fun askBackfillDate(t: Task) {
        val today = Prefs.today(this)
        val dpDlg = DatePickerDialog(
            this,
            Ui.dialogTheme(this),
            { _, year, month, dayOfMonth ->
                val picked = LocalDate.of(year, month + 1, dayOfMonth)
                val entry = Plan.ensureEntryForTaskDate(db, t, picked)
                askEditHistoryEntry(t, entry)
            },
            today.year,
            today.monthValue - 1,
            today.dayOfMonth
        )
        dpDlg.datePicker.maxDate = System.currentTimeMillis()
        activeDialog?.dismiss()
        activeDialog = dpDlg
        dpDlg.show()
    }

    private fun askEditHistoryEntry(t: Task, e: Entry) {
        if (t.type == "once") {
            activeDialog?.dismiss()
            activeDialog = AlertDialog.Builder(this, Ui.dialogTheme(this))
                .setTitle("${e.date} · ${t.name}")
                .setMessage("选择这一天的状态：")
                .setPositiveButton("标记完成") { _, _ ->
                    Plan.setEntryDone(db, e.id, e.target.coerceAtLeast(1.0))
                    render()
                }
                .setNeutralButton("设为未完成") { _, _ ->
                    Plan.setEntryDone(db, e.id, 0.0)
                    render()
                }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(Plan.numberText(e.done))
            setSelection(text.length)
            hint = "当天完成量（目标 ${Plan.numberText(e.target)}）"
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(input)
        }
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this, Ui.dialogTheme(this))
            .setTitle("${e.date} · 补记 / 修改")
            .setView(wrap)
            .setPositiveButton("保存") { _, _ ->
                val v = input.text.toString().trim().toDoubleOrNull()
                if (v != null && v >= 0.0) {
                    Plan.setEntryDone(db, e.id, v)
                    Toast.makeText(this, "已更新 ${e.date} 记录", Toast.LENGTH_SHORT).show()
                    render()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDelete(t: Task) {
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this, Ui.dialogTheme(this))
            .setTitle("删除「${t.name}」？")
            .setMessage("该目标的全部历史打卡与计时记录都会一并删除，无法撤销。")
            .setPositiveButton("删除") { _, _ ->
                db.deleteTask(t.id)
                Reminder.rescheduleAll(this)
                finish()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())
}
