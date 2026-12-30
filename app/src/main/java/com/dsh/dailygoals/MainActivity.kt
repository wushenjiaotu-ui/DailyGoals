package com.dsh.dailygoals

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Locale

/**
 * 每日目标主界面精简壳层：
 * - 负责生命周期、状态恢复、Edge-to-Edge、三胶囊悬浮导航栏、4 秒浮动 Undo 条
 * - 协调 MainTodayTab / MainStatsTab / MainSettingsTab / MainDialogs
 * - 监听通知快捷动作广播、前台翻篇自动刷新、通知权限回调与 SAF JSON 备份读写
 */
class MainActivity : Activity() {

    companion object {
        private const val TAB_TODAY = 0
        private const val TAB_STATS = 1
        private const val TAB_SETTINGS = 2

        private const val REQ_NOTIFY_PERM = 101
        private const val REQ_EXPORT_JSON = 201
        private const val REQ_IMPORT_JSON = 202
        private const val REQ_EXPORT_LOG = 203

        private const val KEY_TAB = "state_tab"
        private const val KEY_PERIOD = "state_period"
        private const val KEY_DATE = "state_date"
        private const val KEY_OFF_DUTY = "state_off_duty"
    }

    private lateinit var db: AppDb
    private lateinit var p: Ui.Palette

    private var currentTab: Int = TAB_TODAY
    private var statsPeriod: Int = MainStatsTab.PERIOD_7
    private var selectedDate: LocalDate = LocalDate.now()
    private var lastKnownToday: LocalDate = LocalDate.now()
    private var sortMode: Boolean = false
    private var showOffDuty: Boolean = false
    private var showingStale: Boolean = false

    private var pendingImportReplace: Boolean = false

    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var navBar: LinearLayout
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var activeDialog: AlertDialog? = null
    private var undoEntryId: Long = 0L
    private var undoOldDone: Double = 0.0
    private var receiverRegistered: Boolean = false

    private val hideUndoRunnable = Runnable { hideUndoBar() }
    private val rolloverRunnable = Runnable { onRolloverReached() }

    private val dataReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Reminder.ACTION_DATA_CHANGED) {
                render()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AppDb(this)
        p = Ui.palette(this)
        Reminder.ensureChannel(this)

        val today = Prefs.today(this)
        lastKnownToday = today
        selectedDate = today

        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt(KEY_TAB, TAB_TODAY)
            statsPeriod = savedInstanceState.getInt(KEY_PERIOD, MainStatsTab.PERIOD_7)
            showOffDuty = savedInstanceState.getBoolean(KEY_OFF_DUTY, false)
            val ds = savedInstanceState.getString(KEY_DATE)
            if (!ds.isNullOrBlank()) {
                selectedDate = try {
                    Plan.parse(ds)
                } catch (_: Exception) {
                    today
                }
            }
        }

        buildRootLayout()
        Ui.setupEdgeToEdge(this, p)
        registerDataReceiver()
        Reminder.rescheduleAll(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
        outState.putInt(KEY_PERIOD, statsPeriod)
        outState.putString(KEY_DATE, Plan.fmt(selectedDate))
        outState.putBoolean(KEY_OFF_DUTY, showOffDuty)
    }

    override fun onResume() {
        super.onResume()
        val nowToday = Prefs.today(this)
        if (nowToday != lastKnownToday) {
            if (selectedDate == lastKnownToday) selectedDate = nowToday
            lastKnownToday = nowToday
        }
        if (selectedDate.isAfter(nowToday)) selectedDate = nowToday

        scheduleRolloverTimer()
        render()
        checkStaleIfNeeded(nowToday)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(rolloverRunnable)
        TodayWidgetProvider.updateAll(this)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            try {
                unregisterReceiver(dataReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        activeDialog?.dismiss()
        activeDialog = null
        db.close()
        super.onDestroy()
    }

    private fun registerDataReceiver() {
        val filter = IntentFilter(Reminder.ACTION_DATA_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(dataReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(dataReceiver, filter)
        }
        receiverRegistered = true
    }

    // ---------------- 布局骨架 ----------------

    private fun buildRootLayout() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(p.paper)
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(18),
                Ui.topSafe(this@MainActivity) + dp(4),
                dp(18),
                dp(104) + Ui.bottomSafe(this@MainActivity)
            )
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            addView(
                content,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        root.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // 4 秒悬浮 Undo 条（位于底栏上方）
        undoBar = buildUndoBar()
        val undoLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            leftMargin = dp(20)
            rightMargin = dp(20)
            bottomMargin = dp(80) + Ui.bottomSafe(this@MainActivity)
        }
        root.addView(undoBar, undoLp)

        // 三胶囊悬浮导航栏
        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.stroke(p.navBg, p.navStroke, dp(1).coerceAtLeast(1), Ui.dpF(this@MainActivity, 26f))
            elevation = Ui.dpF(this@MainActivity, 8f)
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        val navLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            leftMargin = dp(22)
            rightMargin = dp(22)
            bottomMargin = Ui.bottomSafe(this@MainActivity) + dp(8)
        }
        root.addView(navBar, navLp)

        setContentView(root)
    }

    private fun buildUndoBar(): LinearLayout {
        val bgColor = if (p.isDark) p.cardSubtle else p.ink
        val fgColor = if (p.isDark) p.ink else Color.WHITE
        val actionColor = if (p.isDark) p.gold else 0xFFF2C97D.toInt()

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.stroke(bgColor, p.cardStroke, dp(1).coerceAtLeast(1), Ui.dpF(this@MainActivity, 16f))
            elevation = Ui.dpF(this@MainActivity, 10f)
            setPadding(dp(16), dp(11), dp(12), dp(11))
            visibility = View.GONE
        }
        undoText = TextView(this).apply {
            textSize = 13.5f
            setTextColor(fgColor)
            Ui.singleLineEnd(this)
            Ui.tabular(this)
        }
        bar.addView(undoText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val undoBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = Ui.ripple(this@MainActivity, 0x00000000, 10f, 0x33FFFFFF)
            setOnClickListener { performUndo() }
        }
        val iv = ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@MainActivity, Icons.Kind.UNDO, actionColor, 15f))
        }
        val tv = TextView(this).apply {
            text = "撤销"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(actionColor)
            setPadding(dp(4), 0, 0, 0)
        }
        undoBtn.addView(iv, LinearLayout.LayoutParams(dp(15), dp(15)))
        undoBtn.addView(tv)
        bar.addView(undoBtn)
        return bar
    }

    private fun renderNavBar() {
        navBar.removeAllViews()
        val tabs = listOf(
            Triple(TAB_TODAY, "今日", Icons.Kind.TODAY),
            Triple(TAB_STATS, "统计", Icons.Kind.STATS),
            Triple(TAB_SETTINGS, "设置", Icons.Kind.SETTINGS)
        )
        for ((id, label, icon) in tabs) {
            val active = id == currentTab
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = if (active) {
                    Ui.rounded(p.navPill, Ui.dpF(this@MainActivity, 20f))
                } else {
                    Ui.ripple(this@MainActivity, 0x00000000, 20f, p.ripple)
                }
                Ui.attachPressScale(this)
                setOnClickListener {
                    if (currentTab != id) {
                        currentTab = id
                        sortMode = false
                        hideUndoBar()
                        scroll.scrollTo(0, 0)
                        render()
                    }
                }
            }
            val iv = ImageView(this).apply {
                setImageDrawable(
                    Icons.drawable(
                        this@MainActivity,
                        icon,
                        if (active) p.accent else p.muted,
                        18f,
                        active
                    )
                )
            }
            val tv = TextView(this).apply {
                text = label
                textSize = 13.5f
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active) p.accent else p.muted)
                setPadding(dp(6), 0, 0, 0)
            }
            item.addView(iv, LinearLayout.LayoutParams(dp(18), dp(18)))
            item.addView(tv)
            navBar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    // ---------------- 主渲染 ----------------

    private fun render() {
        val today = Prefs.today(this)
        if (selectedDate.isAfter(today)) selectedDate = today

        renderNavBar()
        content.removeAllViews()

        when (currentTab) {
            TAB_TODAY -> MainTodayTab.render(
                activity = this,
                parent = content,
                p = p,
                db = db,
                selectedDate = selectedDate,
                today = today,
                sortMode = sortMode,
                showOffDuty = showOffDuty,
                cb = todayCallbacks
            )
            TAB_STATS -> MainStatsTab.render(
                activity = this,
                parent = content,
                p = p,
                db = db,
                today = today,
                period = statsPeriod,
                cb = statsCallbacks
            )
            TAB_SETTINGS -> MainSettingsTab.render(
                activity = this,
                parent = content,
                p = p,
                cb = settingsCallbacks
            )
        }
    }

    // ---------------- 今日页交互 ----------------

    private val todayCallbacks = object : MainTodayTab.Callbacks {
        override fun onShiftDate(days: Long) {
            val today = Prefs.today(this@MainActivity)
            val next = selectedDate.plusDays(days)
            selectedDate = if (next.isAfter(today)) today else next
            render()
        }

        override fun onPickDate() {
            val today = Prefs.today(this@MainActivity)
            val dlg = DatePickerDialog(
                this@MainActivity,
                Ui.dialogTheme(this@MainActivity),
                { _, y, m, d ->
                    val picked = LocalDate.of(y, m + 1, d)
                    selectedDate = if (picked.isAfter(today)) today else picked
                    render()
                },
                selectedDate.year,
                selectedDate.monthValue - 1,
                selectedDate.dayOfMonth
            )
            dlg.datePicker.maxDate = System.currentTimeMillis()
            trackDialog(dlg)
            dlg.show()
        }

        override fun onBackToToday() {
            selectedDate = Prefs.today(this@MainActivity)
            render()
        }

        override fun onToggleSortMode() {
            sortMode = !sortMode
            render()
        }

        override fun onOpenGuide() {
            startActivity(Intent(this@MainActivity, GuideActivity::class.java))
        }

        override fun onOpenNewTask() {
            startActivity(Intent(this@MainActivity, EditActivity::class.java))
        }

        override fun onOpenDetail(task: Task) {
            startActivity(Intent(this@MainActivity, DetailActivity::class.java).apply {
                putExtra("task_id", task.id)
            })
        }

        override fun onOpenTimer(task: Task) {
            startActivity(Intent(this@MainActivity, TimerActivity::class.java).apply {
                putExtra(TimerActivity.EXTRA_TASK_ID, task.id)
                putExtra(TimerActivity.EXTRA_TASK_NAME, task.name)
                putExtra(TimerActivity.EXTRA_DATE, Plan.fmt(selectedDate))
            })
        }

        override fun onQuickAdjust(task: Task, entry: Entry, delta: Double) {
            val actual = if (entry.id > 0L) entry else Plan.ensureEntryForTaskDate(db, task, selectedDate)
            val res = Plan.adjustEntry(db, actual.id, delta) ?: return
            val unit = if (task.unit.isBlank()) "" else " ${task.unit}"
            val sign = if (delta >= 0) "+" else ""
            showUndoBar(res.first.id, res.second, "${task.name} $sign${Plan.numberText(delta)}$unit")
            render()
        }

        override fun onToggleOnce(task: Task, entry: Entry) {
            val actual = if (entry.id > 0L) entry else Plan.ensureEntryForTaskDate(db, task, selectedDate)
            val res = Plan.toggleOnceEntry(db, actual.id) ?: return
            val label = if (res.first.done >= res.first.target) "已完成「${task.name}」" else "已取消「${task.name}」"
            showUndoBar(res.first.id, res.second, label)
            render()
        }

        override fun onOpenRecordDialog(task: Task, entry: Entry) {
            val actual = if (entry.id > 0L) entry else Plan.ensureEntryForTaskDate(db, task, selectedDate)
            MainDialogs.showRecordDialog(
                activity = this@MainActivity,
                p = p,
                task = task,
                entry = actual,
                date = selectedDate,
                today = Prefs.today(this@MainActivity),
                onRegister = { trackDialog(it) },
                onDelta = { delta ->
                    val res = Plan.adjustEntry(db, actual.id, delta)
                    if (res != null) {
                        val sign = if (delta >= 0) "+" else ""
                        showUndoBar(res.first.id, res.second, "${task.name} $sign${Plan.numberText(delta)}")
                    }
                    render()
                },
                onSetExact = { v ->
                    val old = actual.done
                    Plan.setEntryDone(db, actual.id, v)
                    showUndoBar(actual.id, old, "${task.name} 已设为 ${Plan.numberText(v)}")
                    render()
                },
                onSetTarget = { newTarget ->
                    val latest = db.entryById(actual.id) ?: actual
                    latest.target = newTarget
                    Plan.refreshStatus(latest)
                    db.updateEntry(latest)
                    render()
                }
            )
        }

        override fun onMoveTask(taskId: Long, delta: Int) {
            val list = db.allTasks().toMutableList()
            val idx = list.indexOfFirst { it.id == taskId }
            val next = idx + delta
            if (idx < 0 || next !in list.indices) return
            val item = list.removeAt(idx)
            list.add(next, item)
            db.updateSortOrders(list.map { it.id })
            render()
        }

        override fun onToggleOffDuty() {
            showOffDuty = !showOffDuty
            render()
        }
    }

    // ---------------- 统计页交互 ----------------

    private val statsCallbacks = object : MainStatsTab.Callbacks {
        override fun onSelectPeriod(period: Int) {
            statsPeriod = period
            render()
        }

        override fun onJumpToDate(date: LocalDate) {
            selectedDate = date
            currentTab = TAB_TODAY
            scroll.scrollTo(0, 0)
            render()
        }

        override fun onOpenDetail(task: Task) {
            startActivity(Intent(this@MainActivity, DetailActivity::class.java).apply {
                putExtra("task_id", task.id)
            })
        }
    }

    // ---------------- 设置页交互 ----------------

    private val settingsCallbacks = object : MainSettingsTab.Callbacks {
        override fun onSelectTheme(mode: String) {
            Prefs.setThemeMode(this@MainActivity, mode)
            recreate()
        }

        override fun onPickRollover() {
            MainDialogs.showRolloverPickerDialog(
                activity = this@MainActivity,
                currentHour = Prefs.rolloverHour(this@MainActivity),
                currentMinute = Prefs.rolloverMinute(this@MainActivity),
                onRegister = { trackDialog(it) },
                onPicked = { h, m ->
                    Prefs.setRollover(this@MainActivity, h, m)
                    val newToday = Prefs.today(this@MainActivity)
                    lastKnownToday = newToday
                    if (selectedDate.isAfter(newToday)) selectedDate = newToday
                    scheduleRolloverTimer()
                    Reminder.rescheduleAll(this@MainActivity)
                    toast("翻篇时间已更新为 ${Prefs.rolloverText(this@MainActivity)}")
                    render()
                }
            )
        }

        override fun onAddGlobalSlot() {
            MainDialogs.showGlobalSlotDialog(
                activity = this@MainActivity,
                p = p,
                existing = null,
                onRegister = { trackDialog(it) },
                onSave = { h, m, enabled ->
                    val list = Prefs.globalReminders(this@MainActivity).toMutableList()
                    val newId = Prefs.nextGlobalSlotId(this@MainActivity)
                    list.add(GlobalSlot(newId, h, m, enabled))
                    Prefs.saveGlobalReminders(this@MainActivity, list)
                    Reminder.rescheduleAll(this@MainActivity)
                    if (enabled && !Reminder.hasNotifyPermission(this@MainActivity)) {
                        requestNotifyPermission()
                    }
                    render()
                }
            )
        }

        override fun onEditGlobalSlot(slot: GlobalSlot) {
            MainDialogs.showGlobalSlotDialog(
                activity = this@MainActivity,
                p = p,
                existing = slot,
                onRegister = { trackDialog(it) },
                onSave = { h, m, enabled ->
                    val list = Prefs.globalReminders(this@MainActivity).map {
                        if (it.id == slot.id) it.copy(hour = h, minute = m, enabled = enabled) else it
                    }
                    Prefs.saveGlobalReminders(this@MainActivity, list)
                    Reminder.rescheduleAll(this@MainActivity)
                    if (enabled && !Reminder.hasNotifyPermission(this@MainActivity)) {
                        requestNotifyPermission()
                    }
                    render()
                },
                onDelete = {
                    val list = Prefs.globalReminders(this@MainActivity).filter { it.id != slot.id }
                    Prefs.saveGlobalReminders(this@MainActivity, list)
                    Reminder.rescheduleAll(this@MainActivity)
                    toast("已删除提醒时段")
                    render()
                }
            )
        }

        override fun onToggleGlobalSlot(slot: GlobalSlot) {
            val nextEnabled = !slot.enabled
            val list = Prefs.globalReminders(this@MainActivity).map {
                if (it.id == slot.id) it.copy(enabled = nextEnabled) else it
            }
            Prefs.saveGlobalReminders(this@MainActivity, list)
            Reminder.rescheduleAll(this@MainActivity)
            if (nextEnabled && !Reminder.hasNotifyPermission(this@MainActivity)) {
                requestNotifyPermission()
            }
            render()
        }

        override fun onRequestNotifyPermission() {
            requestNotifyPermission()
        }

        override fun onAskIgnoreBattery() {
            Reminder.askIgnoreBattery(this@MainActivity)
        }

        override fun onExportBackup() {
            val name = String.format(
                Locale.US,
                "dailygoals-backup-%s.json",
                Plan.fmt(Prefs.today(this@MainActivity))
            )
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, name)
            }
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQ_EXPORT_JSON)
            } catch (_: Exception) {
                toast("无法打开系统文件选择器")
            }
        }

        override fun onImportBackup() {
            MainDialogs.showImportModeDialog(
                activity = this@MainActivity,
                onRegister = { trackDialog(it) },
                onPick = { replace ->
                    pendingImportReplace = replace
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
                    }
                    try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, REQ_IMPORT_JSON)
                    } catch (_: Exception) {
                        toast("无法打开系统文件选择器")
                    }
                }
            )
        }

        override fun onOpenGuide() {
            startActivity(Intent(this@MainActivity, GuideActivity::class.java))
        }

        override fun onOpenDiagnostics() {
            MainDialogs.showDiagnosticsDialog(
                activity = this@MainActivity,
                p = p,
                previewText = CrashLog.previewText(this@MainActivity),
                onRegister = { trackDialog(it) },
                onExportFile = {
                    val name = String.format(
                        Locale.US,
                        "dailygoals-log-%s.txt",
                        Plan.fmt(Prefs.today(this@MainActivity))
                    )
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, name)
                    }
                    try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, REQ_EXPORT_LOG)
                    } catch (e: Exception) {
                        CrashLog.error(this@MainActivity, "DiagExport", "Failed to open SAF", e)
                        toast("无法打开系统文件选择器")
                    }
                },
                onCopyAll = {
                    val cm = getSystemService(ClipboardManager::class.java)
                    if (cm != null) {
                        cm.setPrimaryClip(
                            ClipData.newPlainText("DailyGoals Log", CrashLog.buildExportText(this@MainActivity))
                        )
                        toast("已复制完整诊断日志到剪贴板")
                    }
                },
                onClear = {
                    CrashLog.clear(this@MainActivity)
                    toast("诊断日志已清空")
                    render()
                }
            )
        }
    }

    // ---------------- Undo 条 ----------------

    private fun showUndoBar(entryId: Long, oldDone: Double, label: String) {
        undoEntryId = entryId
        undoOldDone = oldDone
        undoText.text = label
        handler.removeCallbacks(hideUndoRunnable)

        if (undoBar.visibility != View.VISIBLE) {
            undoBar.visibility = View.VISIBLE
            if (!Ui.reducedMotion(this)) {
                undoBar.alpha = 0f
                undoBar.translationY = Ui.dpF(this, 12f)
                undoBar.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200L)
                    .setInterpolator(Ui.EASE_OUT)
                    .start()
            } else {
                undoBar.alpha = 1f
                undoBar.translationY = 0f
            }
        }
        handler.postDelayed(hideUndoRunnable, 4000L)
    }

    private fun hideUndoBar() {
        handler.removeCallbacks(hideUndoRunnable)
        if (undoBar.visibility != View.VISIBLE) return
        if (Ui.reducedMotion(this)) {
            undoBar.visibility = View.GONE
            return
        }
        undoBar.animate()
            .alpha(0f)
            .translationY(Ui.dpF(this, 10f))
            .setDuration(160L)
            .setInterpolator(Ui.EASE_OUT)
            .withEndAction { undoBar.visibility = View.GONE }
            .start()
    }

    private fun performUndo() {
        if (undoEntryId <= 0L) return
        Plan.setEntryDone(db, undoEntryId, undoOldDone)
        undoEntryId = 0L
        hideUndoBar()
        Ui.hapticTick(undoBar)
        render()
    }

    // ---------------- 翻篇定时 / 跨天欠账 / 权限 / 备份回调 ----------------

    private fun scheduleRolloverTimer() {
        handler.removeCallbacks(rolloverRunnable)
        val delay = Prefs.millisUntilNextRollover(this).coerceAtLeast(1000L)
        // 避免超长延迟溢出或漂移，上限 12 小时重新校正
        handler.postDelayed(rolloverRunnable, delay.coerceAtMost(12L * 3600L * 1000L))
    }

    private fun onRolloverReached() {
        val nowToday = Prefs.today(this)
        if (nowToday != lastKnownToday) {
            if (selectedDate == lastKnownToday) selectedDate = nowToday
            lastKnownToday = nowToday
            render()
            checkStaleIfNeeded(nowToday)
        }
        scheduleRolloverTimer()
    }

    private fun checkStaleIfNeeded(today: LocalDate) {
        if (showingStale) return
        val pending = Plan.collectStaleEntries(db, today)
        if (pending.isEmpty()) return
        showingStale = true
        MainDialogs.showPendingStaleDialog(
            activity = this,
            items = pending,
            index = 0,
            today = today,
            onRegister = { trackDialog(it) },
            onKeep = { entry -> Plan.keepEntry(db, entry, today) },
            onVoid = { entry -> Plan.voidEntry(db, entry) },
            onAllDone = {
                showingStale = false
                render()
            }
        )
    }

    private fun requestNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY_PERM)
                return
            }
        }
        // 已授运行时权限但系统通知总开关关闭：跳系统通知设置页
        try {
            val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            startActivity(i)
        } catch (_: Exception) {
            toast("请在系统设置中打开本应用的通知权限")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFY_PERM) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted) {
                Reminder.ensureChannel(this)
                Reminder.rescheduleAll(this)
                toast("已开启通知权限，提醒将按时送达")
            } else {
                toast("未授予通知权限，提醒暂时无法弹出")
            }
            render()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT_JSON -> handleExportUri(uri)
            REQ_IMPORT_JSON -> handleImportUri(uri)
            REQ_EXPORT_LOG -> handleExportLogUri(uri)
        }
    }

    private fun handleExportLogUri(uri: Uri) {
        try {
            val report = CrashLog.buildExportText(this)
            contentResolver.openOutputStream(uri)?.use { os ->
                os.write(report.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            } ?: throw IllegalStateException("无法写入目标文件")
            toast("诊断日志已导出成功")
        } catch (e: Exception) {
            CrashLog.error(this, "DiagExport", "Export log failed", e)
            toast("日志导出失败：${e.message ?: "未知错误"}")
        }
    }

    private fun handleExportUri(uri: Uri) {
        try {
            val json = Backup.exportJson(this, db)
            contentResolver.openOutputStream(uri)?.use { os ->
                os.write(json.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            } ?: throw IllegalStateException("无法写入目标文件")
            toast("备份已导出成功")
        } catch (e: Exception) {
            CrashLog.error(this, "BackupExport", "Export JSON failed", e)
            toast("导出失败：${e.message ?: "未知错误"}")
        }
    }

    private fun handleImportUri(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use { ins ->
                BufferedReader(InputStreamReader(ins, StandardCharsets.UTF_8)).readText()
            } ?: throw IllegalStateException("无法读取该文件")
            val result = Backup.importJson(this, db, text, pendingImportReplace)
            Reminder.rescheduleAll(this)
            toast(
                "恢复成功：${result.tasksImported} 个目标，${result.entriesImported} 条记录，${result.sessionsImported} 次计时"
            )
            // 主题设置可能被备份覆盖，直接重建应用新主题
            recreate()
        } catch (e: Exception) {
            CrashLog.error(this, "BackupImport", "Import JSON failed", e)
            toast("导入失败：${e.message ?: "文件格式无效"}")
        }
    }

    private fun trackDialog(dlg: AlertDialog) {
        activeDialog?.dismiss()
        activeDialog = dlg
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())
}
