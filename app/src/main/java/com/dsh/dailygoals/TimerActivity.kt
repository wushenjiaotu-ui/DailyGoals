package com.dsh.dailygoals

import android.app.Activity
import android.app.AlertDialog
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
import android.widget.TextView
import android.widget.Toast

/**
 * 专注计时全屏页面：支持正向计时与倒计时（15 / 25 / 45 / 60 分钟或自定义），
 * 由 TimerService 前台服务驱动，锁屏或切出 App 依然精准不丢秒。
 */
class TimerActivity : Activity() {

    companion object {
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_TASK_NAME = "task_name"
        const val EXTRA_DATE = "date"
    }

    private lateinit var p: Ui.Palette
    private var taskId: Long = 0L
    private var taskName: String = "专注计时"
    private var dateStr: String = ""

    private var selectedMode: String = "pomodoro" // "up" | "pomodoro"
    private var selectedMinutes: Int = 25

    private lateinit var ring: RingProgressView
    private lateinit var statusLabel: TextView
    private lateinit var modeBar: LinearLayout
    private lateinit var presetRow: LinearLayout
    private lateinit var primaryBtn: TextView
    private lateinit var finishBtn: TextView
    private lateinit var discardBtn: TextView
    private var activeDialog: AlertDialog? = null

    private val listener: (TimerService.Snapshot) -> Unit = { snap ->
        renderSnapshot(snap)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)

        val current = TimerService.current()
        taskId = intent.getLongExtra(EXTRA_TASK_ID, if (current.active) current.taskId else 0L)
        taskName = intent.getStringExtra(EXTRA_TASK_NAME)
            ?: (if (current.active) current.taskName else "专注计时")
        dateStr = intent.getStringExtra(EXTRA_DATE)
            ?: (if (current.active && current.dateStr.isNotBlank()) current.dateStr else Plan.fmt(Prefs.today(this)))

        if (current.active && current.taskId == taskId) {
            selectedMode = if (current.mode == "up") "up" else "pomodoro"
            if (current.targetSec > 0) selectedMinutes = (current.targetSec / 60).coerceAtLeast(1)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.paper)
            setPadding(dp(20), Ui.topSafe(this@TimerActivity), dp(20), Ui.bottomSafe(this@TimerActivity) + dp(16))
        }

        // 顶栏
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val backBtn = makeIconButton(Icons.Kind.ARROW_BACK) { finish() }
        topBar.addView(backBtn)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = taskName
            Ui.styleTitle(this, p)
            textSize = 18f
            Ui.singleLineEnd(this)
        })
        titleCol.addView(TextView(this).apply {
            text = "专注计时 · $dateStr"
            Ui.styleCaption(this, p)
            Ui.tabular(this)
        })
        topBar.addView(titleCol)
        root.addView(topBar)

        // 模式切换（同心圆角 14dp 外 / 4dp 内距 / 10dp 内胶囊）
        modeBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(p.mutedBg, Ui.dpF(this@TimerActivity, 14f))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        }
        root.addView(modeBar)

        // 倒计时预设行
        presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        root.addView(presetRow)

        // 中央大表盘区
        val centerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        ring = RingProgressView(this).apply {
            strokeWidthDp = 12f
            trackColor = p.track
            fillColor = p.accent
            overColor = p.gold
            centerTextColor = p.ink
            centerSubColor = p.muted
            centerTextSizeSp = 44f
            centerSubSizeSp = 13f
            animate = false
            layoutParams = LinearLayout.LayoutParams(dp(248), dp(248))
        }
        centerBox.addView(ring)

        statusLabel = TextView(this).apply {
            Ui.styleCaption(this, p)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        centerBox.addView(statusLabel)
        root.addView(centerBox)

        // 底部主操作区
        primaryBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.onAccent)
            background = Ui.ripple(this@TimerActivity, p.accent, 18f, p.ripple)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(54)
            )
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { onPrimaryTap() }
        }
        root.addView(primaryBtn)

        val secondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        finishBtn = TextView(this).apply {
            text = "结束并记入进度"
            gravity = Gravity.CENTER
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ok)
            background = Ui.rippleOn(
                Ui.stroke(p.okSoft, p.ok, dp(1).coerceAtLeast(1), Ui.dpF(this@TimerActivity, 16f)),
                p.ripple,
                Ui.dpF(this@TimerActivity, 16f)
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) }
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { onFinishAndSave() }
        }
        discardBtn = TextView(this).apply {
            text = "放弃本次"
            gravity = Gravity.CENTER
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.danger)
            background = Ui.rippleOn(
                Ui.stroke(p.dangerSoft, p.cardStroke, dp(1).coerceAtLeast(1), Ui.dpF(this@TimerActivity, 16f)),
                p.ripple,
                Ui.dpF(this@TimerActivity, 16f)
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) }
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { onDiscard() }
        }
        secondaryRow.addView(finishBtn)
        secondaryRow.addView(discardBtn)
        root.addView(secondaryRow)

        setContentView(root)
        Ui.setupEdgeToEdge(this, p)

        rebuildModeAndPresets(TimerService.current())
        renderSnapshot(TimerService.current())
    }

    override fun onStart() {
        super.onStart()
        TimerService.addListener(listener)
        renderSnapshot(TimerService.current())
    }

    override fun onStop() {
        TimerService.removeListener(listener)
        super.onStop()
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        activeDialog = null
        super.onDestroy()
    }

    private fun makeIconButton(kind: Icons.Kind, onClick: () -> Unit): FrameLayout {
        val box = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            background = Ui.rippleOn(Ui.cardSurface(this@TimerActivity, p, 21f), p.ripple, Ui.dpF(this@TimerActivity, 21f))
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { onClick() }
        }
        box.addView(ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@TimerActivity, kind, p.ink, 20f))
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        })
        return box
    }

    private fun rebuildModeAndPresets(snap: TimerService.Snapshot) {
        val locked = snap.active
        modeBar.alpha = if (locked) 0.55f else 1f
        modeBar.removeAllViews()

        val modes = listOf("pomodoro" to "倒计时番茄", "up" to "正向计时")
        for ((key, label) in modes) {
            val active = selectedMode == key
            val tab = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13.5f
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active) p.ink else p.muted)
                background = if (active) Ui.rounded(p.card, Ui.dpF(this@TimerActivity, 10f)) else null
                elevation = if (active && !p.isDark) Ui.dpF(this@TimerActivity, 1.5f) else 0f
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
                isEnabled = !locked
                setOnClickListener {
                    if (!locked) {
                        selectedMode = key
                        Ui.hapticTick(this)
                        rebuildModeAndPresets(TimerService.current())
                        renderSnapshot(TimerService.current())
                    }
                }
            }
            modeBar.addView(tab)
        }

        presetRow.visibility = if (selectedMode == "pomodoro") View.VISIBLE else View.GONE
        presetRow.alpha = if (locked) 0.55f else 1f
        presetRow.removeAllViews()
        if (selectedMode == "pomodoro") {
            val presets = listOf(15, 25, 45, 60)
            for (m in presets) {
                val picked = selectedMinutes == m
                val chip = TextView(this).apply {
                    text = "${m}分"
                    Ui.tabular(this)
                    textSize = 13f
                    setTypeface(null, if (picked) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (picked) p.accent else p.muted)
                    gravity = Gravity.CENTER
                    setPadding(dp(14), dp(8), dp(14), dp(8))
                    background = if (picked) {
                        Ui.stroke(p.accentSoft, p.accent, dp(1).coerceAtLeast(1), Ui.dpF(this@TimerActivity, 12f))
                    } else {
                        Ui.cardSurface(this@TimerActivity, p, 12f)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(8) }
                    isEnabled = !locked
                    Ui.attachPressScale(this, 0.96f)
                    setOnClickListener {
                        if (!locked) {
                            selectedMinutes = m
                            rebuildModeAndPresets(TimerService.current())
                            renderSnapshot(TimerService.current())
                        }
                    }
                }
                presetRow.addView(chip)
            }
            val customChip = TextView(this).apply {
                text = "自定义"
                textSize = 13f
                setTextColor(p.inkSoft)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = Ui.cardSurface(this@TimerActivity, p, 12f)
                isEnabled = !locked
                Ui.attachPressScale(this, 0.96f)
                setOnClickListener { if (!locked) askCustomMinutes() }
            }
            presetRow.addView(customChip)
        }
    }

    private fun askCustomMinutes() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "输入分钟数（1–180）"
            setText(selectedMinutes.toString())
            setSelection(text.length)
        }
        val box = LinearLayout(this).apply {
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(input)
        }
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this, Ui.dialogTheme(this))
            .setTitle("自定义倒计时")
            .setView(box)
            .setPositiveButton("确定") { _, _ ->
                val v = input.text.toString().trim().toIntOrNull()
                if (v != null && v in 1..180) {
                    selectedMinutes = v
                    rebuildModeAndPresets(TimerService.current())
                    renderSnapshot(TimerService.current())
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun renderSnapshot(snap: TimerService.Snapshot) {
        rebuildModeAndPresets(snap)
        if (!snap.active) {
            if (selectedMode == "pomodoro") {
                ring.ratio = 1f
                ring.fillColor = p.accent
                ring.centerText = fmtClock(selectedMinutes * 60)
                ring.centerSubText = "倒计时 ${selectedMinutes} 分钟"
            } else {
                ring.ratio = 0f
                ring.fillColor = p.accent
                ring.centerText = "00:00"
                ring.centerSubText = "正向专注计时"
            }
            statusLabel.text = "锁屏或切换应用期间，通知栏持续保持精准计时"
            statusLabel.background = Ui.rounded(p.mutedBg, Ui.dpF(this, 10f))
            statusLabel.setTextColor(p.muted)
            primaryBtn.text = "开始专注"
            primaryBtn.background = Ui.ripple(this, p.accent, 18f, p.ripple)
            primaryBtn.setTextColor(p.onAccent)
            finishBtn.visibility = View.GONE
            discardBtn.visibility = View.GONE
            return
        }

        finishBtn.visibility = View.VISIBLE
        discardBtn.visibility = View.VISIBLE

        val isDown = snap.mode != "up" && snap.targetSec > 0
        if (isDown) {
            val rem = snap.targetSec - snap.elapsedSec
            if (rem >= 0) {
                ring.ratio = (snap.elapsedSec.toFloat() / snap.targetSec.toFloat()).coerceIn(0f, 1f)
                ring.fillColor = if (snap.running) p.accent else p.muted
                ring.centerText = fmtClock(rem)
                ring.centerSubText = if (snap.running) "已专注 ${fmtClock(snap.elapsedSec)}" else "已暂停"
            } else {
                ring.ratio = 1.05f
                ring.centerText = "+" + fmtClock(-rem)
                ring.centerSubText = "目标达成 · 超时专注中"
            }
        } else {
            val loop = (snap.elapsedSec % 3600) / 3600f
            ring.ratio = if (snap.elapsedSec > 0) loop.coerceAtLeast(0.02f) else 0f
            ring.fillColor = if (snap.running) p.ok else p.muted
            ring.centerText = fmtClock(snap.elapsedSec)
            ring.centerSubText = if (snap.running) "正在专注" else "已暂停"
        }

        val estMin = estimatedMinutes(snap.elapsedSec)
        statusLabel.text = if (estMin > 0.0) {
            "当前结束将记入 ${Plan.numberText(estMin)} 分钟"
        } else {
            "满 10 秒即可记入 0.5 分钟"
        }
        statusLabel.background = Ui.rounded(if (snap.running) p.okSoft else p.mutedBg, Ui.dpF(this, 10f))
        statusLabel.setTextColor(if (snap.running) p.ok else p.muted)

        primaryBtn.text = if (snap.running) "暂停" else "继续专注"
        val bg = if (snap.running) p.inkSoft else p.accent
        primaryBtn.background = Ui.ripple(this, bg, 18f, p.ripple)
        primaryBtn.setTextColor(p.onAccent)
    }

    private fun onPrimaryTap() {
        val snap = TimerService.current()
        if (!snap.active) {
            val targetSec = if (selectedMode == "pomodoro") selectedMinutes * 60 else 0
            TimerService.start(this, taskId, taskName, dateStr, selectedMode, targetSec)
            Ui.hapticConfirm(primaryBtn)
        } else {
            TimerService.togglePause(this)
            Ui.hapticTick(primaryBtn)
        }
    }

    private fun onFinishAndSave() {
        val added = TimerService.stopAndSave(this)
        Ui.hapticConfirm(finishBtn)
        val msg = if (added > 0.0) {
            "已记入 ${Plan.numberText(added)} 分钟到「$taskName」"
        } else {
            "时长不足 10 秒，未记入进度"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun onDiscard() {
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this, Ui.dialogTheme(this))
            .setTitle("放弃本次计时？")
            .setMessage("本次已计时的时长不会记入今天进度。")
            .setPositiveButton("放弃") { _, _ ->
                TimerService.discard(this)
                finish()
            }
            .setNegativeButton("继续", null)
            .show()
    }

    private fun estimatedMinutes(sec: Int): Double {
        if (sec < 10) return 0.0
        val half = kotlin.math.round((sec / 60.0) * 2.0) / 2.0
        return half.coerceAtLeast(0.5)
    }

    private fun fmtClock(sec: Int): String {
        val s = sec.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, r)
        else String.format("%02d:%02d", m, r)
    }

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())
}
