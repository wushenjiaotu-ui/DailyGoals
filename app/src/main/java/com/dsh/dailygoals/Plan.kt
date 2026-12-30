package com.dsh.dailygoals

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** 热力图 / 趋势图上的一天。 */
data class DayPoint(
    val date: LocalDate,
    val value: Double,
    val hasValidRecord: Boolean,
    val overAchieved: Boolean
)

/** 某个时间窗口的汇总：平均分既给「有记录的天」也给「日历天数」，消除分母歧义。 */
data class PeriodSummary(
    val recordedAvg: Double,
    val recordedDays: Int,
    val calendarAvg: Double,
    val calendarDays: Int,
    val dailyPoints: List<DayPoint>
)

/** 周期判断、每日实例生成、欠账处置、三层进度计算。 */
object Plan {

    private val FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun fmt(d: LocalDate): String = d.format(FMT)

    fun parse(s: String): LocalDate = LocalDate.parse(s.trim(), FMT)

    /** 这个任务在指定日期是否应该出现。 */
    fun shouldAppear(task: Task, date: LocalDate): Boolean {
        if (!task.enabled) return false
        return when (task.schedule) {
            "weekdays" -> (task.weekdaysMask and (1 shl (date.dayOfWeek.value - 1))) != 0
            "interval" -> {
                if (task.anchorDate.isBlank()) return true
                val anchor = try {
                    parse(task.anchorDate)
                } catch (e: Exception) {
                    return true
                }
                val days = ChronoUnit.DAYS.between(anchor, date)
                val n = if (task.intervalDays < 1) 1 else task.intervalDays
                days >= 0 && days % n == 0L
            }
            "monthly" -> appearsOnMonthDay(task.monthDaysMask, date)
            else -> true
        }
    }

    /**
     * 按月：bit0..bit30 对应 1..31 号。
     * 小月月末自动吸附所有大于当月天数的已选日期（例如选了 31 号，2 月 28/29 号也出现）。
     */
    private fun appearsOnMonthDay(mask: Int, date: LocalDate): Boolean {
        if (mask == 0) return false
        val dom = date.dayOfMonth
        if ((mask and (1 shl (dom - 1))) != 0) return true
        val last = date.lengthOfMonth()
        if (dom == last) {
            for (d in (last + 1)..31) {
                if ((mask and (1 shl (d - 1))) != 0) return true
            }
        }
        return false
    }

    /**
     * 打开软件时先处理跨天欠账。
     * 每日 / 一次性任务返回给调用方让主人决定；周期任务直接把漏掉的判作废（记为 failed）。
     */
    fun collectStaleEntries(db: AppDb, today: LocalDate): List<Pair<Entry, Task>> {
        val ds = fmt(today)
        val pending = ArrayList<Pair<Entry, Task>>()
        db.runInTransaction {
            val tasks = db.allTasks().associateBy { it.id }
            for (e in db.activeEntriesBefore(ds)) {
                val t = tasks[e.taskId]
                if (t == null) {
                    db.setEntryStatus(e.id, "voided")
                } else if (t.type == "once" || t.schedule == "daily") {
                    pending.add(Pair(e, t))
                } else {
                    // 周期任务没做完：作废，但保留已经做过的量。
                    db.setEntryStatus(e.id, "failed")
                }
            }
        }
        return pending
    }

    /**
     * 主人选择「原样接着挂」。
     * 今天已经有同任务条目时，只把没做完的剩余量结转过去，避免目标被重复累加。
     */
    fun keepEntry(db: AppDb, e: Entry, today: LocalDate) {
        val ds = fmt(today)
        db.runInTransaction {
            val same = db.entriesForDate(ds).firstOrNull { it.taskId == e.taskId && it.id != e.id }
            if (same != null) {
                val remain = maxOf(0.0, e.target - e.done)
                if (remain > 0.0) {
                    val merged = same.target + remain
                    if (merged > 0.0) same.target = merged
                }
                if (same.target <= 0.0) same.target = maxOf(e.target, 1.0)
                refreshStatus(same)
                db.updateEntry(same)
                db.deleteEntry(e.id)
            } else {
                val moved = e.copy(date = ds)
                if (moved.target <= 0.0) moved.target = maxOf(e.target, 1.0)
                refreshStatus(moved)
                if (moved.id > 0L) db.updateEntry(moved) else db.insertEntry(moved)
            }
        }
    }

    /** 主人选择「判为过期作废」。 */
    fun voidEntry(db: AppDb, e: Entry) {
        db.setEntryStatus(e.id, "voided")
        e.status = "voided"
    }

    /** 生成指定日期该出现的条目，已存在的跳过。 */
    fun ensureDay(db: AppDb, date: LocalDate): List<Entry> {
        val ds = fmt(date)
        db.runInTransaction { fillDay(db, date) }
        return db.entriesForDate(ds)
    }

    private fun fillDay(db: AppDb, date: LocalDate) {
        val ds = fmt(date)
        val existing = HashSet<Long>()
        for (e in db.entriesForDate(ds)) existing.add(e.taskId)
        for (t in db.allTasks()) {
            if (!t.enabled) continue
            if (existing.contains(t.id)) continue
            if (!shouldAppear(t, date)) continue
            db.insertEntry(newEntry(t, ds))
            existing.add(t.id)
        }
    }

    private fun newEntry(t: Task, dateStr: String): Entry = Entry(
        taskId = t.id,
        date = dateStr,
        target = if (t.type == "once") 1.0 else t.dailyTarget,
        done = 0.0,
        status = "active"
    )

    /**
     * 取（没有就建）某任务在某一天的条目。
     * 用于任意历史日补卡，或者未来日提前记账。
     */
    fun ensureEntryForTaskDate(db: AppDb, task: Task, date: LocalDate): Entry {
        val ds = fmt(date)
        val existing = db.entryForTaskDate(task.id, ds)
        if (existing != null) return existing
        val e = newEntry(task, ds)
        val id = db.insertEntry(e)
        if (id > 0L) {
            e.id = id
            return e
        }
        return db.entryForTaskDate(task.id, ds) ?: e
    }

    /** 刷新一条条目的完成状态（已作废/失败的保持不变，目标为 0 时不会误判达标）。 */
    fun refreshStatus(e: Entry) {
        if (e.status == "voided" || e.status == "failed") return
        e.status = if (e.target > 0.0 && e.done >= e.target) "done" else "active"
    }

    /**
     * 快捷加减：done 下限为 0。
     * 返回 (新条目, 旧 done)，旧值可用于撤销。
     */
    fun adjustEntry(db: AppDb, entryId: Long, delta: Double): Pair<Entry, Double>? {
        if (delta.isNaN() || delta.isInfinite()) return null
        val e = db.entryById(entryId) ?: return null
        val old = e.done
        val next = (old + delta).coerceAtLeast(0.0)
        if (next == old) return Pair(e, old)
        e.done = next
        refreshStatus(e)
        db.updateEntry(e)
        return Pair(e, old)
    }

    /** 直接把某条记录改成新的完成量。 */
    fun setEntryDone(db: AppDb, entryId: Long, newDone: Double): Entry? {
        val e = db.entryById(entryId) ?: return null
        val safe = if (newDone.isNaN() || newDone.isInfinite()) 0.0 else newDone.coerceAtLeast(0.0)
        e.done = safe
        refreshStatus(e)
        db.updateEntry(e)
        return e
    }

    /**
     * 一次性任务打勾/取消打勾。
     * 返回 (新条目, 旧 done)。
     */
    fun toggleOnceEntry(db: AppDb, entryId: Long): Pair<Entry, Double>? {
        val e = db.entryById(entryId) ?: return null
        val old = e.done
        val target = if (e.target > 0.0) e.target else 1.0
        val next = if (old >= target) 0.0 else target
        e.done = next
        if (e.status == "voided" || e.status == "failed") e.status = "active"
        refreshStatus(e)
        db.updateEntry(e)
        return Pair(e, old)
    }

    /** 单日目标：各任务按权重汇总，每条封顶 100%。 */
    fun dayValue(entries: List<Entry>, tasks: Map<Long, Task>): Double {
        var wsum = 0.0
        var vsum = 0.0
        for (e in entries) {
            if (e.status == "voided") continue
            val t = tasks[e.taskId] ?: continue
            if (!t.enabled) continue
            val w = (if (t.weight < 1) 1 else t.weight).toDouble()
            val ratio = if (e.target <= 0.0) 0.0 else (e.done / e.target).coerceIn(0.0, 1.0)
            wsum += w
            vsum += w * ratio
        }
        return if (wsum <= 0.0) 0.0 else vsum / wsum
    }

    /**
     * 最近 days 天的汇总。
     * recordedDays 只算「有有效记录」的天（排除纯 voided、纯停用任务的日期）；
     * calendarDays 是窗口内的全部日历天（没记录的天按 0 分计入 calendarAvg）。
     */
    fun periodSummary(db: AppDb, tasks: List<Task>, today: LocalDate, days: Int): PeriodSummary {
        val n = if (days < 1) 1 else days
        val from = today.minusDays((n - 1).toLong())
        val points = buildPoints(db, tasks.associateBy { it.id }, from, today)

        var recSum = 0.0
        var recDays = 0
        var calSum = 0.0
        for (p in points) {
            calSum += p.value
            if (p.hasValidRecord) {
                recSum += p.value
                recDays++
            }
        }
        val calDays = points.size
        return PeriodSummary(
            recordedAvg = if (recDays > 0) recSum / recDays else 0.0,
            recordedDays = recDays,
            calendarAvg = if (calDays > 0) calSum / calDays else 0.0,
            calendarDays = calDays,
            dailyPoints = points
        )
    }

    /**
     * 热力图序列：从包含 today 的那一周往前推 weeks 周。
     * 严格按周一对齐，右端到 today（不含未来）。
     */
    fun heatmapSeries(db: AppDb, tasks: List<Task>, today: LocalDate, weeks: Int = 12): List<DayPoint> {
        val w = if (weeks < 1) 1 else weeks
        val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val start = thisMonday.minusWeeks((w - 1).toLong())
        return buildPoints(db, tasks.associateBy { it.id }, start, today)
    }

    private fun buildPoints(
        db: AppDb,
        tasks: Map<Long, Task>,
        from: LocalDate,
        to: LocalDate
    ): List<DayPoint> {
        if (to.isBefore(from)) return emptyList()
        val byDate = db.entriesBetween(fmt(from), fmt(to)).groupBy { it.date }
        val out = ArrayList<DayPoint>()
        var d = from
        while (!d.isAfter(to)) {
            val ds = fmt(d)
            val list = byDate[ds] ?: emptyList()
            var valid = false
            var over = false
            for (e in list) {
                if (e.status == "voided") continue
                val t = tasks[e.taskId] ?: continue
                if (!t.enabled) continue
                valid = true
                if (e.target > 0.0 && e.done > e.target) {
                    over = true
                }
            }
            val value = if (list.isEmpty()) 0.0 else dayValue(list, tasks)
            out.add(
                DayPoint(
                    date = d,
                    value = value,
                    hasValidRecord = valid,
                    overAchieved = over
                )
            )
            d = d.plusDays(1)
        }
        return out
    }

    /** 最近 N 天平均分（只算有记录的天，兼容保留）。 */
    fun averageOver(db: AppDb, tasks: List<Task>, today: LocalDate, days: Int): Double =
        periodSummary(db, tasks, today, days).recordedAvg

    /** 旧签名兼容：自动读取全部任务。 */
    fun averageOver(db: AppDb, today: LocalDate, days: Int): Double =
        averageOver(db, db.allTasks(), today, days)

    /** 长期（终身）目标合计进度：只统计启用中且设了长期目标的任务。 */
    fun lifetimeValue(tasks: List<Task>, totals: Map<Long, Double>): Double {
        var goal = 0.0
        var done = 0.0
        for (t in tasks) {
            if (!t.enabled || t.longTermGoal <= 0.0) continue
            goal += t.longTermGoal
            done += totals[t.id] ?: 0.0
        }
        return if (goal <= 0.0) 0.0 else done / goal
    }

    /** 旧签名兼容：直接从库里取任务与累计量。 */
    fun lifetimeValue(db: AppDb): Double = lifetimeValue(db.allTasks(), db.doneTotals())

    /** 某任务自己的当天进度比例（可超过 1）。 */
    fun taskRatio(e: Entry): Double =
        if (e.target <= 0.0) 0.0 else maxOf(0.0, e.done) / e.target

    fun numberText(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "0"
        val whole = Math.floor(v)
        return if (v == whole && Math.abs(v) < 9.0e15) v.toLong().toString()
        else String.format(Locale.US, "%.1f", v)
    }
}
