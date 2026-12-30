package com.dsh.dailygoals

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import kotlin.math.roundToInt

/**
 * 每日目标原生桌面小组件（零第三方依赖，自动适配系统浅色/深色主题）：
 * - 展示当日日期、总完成率百分比、进度条与已完成项数
 * - 优先展示最多 3 条待推进或今日活跃目标，点击卡片直达主界面
 */
class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            updateOne(context, appWidgetManager, id)
        }
    }

    companion object {
        private val ROW_IDS = intArrayOf(R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3)

        fun updateAll(context: Context) {
            try {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, TodayWidgetProvider::class.java))
                if (ids == null || ids.isEmpty()) return
                for (id in ids) {
                    updateOne(appCtx, mgr, id)
                }
            } catch (e: Exception) {
                CrashLog.error(context, "Widget", "Update widget failed", e)
            }
        }

        private fun updateOne(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_today)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                5001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)

            val today = Prefs.today(context)
            views.setTextViewText(
                R.id.widget_date,
                "今日目标 · ${today.monthValue}月${today.dayOfMonth}日 ${weekdayCn(today.dayOfWeek)}"
            )

            val db = AppDb(context)
            try {
                val tasks = db.allTasks()
                val taskMap = tasks.associateBy { it.id }
                val entries = Plan.ensureDay(db, today)
                    .filter { it.status != "voided" && taskMap[it.taskId]?.enabled == true }

                val ratio = Plan.dayValue(entries, taskMap)
                val pct = (ratio * 100.0).roundToInt().coerceIn(0, 100)
                val doneCount = entries.count { it.target > 0.0 && it.done >= it.target }

                views.setTextViewText(R.id.widget_pct, "$pct%")
                views.setProgressBar(R.id.widget_bar, 100, pct, false)
                views.setTextViewText(
                    R.id.widget_sub,
                    if (entries.isEmpty()) "今天还没有目标 · 点此添加" else "已完成 $doneCount / ${entries.size} 项"
                )

                // 按任务 sortOrder 排序，未完成排在前面优先展示
                val ordered = entries.sortedWith(
                    compareBy<Entry> { it.target > 0.0 && it.done >= it.target }
                        .thenBy { taskMap[it.taskId]?.sortOrder ?: Int.MAX_VALUE }
                )

                if (ordered.isEmpty()) {
                    views.setViewVisibility(ROW_IDS[0], View.VISIBLE)
                    views.setTextViewText(ROW_IDS[0], "• 点击打开每日目标，创建你的第一个计划")
                    views.setViewVisibility(ROW_IDS[1], View.GONE)
                    views.setViewVisibility(ROW_IDS[2], View.GONE)
                } else {
                    for (i in ROW_IDS.indices) {
                        if (i < ordered.size) {
                            val e = ordered[i]
                            val t = taskMap[e.taskId]
                            val line = if (t != null) formatLine(t, e) else ""
                            views.setViewVisibility(ROW_IDS[i], View.VISIBLE)
                            views.setTextViewText(ROW_IDS[i], line)
                        } else {
                            views.setViewVisibility(ROW_IDS[i], View.GONE)
                        }
                    }
                }
            } finally {
                db.close()
            }

            mgr.updateAppWidget(widgetId, views)
        }

        private fun formatLine(t: Task, e: Entry): String {
            val done = e.target > 0.0 && e.done >= e.target
            val mark = if (done) "✓" else "○"
            if (t.type == "once") {
                return "$mark ${t.name}"
            }
            val unit = if (t.unit.isBlank()) "" else t.unit
            return "$mark ${t.name}  ${Plan.numberText(e.done)}/${Plan.numberText(e.target)}$unit"
        }

        private fun weekdayCn(d: DayOfWeek): String = when (d) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
    }
}
