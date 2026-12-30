package com.dsh.dailygoals

import android.content.Context
import android.content.res.Configuration
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** 多时段全局提醒里的一条。 */
data class GlobalSlot(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean
)

/** 翻篇时间、外观主题、多时段提醒等全局设置。 */
object Prefs {

    private const val NAME = "app"
    private const val KEY_ROLLOVER = "rollover_hour"
    private const val KEY_ROLLOVER_MINUTE = "rollover_minute"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_GLOBAL_REMINDERS = "global_reminders"
    private const val KEY_REMIND_ON = "remind_on"
    private const val KEY_REMIND_HOUR = "remind_hour"
    private const val KEY_REMIND_MIN = "remind_minute"

    private fun sp(context: Context) =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    // ---------------- 翻篇时间（支持分钟） ----------------

    fun rolloverHour(context: Context): Int =
        sp(context).getInt(KEY_ROLLOVER, 0).coerceIn(0, 23)

    fun rolloverMinute(context: Context): Int =
        sp(context).getInt(KEY_ROLLOVER_MINUTE, 0).coerceIn(0, 59)

    fun setRollover(context: Context, hour: Int, minute: Int) {
        sp(context).edit()
            .putInt(KEY_ROLLOVER, hour.coerceIn(0, 23))
            .putInt(KEY_ROLLOVER_MINUTE, minute.coerceIn(0, 59))
            .apply()
    }

    /** 旧接口：只改小时，分钟保持不变。 */
    fun setRolloverHour(context: Context, hour: Int) {
        sp(context).edit().putInt(KEY_ROLLOVER, hour.coerceIn(0, 23)).apply()
    }

    /** 这个时刻之前还算前一天。00:00 就是自然日。 */
    fun today(context: Context): LocalDate {
        val h = rolloverHour(context)
        val m = rolloverMinute(context)
        return LocalDateTime.now()
            .minusHours(h.toLong())
            .minusMinutes(m.toLong())
            .toLocalDate()
    }

    fun rolloverText(context: Context): String =
        String.format(Locale.US, "%02d:%02d", rolloverHour(context), rolloverMinute(context))

    /** 距离下一次翻篇还有多少毫秒（永远非负）。 */
    fun millisUntilNextRollover(context: Context): Long {
        val now = LocalDateTime.now()
        val h = rolloverHour(context)
        val m = rolloverMinute(context)
        var next = now.toLocalDate().atTime(h, m)
        if (!now.isBefore(next)) next = next.plusDays(1)
        val ms = Duration.between(now, next).toMillis()
        return if (ms < 0L) 0L else ms
    }

    // ---------------- 外观主题 ----------------

    fun themeMode(context: Context): String =
        normalizeTheme(sp(context).getString(KEY_THEME_MODE, "system"))

    fun setThemeMode(context: Context, mode: String) {
        sp(context).edit().putString(KEY_THEME_MODE, normalizeTheme(mode)).apply()
    }

    /** 当前是否按深色呈现：显式指定优先，否则看系统。 */
    fun isDark(context: Context): Boolean = when (themeMode(context)) {
        "dark" -> true
        "light" -> false
        else -> {
            val uiMode = context.resources.configuration.uiMode
            (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun normalizeTheme(raw: String?): String =
        when (raw?.trim()?.lowercase(Locale.US)) {
            "light" -> "light"
            "dark" -> "dark"
            else -> "system"
        }

    // ---------------- 多时段全局提醒 ----------------

    /**
     * 所有全局提醒槽位（按存储顺序）。
     * 第一次读取时如果还没写过新 key，会从旧版单条提醒设置迁移出一条 id=1 的槽位。
     */
    fun globalReminders(context: Context): List<GlobalSlot> {
        val prefs = sp(context)
        if (!prefs.contains(KEY_GLOBAL_REMINDERS)) {
            val migrated = listOf(
                GlobalSlot(
                    id = 1,
                    hour = remindHour(context),
                    minute = remindMinute(context),
                    enabled = remindOn(context)
                )
            )
            saveGlobalReminders(context, migrated)
            return migrated
        }
        val parsed = parseSlots(prefs.getString(KEY_GLOBAL_REMINDERS, null))
        return parsed ?: emptyList()
    }

    fun saveGlobalReminders(context: Context, list: List<GlobalSlot>) {
        val normalized = list.map {
            GlobalSlot(
                id = it.id,
                hour = it.hour.coerceIn(0, 23),
                minute = it.minute.coerceIn(0, 59),
                enabled = it.enabled
            )
        }
        val editor = sp(context).edit()
        editor.putString(KEY_GLOBAL_REMINDERS, slotsToJson(normalized))
        // 同步旧版单条提醒的 key，保证老的读取/调度路径拿到一致的值。
        val firstOn = normalized.filter { it.enabled }
            .sortedWith(compareBy({ it.hour }, { it.minute }))
            .firstOrNull()
        if (firstOn != null) {
            editor.putBoolean(KEY_REMIND_ON, true)
            editor.putInt(KEY_REMIND_HOUR, firstOn.hour)
            editor.putInt(KEY_REMIND_MIN, firstOn.minute)
        } else {
            editor.putBoolean(KEY_REMIND_ON, false)
        }
        editor.apply()
    }

    fun nextGlobalSlotId(context: Context): Int {
        var max = 0
        for (s in globalReminders(context)) {
            if (s.id > max) max = s.id
        }
        return max + 1
    }

    /** 提醒摘要：没开 / 12:00 / 09:00 等 2 个。 */
    fun remindSummaryText(context: Context): String {
        val enabled = globalReminders(context)
            .filter { it.enabled }
            .sortedWith(compareBy({ it.hour }, { it.minute }))
        if (enabled.isEmpty()) return "没开"
        val first = enabled.first()
        val text = String.format(Locale.US, "%02d:%02d", first.hour, first.minute)
        return if (enabled.size == 1) text else "$text 等 ${enabled.size} 个"
    }

    private fun slotsToJson(list: List<GlobalSlot>): String {
        val arr = JSONArray()
        for (s in list) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("hour", s.hour)
            o.put("minute", s.minute)
            o.put("enabled", s.enabled)
            arr.put(o)
        }
        return arr.toString()
    }

    /** JSON 损坏时返回 null，便于调用方区分「空列表」和「解析失败」。 */
    private fun parseSlots(raw: String?): List<GlobalSlot>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<GlobalSlot>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    GlobalSlot(
                        id = o.optInt("id", i + 1),
                        hour = o.optInt("hour", 12).coerceIn(0, 23),
                        minute = o.optInt("minute", 0).coerceIn(0, 59),
                        enabled = o.optBoolean("enabled", true)
                    )
                )
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    // ---------------- 旧版单条提醒（兼容读取） ----------------

    fun remindOn(context: Context): Boolean = sp(context).getBoolean(KEY_REMIND_ON, false)

    fun remindHour(context: Context): Int = sp(context).getInt(KEY_REMIND_HOUR, 12).coerceIn(0, 23)

    fun remindMinute(context: Context): Int = sp(context).getInt(KEY_REMIND_MIN, 0).coerceIn(0, 59)

    fun setRemind(context: Context, on: Boolean, hour: Int, minute: Int) {
        sp(context).edit()
            .putBoolean(KEY_REMIND_ON, on)
            .putInt(KEY_REMIND_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_REMIND_MIN, minute.coerceIn(0, 59))
            .apply()
    }

    fun remindText(context: Context): String =
        String.format(Locale.US, "%02d:%02d", remindHour(context), remindMinute(context))
}
