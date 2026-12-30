package com.dsh.dailygoals

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 提醒引擎：多时段全局汇总提醒 + 单任务到点精准提醒 + 通知栏快捷操作。
 *
 * 闹钟统一用 setAndAllowWhileIdle：不用申请精确闹钟权限，
 * 深度打盹里可能晚十几分钟，对日常提醒够用。
 */
object Reminder {

    const val CHANNEL_ID = "daily_reminder"
    const val TIMER_CHANNEL_ID = "focus_timer"

    const val NOTIFY_ID = 2001

    const val ACTION_GLOBAL_ALARM = "com.dsh.dailygoals.ACTION_GLOBAL_ALARM"
    const val ACTION_TASK_ALARM = "com.dsh.dailygoals.ACTION_TASK_ALARM"
    const val ACTION_SNOOZE_GLOBAL = "com.dsh.dailygoals.ACTION_SNOOZE_GLOBAL"
    const val ACTION_SNOOZE_TASK = "com.dsh.dailygoals.ACTION_SNOOZE_TASK"
    const val ACTION_QUICK_DONE = "com.dsh.dailygoals.ACTION_QUICK_DONE"
    const val ACTION_DATA_CHANGED = "com.dsh.dailygoals.DATA_CHANGED"

    const val EXTRA_SLOT_ID = "slot_id"
    const val EXTRA_TASK_ID = "task_id"
    const val EXTRA_NOTIF_ID = "notif_id"

    private const val REGISTRY_PREFS = "alarm_registry"
    private const val KEY_CODES = "codes"
    private const val KEY_SNOOZE_SEQ = "snooze_seq"
    private const val KIND_GLOBAL = "g"
    private const val KIND_TASK = "t"

    private const val REQ_GLOBAL_BASE = 1000
    private const val REQ_TASK_BASE = 50000
    private const val REQ_OPEN = 1002
    private const val REQ_SNOOZE_GLOBAL = 2002
    private const val REQ_ACTION_BASE = 70000
    private const val REQ_SNOOZE_BASE = 90000
    private const val NOTIFY_TASK_BASE = 3000

    private const val SNOOZE_GLOBAL_MINUTES = 30
    private const val SNOOZE_TASK_MINUTES = 15

    private val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    // ---------------- 通道 ----------------

    /** 同时确保「每日提醒」和「专注计时」两个通道都存在（minSdk 26，无需旧分支）。 */
    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val main = NotificationChannel(
                CHANNEL_ID, "每日提醒", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "提醒今天还没做完的目标"
                setShowBadge(true)
            }
            nm.createNotificationChannel(main)
        }
        if (nm.getNotificationChannel(TIMER_CHANNEL_ID) == null) {
            val timer = NotificationChannel(
                TIMER_CHANNEL_ID, "专注计时", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "专注计时进行中的常驻通知"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(timer)
        }
    }

    // ---------------- 闹钟登记与调度 ----------------

    private fun registry(context: Context) =
        context.getSharedPreferences(REGISTRY_PREFS, Context.MODE_PRIVATE)

    private fun alarmPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
        slotId: Int? = null,
        taskId: Long? = null
    ): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java).setAction(action)
        if (slotId != null) i.putExtra(EXTRA_SLOT_ID, slotId)
        if (taskId != null) i.putExtra(EXTRA_TASK_ID, taskId)
        return PendingIntent.getBroadcast(context, requestCode, i, PI_FLAGS)
    }

    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent): Boolean = try {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        true
    } catch (e: SecurityException) {
        // 个别 ROM 在没给精确闹钟权限时会拒绝，退一步用不精确的。
        try {
            am.set(AlarmManager.RTC_WAKEUP, at, pi)
            true
        } catch (e2: Exception) {
            false
        }
    } catch (e: Exception) {
        false
    }

    /** 取消上一次登记的所有闹钟，按当前设置重新排全部。 */
    fun rescheduleAll(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val sp = registry(context)

        // 1. 取消旧闹钟（GlobalSlot 与单任务）
        val old = sp.getStringSet(KEY_CODES, emptySet())?.toList() ?: emptyList()
        for (token in old) {
            val sep = token.indexOf(':')
            if (sep <= 0) continue
            val kind = token.substring(0, sep)
            val code = token.substring(sep + 1).toIntOrNull() ?: continue
            val action = when (kind) {
                KIND_GLOBAL -> ACTION_GLOBAL_ALARM
                KIND_TASK -> ACTION_TASK_ALARM
                else -> null
            } ?: continue
            try {
                am.cancel(alarmPendingIntent(context, action, code))
            } catch (e: Exception) {
                // 取消失败不影响后续重排
            }
        }

        val fresh = HashSet<String>()

        // 2. 全局时段提醒
        val slots: List<GlobalSlot> = try {
            Prefs.globalReminders(context)
        } catch (e: Exception) {
            emptyList()
        }
        for (slot in slots) {
            if (!slot.enabled) continue
            val h = slot.hour.coerceIn(0, 23)
            val m = slot.minute.coerceIn(0, 59)
            val code = REQ_GLOBAL_BASE + slot.id
            val pi = alarmPendingIntent(context, ACTION_GLOBAL_ALARM, code, slotId = slot.id)
            if (setAlarm(am, nextTrigger(h, m), pi)) {
                fresh.add(KIND_GLOBAL + ":" + code)
            }
        }

        // 3. 单任务到点提醒
        var tasks: List<Task> = emptyList()
        val db = AppDb(context)
        try {
            tasks = db.enabledTasks()
        } catch (e: Exception) {
            tasks = emptyList()
        } finally {
            db.close()
        }
        for (t in tasks) {
            if (!t.enabled) continue
            val hm = parseHHmm(t.reminderTime) ?: continue
            val code = REQ_TASK_BASE + (t.id % 20000L).toInt()
            val pi = alarmPendingIntent(context, ACTION_TASK_ALARM, code, taskId = t.id)
            if (setAlarm(am, nextTrigger(hm.first, hm.second), pi)) {
                fresh.add(KIND_TASK + ":" + code)
            }
        }

        // 4. 写入新登记表
        sp.edit().putStringSet(KEY_CODES, fresh).apply()
    }

    /** 兼容旧调用名。 */
    fun reschedule(context: Context) = rescheduleAll(context)

    fun nextTrigger(hour: Int, minute: Int): Long {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** 从此刻到下一次响铃还剩多久。 */
    fun countdownTo(hour: Int, minute: Int): String {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val total = Duration.between(now, next).toMinutes()
        return if (total >= 60) {
            "距离下次响铃还有 " + (total / 60) + " 小时 " + (total % 60) + " 分钟"
        } else {
            "距离下次响铃还有 " + total + " 分钟"
        }
    }

    /** 解析 "HH:mm"，非法返回 null。 */
    fun parseHHmm(s: String): Pair<Int, Int>? {
        val t = s.trim()
        if (t.isEmpty()) return null
        val parts = t.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return Pair(h, m)
    }

    // ---------------- 全局汇总提醒 ----------------

    private fun openAppIntent(context: Context): PendingIntent {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(context, REQ_OPEN, open, PI_FLAGS)
    }

    /**
     * 全局时段到点。先 ensureDay 补出今天的实例，再看还有没有没做完的；全做完就不出声。
     * slotId 为负表示「延后提醒」触发的再次检查，不再核对时段是否还存在。
     */
    fun fireGlobal(context: Context, slotId: Int) {
        if (slotId >= 0) {
            val slots: List<GlobalSlot> = try {
                Prefs.globalReminders(context)
            } catch (e: Exception) {
                emptyList()
            }
            if (slots.none { it.id == slotId && it.enabled }) return
        }

        val today = Prefs.today(context)
        val ds = Plan.fmt(today)
        val names = ArrayList<String>()
        val db = AppDb(context)
        try {
            Plan.ensureDay(db, today)
            val tasks = db.allTasks().associateBy { it.id }
            val seen = HashSet<Long>()
            for (ent in db.entriesForDate(ds)) {
                if (ent.status == "voided") continue
                if (ent.done >= ent.target) continue
                val t = tasks[ent.taskId] ?: continue
                if (!t.enabled) continue
                if (seen.add(t.id)) names.add(t.name)
            }
        } catch (e: Exception) {
            return
        } finally {
            db.close()
        }
        if (names.isEmpty()) return

        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val title = "今天还有 ${names.size} 个没做完"
        val body = if (names.size <= 3) names.joinToString("、")
        else names.take(3).joinToString("、") + " 等"

        val snoozePi = PendingIntent.getBroadcast(
            context,
            REQ_SNOOZE_GLOBAL,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_SNOOZE_GLOBAL),
            PI_FLAGS
        )
        val snoozeAction = Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_notify),
            "${SNOOZE_GLOBAL_MINUTES} 分钟后再提醒",
            snoozePi
        ).build()

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .addAction(snoozeAction)

        try {
            nm.notify(NOTIFY_ID, builder.build())
        } catch (e: SecurityException) {
            // 没给通知权限就是这样，安静地失败。
        }
    }

    // ---------------- 单任务精准提醒 ----------------

    /** 单任务到点提醒，通知栏附带「快速完成」和「延后 15 分钟」两个按钮。 */
    fun fireTask(context: Context, taskId: Long) {
        if (taskId <= 0L) return
        val today = Prefs.today(context)
        val ds = Plan.fmt(today)
        var task: Task? = null
        var done = 0.0
        var target = 1.0
        val db = AppDb(context)
        try {
            val t = db.taskById(taskId) ?: return
            if (!t.enabled || !Plan.shouldAppear(t, today)) return
            Plan.ensureDay(db, today)
            val ent = db.entryForTaskDate(taskId, ds) ?: return
            if (ent.status == "voided" || ent.done >= ent.target) return
            task = t
            done = ent.done
            target = ent.target
        } catch (e: Exception) {
            return
        } finally {
            db.close()
        }
        val t = task ?: return

        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val notifId = NOTIFY_TASK_BASE + (taskId % 10000L).toInt()
        val isOnce = t.type == "once"
        val step = if (isOnce) 1.0 else (t.resolvedQuickSteps().firstOrNull() ?: 1.0)
        val unitSuffix = if (t.unit.isBlank()) "" else " ${t.unit}"

        val progress = if (isOnce) {
            "今天还没完成，点一下就翻篇"
        } else {
            "已完成 ${Plan.numberText(done)} / ${Plan.numberText(target)}$unitSuffix"
        }
        val quickLabel = if (isOnce) "✓ 完成"
        else "+" + Plan.numberText(step) + unitSuffix

        val quickPi = PendingIntent.getBroadcast(
            context,
            REQ_ACTION_BASE + (notifId % 10000),
            Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_QUICK_DONE
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_NOTIF_ID, notifId)
            },
            PI_FLAGS
        )
        val snoozePi = PendingIntent.getBroadcast(
            context,
            REQ_ACTION_BASE + 10000 + (notifId % 10000),
            Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_SNOOZE_TASK
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_NOTIF_ID, notifId)
            },
            PI_FLAGS
        )

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(t.name)
            .setContentText(progress)
            .setStyle(Notification.BigTextStyle().bigText(progress))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_notify), quickLabel, quickPi
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_notify),
                    "${SNOOZE_TASK_MINUTES} 分钟后", snoozePi
                ).build()
            )

        try {
            nm.notify(notifId, builder.build())
        } catch (e: SecurityException) {
            // 没权限就安静失败
        }
    }

    // ---------------- 延后提醒 ----------------

    /** 安排一次性延后提醒：taskId 为 null 表示延后全局汇总提醒。 */
    fun scheduleSnooze(context: Context, minutes: Int, taskId: Long?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val sp = registry(context)
        val seq = sp.getInt(KEY_SNOOZE_SEQ, 0)
        sp.edit().putInt(KEY_SNOOZE_SEQ, (seq + 1) % 9000).apply()
        val code = REQ_SNOOZE_BASE + seq

        val action = if (taskId == null) ACTION_GLOBAL_ALARM else ACTION_TASK_ALARM
        val i = Intent(context, ReminderReceiver::class.java).setAction(action)
        if (taskId == null) {
            // slot_id = -1 表示延后触发的复查，不再核对时段
            i.putExtra(EXTRA_SLOT_ID, -1)
        } else {
            i.putExtra(EXTRA_TASK_ID, taskId)
        }
        val pi = PendingIntent.getBroadcast(context, code, i, PI_FLAGS)
        val at = System.currentTimeMillis() + minutes.coerceAtLeast(1) * 60_000L
        setAlarm(am, at, pi)
    }

    // ---------------- 通知栏快速完成 ----------------

    fun cancelNotification(context: Context, notifId: Int) {
        if (notifId == 0) return
        try {
            context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
        } catch (e: Exception) {
            // 取消失败无所谓
        }
    }

    /** 通知前台和后台都能收到「数据变了」的信号，前台 MainActivity 借此自动刷新。 */
    fun sendDataChanged(context: Context) {
        try {
            val i = Intent(ACTION_DATA_CHANGED).setPackage(context.packageName)
            context.sendBroadcast(i)
        } catch (e: Exception) {
            // 广播失败不影响主流程
        }
        TodayWidgetProvider.updateAll(context)
    }

    /**
     * 通知栏「✓ 完成 / +步进」直操：
     * once 走 toggleOnceEntry 设为完成，其余加一个首步进值。
     * 完成后取消原通知并发一条短促确认。
     */
    fun handleQuickDone(context: Context, taskId: Long, notifId: Int) {
        if (taskId <= 0L) return
        val today = Prefs.today(context)
        var name = ""
        var unit = ""
        var isOnce = false
        var newDone = 0.0
        var target = 1.0
        var ok = false

        val db = AppDb(context)
        try {
            val t = db.taskById(taskId) ?: return
            name = t.name
            unit = t.unit
            isOnce = t.type == "once"
            val step = if (isOnce) 1.0 else (t.resolvedQuickSteps().firstOrNull() ?: 1.0)
            val entry = Plan.ensureEntryForTaskDate(db, t, today)
            val cur: Entry = if (isOnce) {
                if (entry.done < entry.target) {
                    Plan.toggleOnceEntry(db, entry.id)?.first ?: entry
                } else {
                    entry
                }
            } else {
                Plan.adjustEntry(db, entry.id, step)?.first ?: entry
            }
            newDone = cur.done
            target = cur.target
            ok = true
        } catch (e: Exception) {
            return
        } finally {
            db.close()
        }
        if (!ok) return

        cancelNotification(context, notifId)
        sendDataChanged(context)

        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val unitSuffix = if (unit.isBlank()) "" else " $unit"
        val finished = target > 0.0 && newDone >= target
        val text = when {
            finished && isOnce -> "已完成，今天这件就翻篇了"
            finished -> "已完成 ${Plan.numberText(newDone)} / ${Plan.numberText(target)}$unitSuffix · 今天达标"
            else -> "已完成 ${Plan.numberText(newDone)} / ${Plan.numberText(target)}$unitSuffix"
        }
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(name)
            .setContentText(text)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(6000L)
        try {
            nm.notify(if (notifId != 0) notifId else NOTIFY_TASK_BASE, builder.build())
        } catch (e: SecurityException) {
            // 没权限就只更新数据
        }
    }

    // ---------------- 权限与环境检查 ----------------

    /** 通知权限（API 33+ 运行时权限 + 系统通知开关）。 */
    fun hasNotifyPermission(c: Context): Boolean = try {
        val nm = c.getSystemService(NotificationManager::class.java)
        val enabled = nm != null && nm.areNotificationsEnabled()
        if (Build.VERSION.SDK_INT >= 33) {
            enabled && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            enabled
        }
    } catch (e: Exception) {
        false
    }

    /** 已经被系统放进「不受省电限制」名单了没有。 */
    fun batteryUnrestricted(context: Context): Boolean = try {
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        pm != null && pm.isIgnoringBatteryOptimizations(context.packageName)
    } catch (e: Exception) {
        true
    }

    /** 弹系统的「允许忽略电池优化」对话框。MIUI 上不一定管用，但能上白名单总比不上的好。 */
    fun askIgnoreBattery(context: Context) {
        if (batteryUnrestricted(context)) return
        try {
            val i = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            i.data = android.net.Uri.parse("package:" + context.packageName)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } catch (e: Exception) {
            // 没有这个设置页就算了，别把设置流程打断。
        }
    }
}

/** 闹钟 / 通知动作统一入口。 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminder.ACTION_GLOBAL_ALARM -> {
                val slotId = intent.getIntExtra(Reminder.EXTRA_SLOT_ID, -1)
                Reminder.fireGlobal(context, slotId)
                Reminder.rescheduleAll(context)
            }
            Reminder.ACTION_TASK_ALARM -> {
                val taskId = intent.getLongExtra(Reminder.EXTRA_TASK_ID, -1L)
                if (taskId > 0L) Reminder.fireTask(context, taskId)
                Reminder.rescheduleAll(context)
            }
            Reminder.ACTION_SNOOZE_GLOBAL -> {
                Reminder.cancelNotification(context, Reminder.NOTIFY_ID)
                Reminder.scheduleSnooze(context, 30, null)
            }
            Reminder.ACTION_SNOOZE_TASK -> {
                val taskId = intent.getLongExtra(Reminder.EXTRA_TASK_ID, -1L)
                val notifId = intent.getIntExtra(Reminder.EXTRA_NOTIF_ID, 0)
                Reminder.cancelNotification(context, notifId)
                if (taskId > 0L) Reminder.scheduleSnooze(context, 15, taskId)
            }
            Reminder.ACTION_QUICK_DONE -> {
                val taskId = intent.getLongExtra(Reminder.EXTRA_TASK_ID, -1L)
                val notifId = intent.getIntExtra(Reminder.EXTRA_NOTIF_ID, 0)
                if (taskId > 0L) Reminder.handleQuickDone(context, taskId, notifId)
            }
        }
    }
}

/** 重启 / 改时间 / 换时区之后闹钟全没了，得重新排。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Reminder.rescheduleAll(context)
        }
    }
}
