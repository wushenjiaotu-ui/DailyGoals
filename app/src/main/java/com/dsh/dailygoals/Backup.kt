package com.dsh.dailygoals

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.Locale

/** 一次导入的统计结果。 */
data class ImportResult(
    val tasksImported: Int,
    val entriesImported: Int,
    val sessionsImported: Int
)

/**
 * 纯 JSON 备份与恢复（只用 Android 内置 org.json，零第三方依赖）。
 */
object Backup {

    const val SCHEMA_VERSION = 2
    const val APP_VERSION = "0.5.0"

    /** 与 Prefs 共用的 SharedPreferences 文件名。 */
    private const val PREFS_NAME = "app"

    // ---------------- 导出 ----------------

    fun exportJson(context: Context, db: AppDb): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("appVersion", APP_VERSION)
        root.put("exportedAt", OffsetDateTime.now().toString())

        root.put("prefs", exportPrefs(context))
        root.put("tasks", exportTasks(db))
        root.put("entries", exportEntries(db))
        root.put("timerSessions", exportSessions(db))

        return root.toString(2)
    }

    private fun exportPrefs(context: Context): JSONObject {
        val out = JSONObject()
        val all = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .all
        for ((key, value) in all) {
            when (value) {
                null -> {}
                is Boolean -> out.put(key, value)
                is Int -> out.put(key, value)
                is Long -> out.put(key, value)
                is Float -> out.put(key, value.toDouble())
                is String -> out.put(key, value)
                is Set<*> -> {
                    val arr = JSONArray()
                    for (item in value) {
                        if (item != null) arr.put(item.toString())
                    }
                    out.put(key, arr)
                }
                else -> out.put(key, value.toString())
            }
        }
        return out
    }

    private fun exportTasks(db: AppDb): JSONArray {
        val arr = JSONArray()
        for (t in db.allTasks()) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("name", t.name)
            o.put("unit", t.unit)
            o.put("type", t.type)
            o.put("dailyTarget", t.dailyTarget)
            o.put("weight", t.weight)
            o.put("schedule", t.schedule)
            o.put("weekdaysMask", t.weekdaysMask)
            o.put("intervalDays", t.intervalDays)
            o.put("anchorDate", t.anchorDate)
            o.put("monthDaysMask", t.monthDaysMask)
            o.put("longTermGoal", t.longTermGoal)
            o.put("enabled", t.enabled)
            o.put("sortOrder", t.sortOrder)
            o.put("quickSteps", t.quickSteps)
            o.put("reminderTime", t.reminderTime)
            o.put("accentTag", t.accentTag)
            arr.put(o)
        }
        return arr
    }

    private fun exportEntries(db: AppDb): JSONArray {
        val arr = JSONArray()
        for (e in db.allEntries()) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("taskId", e.taskId)
            o.put("date", e.date)
            o.put("target", e.target)
            o.put("done", e.done)
            o.put("status", e.status)
            arr.put(o)
        }
        return arr
    }

    private fun exportSessions(db: AppDb): JSONArray {
        val arr = JSONArray()
        for (s in db.allTimerSessions()) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("taskId", s.taskId)
            o.put("date", s.date)
            o.put("startedAt", s.startedAt)
            o.put("durationSec", s.durationSec)
            o.put("mode", s.mode)
            arr.put(o)
        }
        return arr
    }

    // ---------------- 导入 ----------------

    /**
     * 从备份 JSON 恢复数据。
     * - replaceExisting = true：先清空三张表再写入（覆盖导入）。
     * - replaceExisting = false：按 (name, type) 匹配已有任务，按 (task_id, date) upsert 条目（合并导入）。
     *
     * 格式非法时抛 IllegalArgumentException，整个导入在事务里，出错回滚。
     */
    fun importJson(
        context: Context,
        db: AppDb,
        jsonText: String,
        replaceExisting: Boolean
    ): ImportResult {
        if (jsonText.isBlank()) throw IllegalArgumentException("备份内容为空")
        val root = try {
            JSONObject(jsonText)
        } catch (e: Exception) {
            throw IllegalArgumentException("备份文件不是有效的 JSON")
        }
        val schema = root.optInt("schemaVersion", 1)
        if (schema > SCHEMA_VERSION) {
            throw IllegalArgumentException("备份来自更新版本（schema $schema），当前应用无法导入")
        }
        if (!root.has("tasks")) throw IllegalArgumentException("备份文件缺少 tasks 字段")
        val tasksArr = root.optJSONArray("tasks")
            ?: throw IllegalArgumentException("备份文件的 tasks 不是数组")
        val entriesArr = root.optJSONArray("entries") ?: JSONArray()
        val sessionsArr = root.optJSONArray("timerSessions") ?: JSONArray()

        var tasksImported = 0
        var entriesImported = 0
        var sessionsImported = 0

        db.runInTransaction {
            if (replaceExisting) db.clearAllData()

            // (name, type) -> 已有任务，用于合并模式匹配
            val byKey = HashMap<String, Task>()
            for (t in db.allTasks()) {
                val key = taskKey(t.name, t.type)
                if (!byKey.containsKey(key)) byKey[key] = t
            }

            // 备份里的旧任务 id -> 库里的新任务 id
            val idMap = HashMap<Long, Long>()

            for (i in 0 until tasksArr.length()) {
                val o = tasksArr.optJSONObject(i) ?: continue
                val oldId = o.optLong("id", 0L)
                val name = o.optString("name", "").trim()
                if (name.isEmpty()) continue
                val type = normalizeType(o.optString("type", "count"))
                val key = taskKey(name, type)

                val matched = byKey[key]
                if (matched != null) {
                    if (oldId > 0L) idMap[oldId] = matched.id
                    continue
                }

                val t = Task(
                    name = name,
                    unit = o.optString("unit", ""),
                    type = type,
                    dailyTarget = readPositive(o, "dailyTarget", 1.0),
                    weight = o.optInt("weight", 1).coerceAtLeast(1),
                    schedule = normalizeSchedule(o.optString("schedule", "daily")),
                    weekdaysMask = o.optInt("weekdaysMask", 0) and 0x7F,
                    intervalDays = o.optInt("intervalDays", 2).coerceAtLeast(1),
                    anchorDate = normalizeDateOrEmpty(o.optString("anchorDate", "")),
                    monthDaysMask = o.optInt("monthDaysMask", 0) and 0x7FFFFFFF,
                    longTermGoal = readNonNegative(o, "longTermGoal", 0.0),
                    enabled = o.optBoolean("enabled", true),
                    sortOrder = o.optInt("sortOrder", 0),
                    quickSteps = o.optString("quickSteps", ""),
                    reminderTime = o.optString("reminderTime", ""),
                    accentTag = o.optString("accentTag", "")
                )
                val newId = db.insertTask(t)
                if (newId > 0L) {
                    if (oldId > 0L) idMap[oldId] = newId
                    byKey[key] = t
                    tasksImported++
                }
            }

            val tasksById = db.allTasks().associateBy { it.id }

            // 条目按 (task_id, date) upsert
            for (i in 0 until entriesArr.length()) {
                val o = entriesArr.optJSONObject(i) ?: continue
                val newTaskId = idMap[o.optLong("taskId", 0L)] ?: continue
                val dateStr = normalizeDateOrEmpty(o.optString("date", ""))
                if (dateStr.isEmpty()) continue

                val task = tasksById[newTaskId]
                var target = readNonNegative(o, "target", 0.0)
                if (target <= 0.0 && task != null) {
                    target = if (task.type == "once") 1.0 else maxOf(task.dailyTarget, 1.0)
                }
                val e = Entry(
                    taskId = newTaskId,
                    date = dateStr,
                    target = target,
                    done = readNonNegative(o, "done", 0.0),
                    status = normalizeStatus(o.optString("status", "active"))
                )
                if (db.insertEntry(e) > 0L) entriesImported++
            }

            // 计时记录：按 (task_id, date, started_at, duration_sec, mode) 去重后写入
            val seenSessions = HashSet<String>()
            for (s in db.allTimerSessions()) {
                seenSessions.add(sessionKey(s.taskId, s.date, s.startedAt, s.durationSec, s.mode))
            }
            for (i in 0 until sessionsArr.length()) {
                val o = sessionsArr.optJSONObject(i) ?: continue
                val newTaskId = idMap[o.optLong("taskId", 0L)] ?: continue
                val dateStr = normalizeDateOrEmpty(o.optString("date", ""))
                if (dateStr.isEmpty()) continue

                val s = TimerSession(
                    taskId = newTaskId,
                    date = dateStr,
                    startedAt = o.optLong("startedAt", 0L),
                    durationSec = o.optInt("durationSec", 0).coerceAtLeast(0),
                    mode = o.optString("mode", "focus")
                )
                val key = sessionKey(s.taskId, s.date, s.startedAt, s.durationSec, s.mode)
                if (!seenSessions.add(key)) continue
                if (db.insertTimerSession(s) > 0L) sessionsImported++
            }
        }

        val prefsObj = root.optJSONObject("prefs")
        if (prefsObj != null) {
            restorePrefs(context, prefsObj, replaceExisting)
        }

        return ImportResult(
            tasksImported = tasksImported,
            entriesImported = entriesImported,
            sessionsImported = sessionsImported
        )
    }

    private fun restorePrefs(context: Context, obj: JSONObject, clearFirst: Boolean) {
        val sp = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = sp.edit()
        if (clearFirst) editor.clear()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            when {
                value == null || value === JSONObject.NULL -> editor.remove(key)
                value is Boolean -> editor.putBoolean(key, value)
                value is Int -> editor.putInt(key, value)
                value is Long -> editor.putLong(key, value)
                value is Double -> editor.putFloat(key, value.toFloat())
                value is Float -> editor.putFloat(key, value)
                value is String -> editor.putString(key, value)
                value is JSONArray -> {
                    val set = HashSet<String>()
                    for (i in 0 until value.length()) set.add(value.optString(i, ""))
                    editor.putStringSet(key, set)
                }
                else -> editor.putString(key, value.toString())
            }
        }
        editor.apply()
    }

    // ---------------- 辅助 ----------------

    private fun taskKey(name: String, type: String): String =
        name.trim() + "\u0000" + type.trim()

    private fun sessionKey(
        taskId: Long,
        date: String,
        startedAt: Long,
        durationSec: Int,
        mode: String
    ): String = "$taskId|$date|$startedAt|$durationSec|${mode.trim().lowercase(Locale.US)}"

    private fun normalizeType(raw: String): String =
        when (raw.trim().lowercase(Locale.US)) {
            "time" -> "time"
            "once" -> "once"
            "count" -> "count"
            else -> "count"
        }

    private fun normalizeSchedule(raw: String): String =
        when (raw.trim().lowercase(Locale.US)) {
            "weekdays" -> "weekdays"
            "interval" -> "interval"
            "monthly" -> "monthly"
            "daily" -> "daily"
            else -> "daily"
        }

    private fun normalizeStatus(raw: String): String =
        when (raw.trim().lowercase(Locale.US)) {
            "active" -> "active"
            "done" -> "done"
            "failed" -> "failed"
            "voided" -> "voided"
            else -> "active"
        }

    private fun normalizeDateOrEmpty(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        return try {
            Plan.fmt(Plan.parse(s))
        } catch (e: Exception) {
            ""
        }
    }

    private fun readPositive(o: JSONObject, key: String, fallback: Double): Double {
        val v = o.optDouble(key, fallback)
        return if (v.isNaN() || v.isInfinite() || v <= 0.0) fallback else v
    }

    private fun readNonNegative(o: JSONObject, key: String, fallback: Double): Double {
        val v = o.optDouble(key, fallback)
        return if (v.isNaN() || v.isInfinite() || v < 0.0) fallback else v
    }
}
