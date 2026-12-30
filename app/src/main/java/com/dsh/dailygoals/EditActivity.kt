package com.dsh.dailygoals

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * 新建 / 编辑目标表单（v0.5.0 Neon 精修版）：
 * - 修复原版 once 隐藏字段被误校验的 Bug
 * - 新增「每月固定几号（1–31）」日历格选择（小月月末自动兜底）
 * - 新增「快捷记录步进」「单任务独立提醒」「卡片强调色标签」
 * - 完整 onDestroy 关闭 db 与弹窗，无泄漏
 */
class EditActivity : Activity() {

    private lateinit var db: AppDb
    private lateinit var p: Ui.Palette
    private var existing: Task? = null
    private var activeDialog: AlertDialog? = null

    private lateinit var nameEt: EditText
    private lateinit var unitEt: EditText
    private lateinit var targetEt: EditText
    private lateinit var weightEt: EditText
    private lateinit var quickStepsEt: EditText
    private lateinit var intervalEt: EditText
    private lateinit var anchorEt: EditText
    private lateinit var longGoalEt: EditText
    private lateinit var enabledCheck: CheckBox

    private lateinit var typeSegBox: LinearLayout
    private lateinit var scheduleSegBox: LinearLayout
    private lateinit var targetBox: LinearLayout
    private lateinit var quickBox: LinearLayout
    private lateinit var scheduleCard: LinearLayout
    private lateinit var weekdaysBox: LinearLayout
    private lateinit var intervalBox: LinearLayout
    private lateinit var monthlyBox: LinearLayout
    private lateinit var reminderValueTv: TextView
    private lateinit var reminderClearBtn: TextView
    private lateinit var tagRow: LinearLayout

    private val weekdayButtons = ArrayList<TextView>()
    private val monthDayButtons = ArrayList<TextView>()

    private var selectedType: String = "count"      // count / time / once
    private var selectedSchedule: String = "daily"  // daily / weekdays / interval / monthly
    private var weekdaysMask: Int = 0
    private var monthDaysMask: Int = 0
    private var reminderTime: String = ""           // "" or "HH:mm"
    private var accentTag: String = "ink"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this)
        p = Ui.palette(this)

        val id = intent.getLongExtra("task_id", 0L)
        existing = if (id > 0L) db.taskById(id) else null
        val t = existing

        selectedType = t?.type ?: "count"
        selectedSchedule = t?.schedule ?: "daily"
        weekdaysMask = t?.weekdaysMask ?: 0
        monthDaysMask = t?.monthDaysMask ?: 0
        reminderTime = t?.reminderTime ?: ""
        accentTag = if (t?.accentTag.isNullOrBlank()) "ink" else t!!.accentTag

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.paper)
        }

        // 顶栏
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(p.paper)
            setPadding(dp(16), Ui.topSafe(this@EditActivity), dp(16), dp(10))
        }
        val back = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            background = Ui.rippleOn(Ui.cardSurface(this@EditActivity, p, 20f), p.ripple, Ui.dpF(this@EditActivity, 20f))
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { finish() }
        }
        back.addView(ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@EditActivity, Icons.Kind.ARROW_BACK, p.ink, 20f))
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        })
        topBar.addView(back)

        topBar.addView(TextView(this).apply {
            text = if (t == null) "新目标" else "编辑目标"
            Ui.styleTitle(this, p)
            setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val topSave = TextView(this).apply {
            text = "保存"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.onAccent)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(9), dp(18), dp(9))
            background = Ui.ripple(this@EditActivity, p.accent, 14f, p.ripple)
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { save() }
        }
        topBar.addView(topSave)
        root.addView(topBar)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(36))
        }

        // ---- 卡片 1：基础信息 ----
        val baseCard = sectionCard("基础信息")
        nameEt = makeInput("比如：背单词、阅读、俯卧撑", InputType.TYPE_CLASS_TEXT, t?.name ?: "")
        addLabeled(baseCard, "目标名称", nameEt)

        // 卡片主题色点
        tagRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }
        addLabeled(baseCard, "卡片标识色", tagRow)
        rebuildTagRow()

        // 类型分段控件
        typeSegBox = makeSegmentContainer()
        addLabeled(baseCard, "目标类型", typeSegBox)

        val rowTwo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        unitEt = makeInput("个 / 页 / 分钟", InputType.TYPE_CLASS_TEXT, t?.unit ?: "")
        weightEt = makeInput("1", InputType.TYPE_CLASS_NUMBER, (t?.weight ?: 1).toString())
        Ui.tabular(weightEt)

        val unitCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                marginEnd = dp(8)
            }
        }
        addLabeled(unitCol, "单位（选填）", unitEt)
        val weightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f).apply {
                marginStart = dp(8)
            }
        }
        addLabeled(weightCol, "权重", weightEt)
        rowTwo.addView(unitCol)
        rowTwo.addView(weightCol)
        baseCard.addView(rowTwo)

        targetBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        targetEt = makeInput(
            "比如 30",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            if (t == null) "" else Plan.numberText(t.dailyTarget)
        )
        Ui.tabular(targetEt)
        addLabeled(targetBox, "每次份量（时长类填分钟）", targetEt)
        baseCard.addView(targetBox)

        quickBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        quickStepsEt = makeInput("留空自动智能推荐，如：1, 5, 10", InputType.TYPE_CLASS_TEXT, t?.quickSteps ?: "")
        Ui.tabular(quickStepsEt)
        addLabeled(quickBox, "快捷加减步进（逗号隔开，最多 3 档）", quickStepsEt)
        baseCard.addView(quickBox)

        form.addView(baseCard)

        // ---- 卡片 2：出现周期 ----
        scheduleCard = sectionCard("出现周期")
        scheduleSegBox = makeSegmentContainer()
        scheduleCard.addView(scheduleSegBox)

        // 每周固定几天
        weekdaysBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        weekdaysBox.addView(TextView(this).apply {
            text = "选择每周哪几天上场"
            Ui.styleCaption(this, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        })
        weekdaysBox.addView(buildWeekdayRow())
        scheduleCard.addView(weekdaysBox)

        // 每 N 天一次
        intervalBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        intervalEt = makeInput("2", InputType.TYPE_CLASS_NUMBER, (t?.intervalDays ?: 2).toString())
        Ui.tabular(intervalEt)
        addLabeled(intervalBox, "每隔几天出现一次", intervalEt)
        anchorEt = makeInput(
            "yyyy-MM-dd",
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE,
            t?.anchorDate?.takeIf { it.isNotBlank() } ?: Plan.fmt(Prefs.today(this))
        )
        Ui.tabular(anchorEt)
        addLabeled(intervalBox, "起始参考日（yyyy-MM-dd）", anchorEt)
        scheduleCard.addView(intervalBox)

        // 每月固定几号（1–31）
        monthlyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        monthlyBox.addView(TextView(this).apply {
            text = "点选每月几号出现（遇小月无该日自动落在月末）"
            Ui.styleCaption(this, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        })
        monthlyBox.addView(buildMonthDayGrid())
        scheduleCard.addView(monthlyBox)

        form.addView(scheduleCard)

        // ---- 卡片 3：提醒、长期目标与状态 ----
        val extraCard = sectionCard("独立提醒与长期目标")

        val remindRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleOn(Ui.subtleSurface(this@EditActivity, p, 14f), p.ripple, Ui.dpF(this@EditActivity, 14f))
            setPadding(dp(14), dp(13), dp(14), dp(13))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            Ui.attachPressScale(this, 0.97f)
            setOnClickListener { pickTaskReminderTime() }
        }
        remindRow.addView(ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@EditActivity, Icons.Kind.BELL, p.accent, 18f))
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) }
        })
        val rCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        rCol.addView(TextView(this).apply {
            text = "单任务独立提醒"
            textSize = 14.5f
            setTextColor(p.ink)
            setTypeface(null, Typeface.BOLD)
        })
        reminderValueTv = TextView(this).apply {
            Ui.styleCaption(this, p)
            Ui.tabular(this)
        }
        rCol.addView(reminderValueTv)
        remindRow.addView(rCol)

        reminderClearBtn = TextView(this).apply {
            text = "清除"
            textSize = 12.5f
            setTextColor(p.danger)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = Ui.ripple(this@EditActivity, p.dangerSoft, 10f, p.ripple)
            setOnClickListener {
                reminderTime = ""
                refreshReminderUi()
            }
        }
        remindRow.addView(reminderClearBtn)
        extraCard.addView(remindRow)

        longGoalEt = makeInput(
            "留空表示不设长期总目标",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            if (t == null || t.longTermGoal <= 0.0) "" else Plan.numberText(t.longTermGoal)
        )
        Ui.tabular(longGoalEt)
        addLabeled(extraCard, "长期累计总目标（选填）", longGoalEt)

        enabledCheck = CheckBox(this).apply {
            text = "启用这个目标（关闭后会收纳到「今天不出场」）"
            textSize = 14f
            setTextColor(p.inkSoft)
            isChecked = t?.enabled ?: true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }
        extraCard.addView(enabledCheck)
        form.addView(extraCard)

        // 底部大保存按钮
        val saveBtn = TextView(this).apply {
            text = if (t == null) "创建目标" else "保存修改"
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.onAccent)
            gravity = Gravity.CENTER
            background = Ui.ripple(this@EditActivity, p.accent, 18f, p.ripple)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply { topMargin = dp(6) }
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { save() }
        }
        form.addView(saveBtn)

        if (t != null) {
            val delBtn = TextView(this).apply {
                text = "删除这个目标"
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(p.danger)
                gravity = Gravity.CENTER
                background = Ui.rippleOn(
                    Ui.stroke(p.dangerSoft, p.cardStroke, dp(1).coerceAtLeast(1), Ui.dpF(this@EditActivity, 16f)),
                    p.ripple,
                    Ui.dpF(this@EditActivity, 16f)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply { topMargin = dp(10) }
                Ui.attachPressScale(this, 0.96f)
                setOnClickListener { confirmDelete(t) }
            }
            form.addView(delBtn)
        }

        scroll.addView(form)
        root.addView(scroll)

        setContentView(root)
        Ui.setupEdgeToEdge(this, p)
        Ui.imePadding(root, dp(4))

        rebuildTypeSegments()
        rebuildScheduleSegments()
        syncVisibility()
        refreshReminderUi()
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        activeDialog = null
        db.close()
        super.onDestroy()
    }

    private fun sectionCard(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(this@EditActivity, p, 20f)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            elevation = if (p.isDark) 0f else Ui.dpF(this@EditActivity, 1.5f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        card.addView(TextView(this).apply {
            text = title
            Ui.styleSection(this, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        })
        return card
    }

    private fun addLabeled(parent: LinearLayout, label: String, view: View) {
        parent.addView(TextView(this).apply {
            text = label
            Ui.styleCaption(this, p)
            setTextColor(p.muted)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        })
        val lp = (view.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(12)
        view.layoutParams = lp
        parent.addView(view)
    }

    private fun makeInput(hintText: String, inputType: Int, value: String): EditText = EditText(this).apply {
        this.hint = hintText
        this.inputType = inputType
        textSize = 15f
        setTextColor(p.ink)
        setHintTextColor(p.mutedSoft)
        setText(value)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = Ui.stroke(p.cardSubtle, p.cardStroke, dp(1).coerceAtLeast(1), Ui.dpF(this@EditActivity, 14f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun makeSegmentContainer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = Ui.rounded(p.mutedBg, Ui.dpF(this@EditActivity, 14f))
        setPadding(dp(4), dp(4), dp(4), dp(4))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun rebuildTagRow() {
        tagRow.removeAllViews()
        Ui.TAG_KEYS.forEachIndexed { i, key ->
            val selected = accentTag == key
            val col = Ui.tagColor(p, key)
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = if (selected) {
                    Ui.stroke(Ui.tagSoft(p, key), col, dp(1.5f.toInt()).coerceAtLeast(dp(1)), Ui.dpF(this@EditActivity, 12f))
                } else {
                    Ui.subtleSurface(this@EditActivity, p, 12f)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    accentTag = key
                    Ui.hapticTick(this)
                    rebuildTagRow()
                }
            }
            wrap.addView(View(this).apply {
                background = Ui.rounded(col, Ui.dpF(this@EditActivity, 5f))
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(5) }
            })
            if (selected) {
                wrap.addView(TextView(this).apply {
                    text = Ui.TAG_NAMES[i]
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(col)
                })
            }
            tagRow.addView(wrap)
        }
    }

    private fun rebuildTypeSegments() {
        typeSegBox.removeAllViews()
        val items = listOf("count" to "计数类", "time" to "时长(分)", "once" to "一次性")
        for ((key, label) in items) {
            val active = selectedType == key
            typeSegBox.addView(TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13.5f
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active) p.ink else p.muted)
                background = if (active) Ui.rounded(p.card, Ui.dpF(this@EditActivity, 10f)) else null
                elevation = if (active && !p.isDark) Ui.dpF(this@EditActivity, 1.5f) else 0f
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
                setOnClickListener {
                    selectedType = key
                    if (key == "time" && unitEt.text.isNullOrBlank()) {
                        unitEt.setText("分钟")
                    }
                    Ui.hapticTick(this)
                    rebuildTypeSegments()
                    syncVisibility()
                }
            })
        }
    }

    private fun rebuildScheduleSegments() {
        scheduleSegBox.removeAllViews()
        val items = listOf("daily" to "每天", "weekdays" to "每周", "interval" to "间隔", "monthly" to "每月")
        for ((key, label) in items) {
            val active = selectedSchedule == key
            scheduleSegBox.addView(TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13f
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active) p.ink else p.muted)
                background = if (active) Ui.rounded(p.card, Ui.dpF(this@EditActivity, 10f)) else null
                elevation = if (active && !p.isDark) Ui.dpF(this@EditActivity, 1.5f) else 0f
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
                setOnClickListener {
                    selectedSchedule = key
                    Ui.hapticTick(this)
                    rebuildScheduleSegments()
                    syncVisibility()
                }
            })
        }
    }

    private fun buildWeekdayRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        weekdayButtons.clear()
        val names = arrayOf("一", "二", "三", "四", "五", "六", "日")
        for (i in 0..6) {
            val btn = TextView(this).apply {
                text = names[i]
                gravity = Gravity.CENTER
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    if (i > 0) marginStart = dp(6)
                }
                setOnClickListener {
                    weekdaysMask = weekdaysMask xor (1 shl i)
                    Ui.hapticTick(this)
                    paintWeekdays()
                }
            }
            weekdayButtons.add(btn)
            row.addView(btn)
        }
        paintWeekdays()
        return row
    }

    private fun paintWeekdays() {
        weekdayButtons.forEachIndexed { i, btn ->
            val on = (weekdaysMask and (1 shl i)) != 0
            btn.setTextColor(if (on) p.onAccent else p.inkSoft)
            btn.background = if (on) {
                Ui.rounded(p.accent, Ui.dpF(this, 12f))
            } else {
                Ui.subtleSurface(this, p, 12f)
            }
        }
    }

    private fun buildMonthDayGrid(): LinearLayout {
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        monthDayButtons.clear()
        var day = 1
        while (day <= 31) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (day > 1) topMargin = dp(6) }
            }
            for (c in 0 until 7) {
                if (day <= 31) {
                    val d = day
                    val btn = TextView(this).apply {
                        text = d.toString()
                        Ui.tabular(this)
                        gravity = Gravity.CENTER
                        textSize = 12.5f
                        setTypeface(null, Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                            if (c > 0) marginStart = dp(5)
                        }
                        setOnClickListener {
                            monthDaysMask = monthDaysMask xor (1 shl (d - 1))
                            Ui.hapticTick(this)
                            paintMonthDays()
                        }
                    }
                    monthDayButtons.add(btn)
                    row.addView(btn)
                    day++
                } else {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                            if (c > 0) marginStart = dp(5)
                        }
                    })
                }
            }
            grid.addView(row)
        }
        paintMonthDays()
        return grid
    }

    private fun paintMonthDays() {
        monthDayButtons.forEachIndexed { i, btn ->
            val on = (monthDaysMask and (1 shl i)) != 0
            btn.setTextColor(if (on) p.onAccent else p.inkSoft)
            btn.background = if (on) {
                Ui.rounded(p.accent, Ui.dpF(this, 10f))
            } else {
                Ui.subtleSurface(this, p, 10f)
            }
        }
    }

    private fun syncVisibility() {
        val isOnce = selectedType == "once"
        targetBox.visibility = if (isOnce) View.GONE else View.VISIBLE
        quickBox.visibility = if (isOnce) View.GONE else View.VISIBLE
        scheduleCard.visibility = if (isOnce) View.GONE else View.VISIBLE
        if (!isOnce) {
            weekdaysBox.visibility = if (selectedSchedule == "weekdays") View.VISIBLE else View.GONE
            intervalBox.visibility = if (selectedSchedule == "interval") View.VISIBLE else View.GONE
            monthlyBox.visibility = if (selectedSchedule == "monthly") View.VISIBLE else View.GONE
        }
    }

    private fun refreshReminderUi() {
        if (reminderTime.isBlank()) {
            reminderValueTv.text = "未开启（点击设置到点提醒与通知栏快捷打卡）"
            reminderClearBtn.visibility = View.GONE
        } else {
            val hm = Reminder.parseHHmm(reminderTime)
            val cd = if (hm != null) " · ${Reminder.countdownTo(hm.first, hm.second)}" else ""
            reminderValueTv.text = "每天 $reminderTime$cd"
            reminderClearBtn.visibility = View.VISIBLE
        }
    }

    private fun pickTaskReminderTime() {
        val cur = Reminder.parseHHmm(reminderTime) ?: (20 to 0)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(14), dp(20), dp(4))
        }
        val cdTv = TextView(this).apply {
            Ui.styleCaption(this, p)
            Ui.tabular(this)
            text = Reminder.countdownTo(cur.first, cur.second)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val hPick = NumberPicker(this).apply {
            minValue = 0; maxValue = 23; value = cur.first
            setFormatter { String.format("%02d", it) }
        }
        val colon = TextView(this).apply {
            text = ":"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            setPadding(dp(12), 0, dp(12), 0)
        }
        val mPick = NumberPicker(this).apply {
            minValue = 0; maxValue = 59; value = cur.second
            setFormatter { String.format("%02d", it) }
        }
        val updateCd = NumberPicker.OnValueChangeListener { _, _, _ ->
            cdTv.text = Reminder.countdownTo(hPick.value, mPick.value)
        }
        hPick.setOnValueChangedListener(updateCd)
        mPick.setOnValueChangedListener(updateCd)
        row.addView(hPick); row.addView(colon); row.addView(mPick)
        box.addView(cdTv); box.addView(row)

        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this, Ui.dialogTheme(this))
            .setTitle("单任务提醒时间")
            .setView(box)
            .setPositiveButton("确定") { _, _ ->
                reminderTime = String.format("%02d:%02d", hPick.value, mPick.value)
                refreshReminderUi()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun save() {
        val name = nameEt.text.toString().trim()
        if (name.isEmpty()) {
            toast("先给目标起个名字")
            nameEt.requestFocus()
            return
        }

        val isOnce = selectedType == "once"
        val dailyTarget = if (isOnce) {
            1.0
        } else {
            val v = targetEt.text.toString().trim().toDoubleOrNull()
            if (v == null || v <= 0.0) {
                toast("每次份量需要大于 0")
                targetEt.requestFocus()
                return
            }
            v
        }

        val weight = (weightEt.text.toString().trim().toIntOrNull() ?: 1).coerceAtLeast(1)

        // 修复旧版 Bug：一次性任务直接忽略隐藏的周期字段校验，固定归档为 daily
        val schedule = if (isOnce) "daily" else selectedSchedule
        var intervalDays = 2
        var anchorDate = ""
        if (!isOnce) {
            when (schedule) {
                "weekdays" -> {
                    if (weekdaysMask == 0) {
                        toast("每周模式至少选一天")
                        return
                    }
                }
                "interval" -> {
                    intervalDays = intervalEt.text.toString().trim().toIntOrNull() ?: 0
                    if (intervalDays < 1) {
                        toast("间隔天数至少为 1")
                        intervalEt.requestFocus()
                        return
                    }
                    anchorDate = anchorEt.text.toString().trim()
                    if (anchorDate.isNotEmpty()) {
                        try {
                            Plan.parse(anchorDate)
                        } catch (_: Exception) {
                            toast("起始日期格式应为 yyyy-MM-dd")
                            anchorEt.requestFocus()
                            return
                        }
                    } else {
                        anchorDate = Plan.fmt(Prefs.today(this))
                    }
                }
                "monthly" -> {
                    if (monthDaysMask == 0) {
                        toast("每月模式至少选一个日期")
                        return
                    }
                }
            }
        }

        val quickRaw = if (isOnce) "" else quickStepsEt.text.toString().trim()
            .replace('，', ',')
            .split(',')
            .mapNotNull { it.trim().toDoubleOrNull()?.takeIf { n -> n > 0.0 } }
            .distinct()
            .take(3)
            .joinToString(",") { Plan.numberText(it) }

        val longGoal = longGoalEt.text.toString().trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 0.0
        val unit = unitEt.text.toString().trim()

        val old = existing
        val task = if (old == null) {
            Task(
                name = name,
                unit = unit,
                type = selectedType,
                dailyTarget = dailyTarget,
                weight = weight,
                schedule = schedule,
                weekdaysMask = if (schedule == "weekdays") weekdaysMask else 0,
                intervalDays = intervalDays,
                anchorDate = anchorDate,
                monthDaysMask = if (schedule == "monthly") monthDaysMask else 0,
                longTermGoal = longGoal,
                enabled = enabledCheck.isChecked,
                sortOrder = db.maxSortOrder() + 1,
                quickSteps = quickRaw,
                reminderTime = reminderTime,
                accentTag = accentTag
            )
        } else {
            old.copy(
                name = name,
                unit = unit,
                type = selectedType,
                dailyTarget = dailyTarget,
                weight = weight,
                schedule = schedule,
                weekdaysMask = if (schedule == "weekdays") weekdaysMask else 0,
                intervalDays = intervalDays,
                anchorDate = anchorDate,
                monthDaysMask = if (schedule == "monthly") monthDaysMask else 0,
                longTermGoal = longGoal,
                enabled = enabledCheck.isChecked,
                quickSteps = quickRaw,
                reminderTime = reminderTime,
                accentTag = accentTag
            )
        }

        if (old == null) db.insertTask(task) else db.updateTask(task)
        Reminder.rescheduleAll(this)
        Ui.hapticConfirm(nameEt)
        finish()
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

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())
}
