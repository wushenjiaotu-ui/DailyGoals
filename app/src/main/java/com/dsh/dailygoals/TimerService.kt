package com.dsh.dailygoals

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 专注计时前台服务。
 *
 * 计时用 SystemClock.elapsedRealtime() 累计，锁屏/休眠不漂移；
 * 500ms 刷一次监听器和（秒变化时）常驻通知。
 * 状态放在 companion 里，TimerActivity 直接读 [current] / 监听 [addListener]。
 */
class TimerService : Service() {

    /** 供界面读取的实时快照。 */
    data class Snapshot(
        val active: Boolean,
        val running: Boolean,
        val taskId: Long,
        val taskName: String,
        val dateStr: String,
        val mode: String,
        val targetSec: Int,
        val elapsedSec: Int,
        val startedAtEpoch: Long
    )

    companion object {
        const val NOTIF_ID = 4001

        private const val ACTION_START = "com.dsh.dailygoals.TIMER_START"
        private const val ACTION_TOGGLE = "com.dsh.dailygoals.TIMER_TOGGLE"
        private const val ACTION_DISCARD = "com.dsh.dailygoals.TIMER_DISCARD"

        private const val EXTRA_TASK_ID = "task_id"
        private const val EXTRA_TASK_NAME = "task_name"
        private const val EXTRA_DATE = "date"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_TARGET_SEC = "target_sec"

        private const val REQ_OPEN = 4101
        private const val REQ_TOGGLE = 4102

        private val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        private val listeners = CopyOnWriteArrayList<(Snapshot) -> Unit>()
        private val lock = Any()
        private val mainHandler = Handler(Looper.getMainLooper())

        private var state: Snapshot = Snapshot(false, false, 0L, "", "", "up", 0, 0, 0L)

        /** 上一段暂停前累计的毫秒数。 */
        private var baseMs: Long = 0L

        /** 本段开始运行时的 elapsedRealtime；暂停时为 0。 */
        private var runStart: Long = 0L

        private fun elapsedMsLocked(): Long {
            val extra = if (state.running && runStart > 0L) {
                (SystemClock.elapsedRealtime() - runStart).coerceAtLeast(0L)
            } else 0L
            return (baseMs + extra).coerceAtLeast(0L)
        }

        private fun snapshotLocked(): Snapshot {
            val s = state
            return Snapshot(
                active = s.active,
                running = s.running,
                taskId = s.taskId,
                taskName = s.taskName,
                dateStr = s.dateStr,
                mode = s.mode,
                targetSec = s.targetSec,
                elapsedSec = (elapsedMsLocked() / 1000L).toInt(),
                startedAtEpoch = s.startedAtEpoch
            )
        }

        private fun inactiveSnapshot(): Snapshot =
            Snapshot(false, false, 0L, "", "", "up", 0, 0, 0L)

        /** 当前实时快照；没有进行中的计时时 active=false。 */
        fun current(): Snapshot = synchronized(lock) { snapshotLocked() }

        fun addListener(l: (Snapshot) -> Unit) {
            if (!listeners.contains(l)) listeners.add(l)
        }

        fun removeListener(l: (Snapshot) -> Unit) {
            listeners.remove(l)
        }

        private fun dispatch(snap: Snapshot) {
            val fire = Runnable {
                for (l in listeners) {
                    try {
                        l(snap)
                    } catch (e: Exception) {
                        // 单个监听器出错不影响其他监听器
                    }
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) fire.run() else mainHandler.post(fire)
        }

        /** 开始一次计时（用 startForegroundService 拉起服务）。 */
        fun start(
            context: Context,
            taskId: Long,
            taskName: String,
            dateStr: String,
            mode: String,
            targetSec: Int
        ) {
            val i = Intent(context, TimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_TASK_NAME, taskName)
                putExtra(EXTRA_DATE, dateStr)
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_TARGET_SEC, targetSec)
            }
            try {
                context.startForegroundService(i)
            } catch (e: Exception) {
                try {
                    context.startService(i)
                } catch (e2: Exception) {
                    // 启动失败就算了，界面仍停在初始态
                }
            }
        }

        /** 暂停 / 继续。 */
        fun togglePause(context: Context) {
            if (!current().active) return
            val i = Intent(context, TimerService::class.java).setAction(ACTION_TOGGLE)
            try {
                context.startService(i)
            } catch (e: Exception) {
                // 后台限制下可能被拒，忽略
            }
        }

        /**
         * 结束并保存：
         * 已专注分钟数 = elapsedSec / 60 四舍五入到 0.5 分钟；
         * elapsedSec >= 10 秒最少记 0.5 分钟，否则记 0。
         * 写入 TimerSession，把分钟数加到当天条目上，发数据变化广播，停止服务。
         */
        fun stopAndSave(context: Context): Double {
            val snap: Snapshot = synchronized(lock) {
                if (!state.active) return 0.0
                snapshotLocked()
            }

            val elapsed = snap.elapsedSec
            val minutes: Double = if (elapsed < 10) {
                0.0
            } else {
                val rounded = Math.round((elapsed / 60.0) * 2.0) / 2.0
                if (rounded < 0.5) 0.5 else rounded
            }

            if (minutes > 0.0 && snap.taskId > 0L) {
                val db = AppDb(context)
                try {
                    db.insertTimerSession(
                        TimerSession(
                            taskId = snap.taskId,
                            date = snap.dateStr,
                            startedAt = snap.startedAtEpoch,
                            durationSec = snap.elapsedSec,
                            mode = snap.mode.ifBlank { "focus" }
                        )
                    )
                    val task = db.taskById(snap.taskId)
                    if (task != null) {
                        val day = try {
                            Plan.parse(snap.dateStr)
                        } catch (e: Exception) {
                            Prefs.today(context)
                        }
                        val entry = Plan.ensureEntryForTaskDate(db, task, day)
                        Plan.adjustEntry(db, entry.id, minutes)
                    }
                } catch (e: Exception) {
                    // 写库失败不阻止停止计时
                } finally {
                    db.close()
                }
            }

            stopEverything(context)
            Reminder.sendDataChanged(context)
            return minutes
        }

        /** 不保存直接丢弃本次计时。 */
        fun discard(context: Context) {
            stopEverything(context)
        }

        private fun resetState() {
            val wasActive = synchronized(lock) {
                val prev = state.active
                state = inactiveSnapshot()
                baseMs = 0L
                runStart = 0L
                prev
            }
            if (wasActive) dispatch(inactiveSnapshot())
        }

        private fun stopEverything(context: Context) {
            resetState()
            try {
                context.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
            } catch (e: Exception) {
                // 取消失败无所谓
            }
            try {
                context.stopService(Intent(context, TimerService::class.java))
            } catch (e: Exception) {
                // 忽略
            }
        }
    }

    // ---------------- 服务实例 ----------------

    private val handler = Handler(Looper.getMainLooper())
    private var lastNotifiedSec = -1
    private var lastNotifiedRunning = true
    private var lastNotifiedReached = false
    private var vibrated = false

    private val ticker = object : Runnable {
        override fun run() {
            val snap = current()
            if (!snap.active) {
                handler.removeCallbacks(this)
                return
            }
            checkCountdownDone(snap)
            maybeUpdateNotification(snap)
            dispatch(snap)
            handler.postDelayed(this, 500L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Reminder.ensureChannel(this)
        if (intent == null || intent.action == null) {
            // 系统重拉起但没带状态：没有活跃会话就直接停
            if (!current().active) {
                stopSelfSafe()
                return START_NOT_STICKY
            }
            startTimerForeground()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_START -> {
                begin(intent)
                startTimerForeground()
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
            ACTION_TOGGLE -> {
                synchronized(lock) { togglePauseLocked() }
                val snap = current()
                if (snap.active) {
                    updateNotificationNow(snap)
                    dispatch(snap)
                } else {
                    stopSelfSafe()
                }
            }
            ACTION_DISCARD -> {
                resetState()
                stopSelfSafe()
            }
            else -> {
                if (!current().active) {
                    stopSelfSafe()
                    return START_NOT_STICKY
                }
                startTimerForeground()
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        try {
            stopForeground(Service.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            // 忽略
        }
        try {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
        } catch (e: Exception) {
            // 忽略
        }
        resetState()
        super.onDestroy()
    }

    private fun begin(intent: Intent) {
        val id = intent.getLongExtra(EXTRA_TASK_ID, 0L)
        val name = intent.getStringExtra(EXTRA_TASK_NAME) ?: ""
        val date = intent.getStringExtra(EXTRA_DATE) ?: ""
        val m = intent.getStringExtra(EXTRA_MODE) ?: "up"
        val target = intent.getIntExtra(EXTRA_TARGET_SEC, 0)
        synchronized(lock) {
            state = Snapshot(
                active = true,
                running = true,
                taskId = id,
                taskName = name,
                dateStr = date,
                mode = m,
                targetSec = if (target < 0) 0 else target,
                elapsedSec = 0,
                startedAtEpoch = System.currentTimeMillis()
            )
            baseMs = 0L
            runStart = SystemClock.elapsedRealtime()
        }
        vibrated = false
        lastNotifiedSec = -1
        lastNotifiedRunning = true
        lastNotifiedReached = false
    }

    private fun togglePauseLocked() {
        if (!state.active) return
        if (state.running) {
            baseMs = elapsedMsLocked()
            runStart = 0L
            state = state.copy(running = false, elapsedSec = (baseMs / 1000L).toInt())
        } else {
            runStart = SystemClock.elapsedRealtime()
            state = state.copy(running = true)
        }
    }

    private fun checkCountdownDone(snap: Snapshot) {
        if (!vibrated && reachedOf(snap)) {
            vibrated = true
            vibrateDone()
        }
    }

    private fun maybeUpdateNotification(snap: Snapshot) {
        val reached = reachedOf(snap)
        if (snap.elapsedSec != lastNotifiedSec ||
            snap.running != lastNotifiedRunning ||
            reached != lastNotifiedReached
        ) {
            updateNotificationNow(snap)
        }
    }

    private fun updateNotificationNow(snap: Snapshot) {
        lastNotifiedSec = snap.elapsedSec
        lastNotifiedRunning = snap.running
        lastNotifiedReached = reachedOf(snap)
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIF_ID, buildNotification(snap))
        } catch (e: Exception) {
            // 没通知权限就只刷新界面监听
        }
    }

    private fun startTimerForeground() {
        val snap = current()
        val notif = buildNotification(snap)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (e: Exception) {
            try {
                startForeground(NOTIF_ID, notif)
            } catch (e2: Exception) {
                // 起不了前台就停掉，避免 ANR
                stopSelfSafe()
                return
            }
        }
        lastNotifiedSec = snap.elapsedSec
        lastNotifiedRunning = snap.running
        lastNotifiedReached = reachedOf(snap)
    }

    private fun stopSelfSafe() {
        try {
            stopForeground(Service.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            // 忽略
        }
        try {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
        } catch (e: Exception) {
            // 忽略
        }
        stopSelf()
    }

    /** 倒计时模式兼容几种常见写法。 */
    private fun isCountdownMode(mode: String): Boolean {
        val m = mode.lowercase(Locale.US)
        return m == "down" || m == "countdown" || m == "count_down" || m == "倒计时"
    }

    private fun reachedOf(snap: Snapshot): Boolean =
        isCountdownMode(snap.mode) && snap.targetSec > 0 && snap.elapsedSec >= snap.targetSec

    private fun buildNotification(snap: Snapshot): Notification {
        Reminder.ensureChannel(this)
        val title = if (snap.taskName.isBlank()) "专注计时" else snap.taskName
        val text = statusText(snap)

        val open = Intent(this, TimerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val content = PendingIntent.getActivity(this, REQ_OPEN, open, PI_FLAGS)

        val toggle = Intent(this, TimerService::class.java).setAction(ACTION_TOGGLE)
        val togglePi = PendingIntent.getService(this, REQ_TOGGLE, toggle, PI_FLAGS)
        val action = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notify),
            if (snap.running) "暂停" else "继续",
            togglePi
        ).build()

        return Notification.Builder(this, Reminder.TIMER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .addAction(action)
            .build()
    }

    private fun statusText(snap: Snapshot): String {
        val base = if (isCountdownMode(snap.mode) && snap.targetSec > 0) {
            if (snap.elapsedSec >= snap.targetSec) {
                "倒计时已到 · 点击保存（超时 " + fmtClock(snap.elapsedSec - snap.targetSec) + "）"
            } else {
                "剩余 " + fmtClock(snap.targetSec - snap.elapsedSec)
            }
        } else {
            "已专注 " + fmtClock(snap.elapsedSec)
        }
        return if (snap.running) base else "已暂停 · $base"
    }

    private fun fmtClock(sec: Int): String {
        val s = if (sec < 0) 0 else sec
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, r)
        } else {
            String.format(Locale.US, "%02d:%02d", m, r)
        }
    }

    private fun vibrateDone() {
        try {
            val v = getSystemService(Vibrator::class.java)
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createOneShot(450L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (e: Exception) {
            // 没马达或没权限就算了
        }
    }
}
