package com.dsh.dailygoals

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 一个可重复出现的目标定义。 */
data class Task(
    var id: Long = 0L,
    var name: String = "",
    var unit: String = "",
    var type: String = "count",      // count 计数 / time 时长(分钟) / once 一次性
    var dailyTarget: Double = 1.0,
    var weight: Int = 1,
    var schedule: String = "daily",  // daily / weekdays / interval / monthly
    var weekdaysMask: Int = 0,       // bit0=周一 … bit6=周日
    var intervalDays: Int = 2,
    var anchorDate: String = "",     // yyyy-MM-dd
    var monthDaysMask: Int = 0,      // bit0=1号 … bit30=31号
    var longTermGoal: Double = 0.0,  // 0 表示没设长期总目标
    var enabled: Boolean = true,
    var sortOrder: Int = 0,
    var quickSteps: String = "",     // 逗号分隔的快捷步长，空表示用智能推荐
    var reminderTime: String = "",   // HH:mm，空表示不单独提醒
    var accentTag: String = ""       // 卡片强调色标签
) {
    fun scheduleLabel(): String = when (schedule) {
        "weekdays" -> {
            val names = arrayOf("一", "二", "三", "四", "五", "六", "日")
            val picked = (0..6).filter { (weekdaysMask and (1 shl it)) != 0 }
            if (picked.isEmpty()) "未选日子"
            else "每周" + picked.joinToString(" ") { names[it] }
        }
        "interval" -> "每 $intervalDays 天"
        "monthly" -> {
            val days = monthDaysList()
            if (days.isEmpty()) "未选日子"
            else "每月 " + days.joinToString("、") { it.toString() } + " 号"
        }
        else -> "每天"
    }

    fun typeLabel(): String = when (type) {
        "time" -> "时长"
        "once" -> "一次性"
        else -> "计数"
    }

    /** 已选的每月几号（1..31，升序）。 */
    fun monthDaysList(): List<Int> {
        val out = ArrayList<Int>()
        for (i in 0..30) {
            if ((monthDaysMask and (1 shl i)) != 0) out.add(i + 1)
        }
        return out
    }

    /**
     * 快捷加减步长：优先解析 quickSteps（逗号分隔正数，最多 3 个且去重）；
     * 没配置或全部非法时，按类型与目标量给出智能推荐。
     */
    fun resolvedQuickSteps(): List<Double> {
        val parsed = ArrayList<Double>()
        if (quickSteps.isNotBlank()) {
            val parts = quickSteps.split(',', '，', '、', ';', '；', ' ', '\t', '\n', '\r')
            for (p in parts) {
                val v = p.trim().toDoubleOrNull() ?: continue
                if (v.isNaN() || v.isInfinite() || v <= 0.0) continue
                if (parsed.none { Math.abs(it - v) < 1e-9 }) parsed.add(v)
                if (parsed.size >= 3) break
            }
        }
        if (parsed.isNotEmpty()) return parsed

        val recommended = when (type) {
            "once" -> listOf(1.0)
            "time" -> if (dailyTarget >= 30.0) {
                listOf(5.0, 15.0, 30.0)
            } else {
                listOf(5.0, 10.0, 20.0)
            }
            else -> when {
                dailyTarget <= 5.0 -> listOf(1.0, 2.0)
                dailyTarget <= 20.0 -> listOf(1.0, 5.0)
                dailyTarget <= 100.0 -> listOf(5.0, 10.0, 25.0)
                else -> listOf(10.0, 25.0, 50.0)
            }
        }
        val out = ArrayList<Double>()
        for (v in recommended) {
            if (v.isNaN() || v.isInfinite() || v <= 0.0) continue
            if (out.none { Math.abs(it - v) < 1e-9 }) out.add(v)
            if (out.size >= 3) break
        }
        return out
    }
}

/** 某一天（或顺延后挂在某天）的一条实例。 */
data class Entry(
    var id: Long = 0L,
    var taskId: Long = 0L,
    var date: String = "",           // 归属日期 yyyy-MM-dd
    var target: Double = 0.0,
    var done: Double = 0.0,
    var status: String = "active"    // active / done / failed / voided
)

/** 一次计时记录。 */
data class TimerSession(
    var id: Long = 0L,
    var taskId: Long = 0L,
    var date: String = "",           // 归属日期 yyyy-MM-dd
    var startedAt: Long = 0L,        // 开始时间 epoch millis
    var durationSec: Int = 0,        // 计时时长（秒）
    var mode: String = "focus"       // 计时模式
)

class AppDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "dailygoals.db"
        const val DB_VERSION = 2

        private const val SQL_CREATE_TASKS =
            "CREATE TABLE IF NOT EXISTS tasks (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "unit TEXT NOT NULL DEFAULT ''," +
                "type TEXT NOT NULL DEFAULT 'count'," +
                "daily_target REAL NOT NULL DEFAULT 1," +
                "weight INTEGER NOT NULL DEFAULT 1," +
                "schedule TEXT NOT NULL DEFAULT 'daily'," +
                "weekdays_mask INTEGER NOT NULL DEFAULT 0," +
                "interval_days INTEGER NOT NULL DEFAULT 2," +
                "anchor_date TEXT NOT NULL DEFAULT ''," +
                "month_days_mask INTEGER NOT NULL DEFAULT 0," +
                "long_term_goal REAL NOT NULL DEFAULT 0," +
                "enabled INTEGER NOT NULL DEFAULT 1," +
                "sort_order INTEGER NOT NULL DEFAULT 0," +
                "quick_steps TEXT NOT NULL DEFAULT ''," +
                "reminder_time TEXT NOT NULL DEFAULT ''," +
                "accent_tag TEXT NOT NULL DEFAULT ''" +
                ")"

        private const val SQL_CREATE_ENTRIES =
            "CREATE TABLE IF NOT EXISTS entries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "task_id INTEGER NOT NULL," +
                "date TEXT NOT NULL," +
                "target REAL NOT NULL DEFAULT 0," +
                "done REAL NOT NULL DEFAULT 0," +
                "status TEXT NOT NULL DEFAULT 'active'," +
                "UNIQUE(task_id, date)" +
                ")"

        private const val SQL_CREATE_TIMER_SESSIONS =
            "CREATE TABLE IF NOT EXISTS timer_sessions (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "task_id INTEGER NOT NULL," +
                "date TEXT NOT NULL," +
                "started_at INTEGER NOT NULL DEFAULT 0," +
                "duration_sec INTEGER NOT NULL DEFAULT 0," +
                "mode TEXT NOT NULL DEFAULT 'focus'" +
                ")"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_TASKS)
        db.execSQL(SQL_CREATE_ENTRIES)
        db.execSQL(SQL_CREATE_TIMER_SESSIONS)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_date ON entries(date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_task ON entries(task_id)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_entries_task_date_uniq ON entries(task_id, date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_timer_sessions_task ON timer_sessions(task_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_timer_sessions_date ON timer_sessions(date)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion >= DB_VERSION) return
        // SQLiteOpenHelper 本身已经开了事务；再包一层保证迁移要么全成要么全退。
        db.beginTransaction()
        try {
            if (oldVersion < 2) migrateToV2(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** v1 -> v2：补列、建计时表、去重 entries 并补唯一索引（全部幂等）。 */
    private fun migrateToV2(db: SQLiteDatabase) {
        val cols = tableColumns(db, "tasks")
        if (!cols.contains("month_days_mask")) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN month_days_mask INTEGER NOT NULL DEFAULT 0")
        }
        if (!cols.contains("quick_steps")) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN quick_steps TEXT NOT NULL DEFAULT ''")
        }
        if (!cols.contains("reminder_time")) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN reminder_time TEXT NOT NULL DEFAULT ''")
        }
        if (!cols.contains("accent_tag")) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN accent_tag TEXT NOT NULL DEFAULT ''")
        }

        db.execSQL(SQL_CREATE_TIMER_SESSIONS)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_date ON entries(date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_task ON entries(task_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_timer_sessions_task ON timer_sessions(task_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_timer_sessions_date ON timer_sessions(date)")

        // 老的 entries 没有唯一约束，先去重（同任务同日期只保留 id 最大的那条）。
        db.execSQL(
            "DELETE FROM entries WHERE id NOT IN " +
                "(SELECT MAX(id) FROM entries GROUP BY task_id, date)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_entries_task_date_uniq ON entries(task_id, date)")
    }

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val out = HashSet<String>()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val idx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (idx >= 0) out.add(c.getString(idx))
            }
        }
        return out
    }

    // ---------- tasks ----------

    private fun readTask(c: Cursor): Task = Task(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        unit = c.getString(c.getColumnIndexOrThrow("unit")),
        type = c.getString(c.getColumnIndexOrThrow("type")),
        dailyTarget = c.getDouble(c.getColumnIndexOrThrow("daily_target")),
        weight = c.getInt(c.getColumnIndexOrThrow("weight")),
        schedule = c.getString(c.getColumnIndexOrThrow("schedule")),
        weekdaysMask = c.getInt(c.getColumnIndexOrThrow("weekdays_mask")),
        intervalDays = c.getInt(c.getColumnIndexOrThrow("interval_days")),
        anchorDate = c.getString(c.getColumnIndexOrThrow("anchor_date")),
        monthDaysMask = c.getInt(c.getColumnIndexOrThrow("month_days_mask")),
        longTermGoal = c.getDouble(c.getColumnIndexOrThrow("long_term_goal")),
        enabled = c.getInt(c.getColumnIndexOrThrow("enabled")) != 0,
        sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order")),
        quickSteps = c.getString(c.getColumnIndexOrThrow("quick_steps")),
        reminderTime = c.getString(c.getColumnIndexOrThrow("reminder_time")),
        accentTag = c.getString(c.getColumnIndexOrThrow("accent_tag"))
    )

    fun allTasks(): List<Task> {
        val out = ArrayList<Task>()
        readableDatabase.rawQuery(
            "SELECT * FROM tasks ORDER BY sort_order ASC, id ASC", null
        ).use { c -> while (c.moveToNext()) out.add(readTask(c)) }
        return out
    }

    fun enabledTasks(): List<Task> {
        val out = ArrayList<Task>()
        readableDatabase.rawQuery(
            "SELECT * FROM tasks WHERE enabled=1 ORDER BY sort_order ASC, id ASC", null
        ).use { c -> while (c.moveToNext()) out.add(readTask(c)) }
        return out
    }

    fun taskById(id: Long): Task? {
        readableDatabase.rawQuery(
            "SELECT * FROM tasks WHERE id=?", arrayOf(id.toString())
        ).use { c ->
            return if (c.moveToFirst()) readTask(c) else null
        }
    }

    private fun taskValues(t: Task): ContentValues = ContentValues().apply {
        put("name", t.name)
        put("unit", t.unit)
        put("type", t.type)
        put("daily_target", t.dailyTarget)
        put("weight", t.weight)
        put("schedule", t.schedule)
        put("weekdays_mask", t.weekdaysMask)
        put("interval_days", t.intervalDays)
        put("anchor_date", t.anchorDate)
        put("month_days_mask", t.monthDaysMask)
        put("long_term_goal", t.longTermGoal)
        put("enabled", if (t.enabled) 1 else 0)
        put("sort_order", t.sortOrder)
        put("quick_steps", t.quickSteps)
        put("reminder_time", t.reminderTime)
        put("accent_tag", t.accentTag)
    }

    fun insertTask(t: Task): Long {
        val id = writableDatabase.insert("tasks", null, taskValues(t))
        if (id > 0L) t.id = id
        return id
    }

    fun updateTask(t: Task) {
        writableDatabase.update("tasks", taskValues(t), "id=?", arrayOf(t.id.toString()))
    }

    fun deleteTask(id: Long) {
        val args = arrayOf(id.toString())
        runInTransaction {
            writableDatabase.delete("timer_sessions", "task_id=?", args)
            writableDatabase.delete("entries", "task_id=?", args)
            writableDatabase.delete("tasks", "id=?", args)
        }
    }

    fun maxSortOrder(): Int {
        readableDatabase.rawQuery("SELECT MAX(sort_order) FROM tasks", null).use { c ->
            return if (c.moveToFirst() && !c.isNull(0)) c.getInt(0) else 0
        }
    }

    /** 按传入顺序批量重排任务（事务内完成）。 */
    fun updateSortOrders(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        runInTransaction {
            for ((index, id) in orderedIds.withIndex()) {
                val cv = ContentValues().apply { put("sort_order", index) }
                writableDatabase.update("tasks", cv, "id=?", arrayOf(id.toString()))
            }
        }
    }

    // ---------- entries ----------

    private fun readEntry(c: Cursor): Entry = Entry(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        taskId = c.getLong(c.getColumnIndexOrThrow("task_id")),
        date = c.getString(c.getColumnIndexOrThrow("date")),
        target = c.getDouble(c.getColumnIndexOrThrow("target")),
        done = c.getDouble(c.getColumnIndexOrThrow("done")),
        status = c.getString(c.getColumnIndexOrThrow("status"))
    )

    fun entriesForDate(date: String): List<Entry> {
        val out = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE date=? ORDER BY id ASC", arrayOf(date)
        ).use { c -> while (c.moveToNext()) out.add(readEntry(c)) }
        return out
    }

    fun entryForTaskDate(taskId: Long, date: String): Entry? {
        readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE task_id=? AND date=? ORDER BY id DESC LIMIT 1",
            arrayOf(taskId.toString(), date)
        ).use { c -> return if (c.moveToFirst()) readEntry(c) else null }
    }

    fun entryById(id: Long): Entry? {
        readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE id=?", arrayOf(id.toString())
        ).use { c -> return if (c.moveToFirst()) readEntry(c) else null }
    }

    fun activeEntriesBefore(date: String): List<Entry> {
        val out = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE status='active' AND date<? ORDER BY date ASC, id ASC",
            arrayOf(date)
        ).use { c -> while (c.moveToNext()) out.add(readEntry(c)) }
        return out
    }

    fun entriesBetween(from: String, to: String): List<Entry> {
        val out = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE date>=? AND date<=? ORDER BY date ASC, id ASC",
            arrayOf(from, to)
        ).use { c -> while (c.moveToNext()) out.add(readEntry(c)) }
        return out
    }

    fun allEntries(): List<Entry> {
        val out = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT * FROM entries ORDER BY date ASC, id ASC", null
        ).use { c -> while (c.moveToNext()) out.add(readEntry(c)) }
        return out
    }

    /**
     * 写入一条记录。由于 (task_id, date) 唯一，已存在时改为覆盖更新那一行，
     * 不会因为唯一约束抛异常。
     */
    fun insertEntry(e: Entry): Long {
        val existing = entryForTaskDate(e.taskId, e.date)
        if (existing != null) {
            val cv = ContentValues().apply {
                put("target", e.target)
                put("done", e.done)
                put("status", e.status)
            }
            writableDatabase.update("entries", cv, "id=?", arrayOf(existing.id.toString()))
            e.id = existing.id
            return existing.id
        }
        val cv = ContentValues().apply {
            put("task_id", e.taskId)
            put("date", e.date)
            put("target", e.target)
            put("done", e.done)
            put("status", e.status)
        }
        val id = writableDatabase.insertWithOnConflict(
            "entries", null, cv, SQLiteDatabase.CONFLICT_REPLACE
        )
        if (id > 0L) e.id = id
        return id
    }

    fun updateEntry(e: Entry) {
        val cv = ContentValues().apply {
            put("date", e.date)
            put("target", e.target)
            put("done", e.done)
            put("status", e.status)
        }
        writableDatabase.update("entries", cv, "id=?", arrayOf(e.id.toString()))
    }

    fun setEntryStatus(id: Long, status: String) {
        val cv = ContentValues().apply { put("status", status) }
        writableDatabase.update("entries", cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteEntry(id: Long) {
        writableDatabase.delete("entries", "id=?", arrayOf(id.toString()))
    }

    /** 每个任务累计完成量（作废的不算）。 */
    fun doneTotals(): Map<Long, Double> {
        val out = HashMap<Long, Double>()
        readableDatabase.rawQuery(
            "SELECT task_id, SUM(done) AS s FROM entries WHERE status<>'voided' GROUP BY task_id",
            null
        ).use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = c.getDouble(1)
        }
        return out
    }

    /** 某个任务的历史记录，最近的在最前。 */
    fun entriesForTask(taskId: Long, limit: Int = 90): List<Entry> {
        if (limit <= 0) return emptyList()
        val out = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE task_id=? ORDER BY date DESC, id DESC LIMIT ?",
            arrayOf(taskId.toString(), limit.toString())
        ).use { c -> while (c.moveToNext()) out.add(readEntry(c)) }
        return out
    }

    /** 达标天数与有记录天数（作废的不算）。Pair(达标, 总数) */
    fun taskDayCounts(taskId: Long): Pair<Int, Int> {
        readableDatabase.rawQuery(
            "SELECT COUNT(*), " +
                "SUM(CASE WHEN target>0 AND done>=target THEN 1 ELSE 0 END) " +
                "FROM entries WHERE task_id=? AND status<>'voided'",
            arrayOf(taskId.toString())
        ).use { c ->
            if (!c.moveToFirst()) return Pair(0, 0)
            val total = c.getInt(0)
            val reached = if (c.isNull(1)) 0 else c.getInt(1)
            return Pair(reached, total)
        }
    }

    // ---------- timer_sessions ----------

    private fun readSession(c: Cursor): TimerSession = TimerSession(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        taskId = c.getLong(c.getColumnIndexOrThrow("task_id")),
        date = c.getString(c.getColumnIndexOrThrow("date")),
        startedAt = c.getLong(c.getColumnIndexOrThrow("started_at")),
        durationSec = c.getInt(c.getColumnIndexOrThrow("duration_sec")),
        mode = c.getString(c.getColumnIndexOrThrow("mode"))
    )

    fun insertTimerSession(s: TimerSession): Long {
        val cv = ContentValues().apply {
            put("task_id", s.taskId)
            put("date", s.date)
            put("started_at", s.startedAt)
            put("duration_sec", s.durationSec)
            put("mode", s.mode)
        }
        val id = writableDatabase.insert("timer_sessions", null, cv)
        if (id > 0L) s.id = id
        return id
    }

    fun sessionsForTask(taskId: Long, limit: Int = 30): List<TimerSession> {
        if (limit <= 0) return emptyList()
        val out = ArrayList<TimerSession>()
        readableDatabase.rawQuery(
            "SELECT * FROM timer_sessions WHERE task_id=? " +
                "ORDER BY started_at DESC, id DESC LIMIT ?",
            arrayOf(taskId.toString(), limit.toString())
        ).use { c -> while (c.moveToNext()) out.add(readSession(c)) }
        return out
    }

    fun allTimerSessions(): List<TimerSession> {
        val out = ArrayList<TimerSession>()
        readableDatabase.rawQuery(
            "SELECT * FROM timer_sessions ORDER BY started_at ASC, id ASC", null
        ).use { c -> while (c.moveToNext()) out.add(readSession(c)) }
        return out
    }

    // ---------- 事务与清库 ----------

    /** 在一个事务里执行多步写操作，异常时整体回滚。 */
    fun runInTransaction(block: () -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 清空三张表（覆盖导入备份用），整体在一个事务里。 */
    fun clearAllData() {
        runInTransaction {
            writableDatabase.delete("timer_sessions", null, null)
            writableDatabase.delete("entries", null, null)
            writableDatabase.delete("tasks", null, null)
        }
    }
}
