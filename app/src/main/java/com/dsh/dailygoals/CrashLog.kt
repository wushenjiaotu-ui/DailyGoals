package com.dsh.dailygoals

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 极轻量纯本地故障诊断日志：
 * - 挂接全局未捕获异常监听（记完完整堆栈后原样交回系统默认处理，绝不吞崩溃）
 * - 自动写入私有目录 filesDir/logs/diagnostics.log，超过 256 KB 自动截断保留最新 160 KB
 * - 支持在设置页一键导出 .txt 文件或一键复制全文，方便免电脑排查 Bug
 */
object CrashLog {

    private const val MAX_BYTES = 256 * 1024L
    private const val KEEP_BYTES = 160 * 1024
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    private val lock = Any()

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(lock) {
            if (installed) return
            val appCtx = context.applicationContext
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    recordCrash(appCtx, thread.name, throwable)
                } catch (_: Exception) {
                }
                previous?.uncaughtException(thread, throwable)
            }
            installed = true
            info(appCtx, "App", "Process started (v${Backup.APP_VERSION}, Android ${Build.VERSION.RELEASE}/API ${Build.VERSION.SDK_INT})")
        }
    }

    fun info(context: Context, tag: String, message: String) {
        append(context, "I", tag, message, null)
    }

    fun error(context: Context, tag: String, message: String, tr: Throwable? = null) {
        append(context, "E", tag, message, tr)
    }

    private fun recordCrash(context: Context, threadName: String, tr: Throwable) {
        append(context, "CRASH", threadName, "Uncaught exception", tr)
    }

    private fun logFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "logs")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "diagnostics.log")
    }

    private fun append(context: Context, level: String, tag: String, message: String, tr: Throwable?) {
        val ts = try {
            LocalDateTime.now().format(TIME_FMT)
        } catch (_: Exception) {
            System.currentTimeMillis().toString()
        }
        val sb = StringBuilder(256)
        sb.append(ts).append(" [").append(level).append("] ").append(tag).append(": ").append(message).append('\n')
        if (tr != null) {
            val sw = StringWriter()
            tr.printStackTrace(PrintWriter(sw))
            sb.append(sw.toString())
            if (!sb.endsWith("\n")) sb.append('\n')
        }
        synchronized(lock) {
            try {
                val f = logFile(context)
                f.appendText(sb.toString(), StandardCharsets.UTF_8)
                trimIfNeeded(f)
            } catch (_: Exception) {
            }
        }
    }

    private fun trimIfNeeded(file: File) {
        if (!file.exists() || file.length() <= MAX_BYTES) return
        val all = file.readBytes()
        if (all.size <= KEEP_BYTES) return
        val start = (all.size - KEEP_BYTES).coerceAtLeast(0)
        // 从下一个换行符开始保留，避免把首行截断成乱码
        var aligned = start
        while (aligned < all.size && all[aligned] != '\n'.code.toByte()) {
            aligned++
        }
        if (aligned < all.size - 1) aligned++ else aligned = start
        file.writeBytes(all.copyOfRange(aligned, all.size))
    }

    fun sizeLabel(context: Context): String {
        val f = logFile(context)
        if (!f.exists() || f.length() == 0L) return "暂无记录"
        val bytes = f.length()
        return if (bytes < 1024L) {
            "${bytes} B"
        } else {
            String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        }
    }

    fun previewText(context: Context, maxChars: Int = 6000): String {
        val raw = readRaw(context)
        if (raw.isBlank()) return "当前没有异常或诊断日志。"
        return if (raw.length <= maxChars) raw
        else "……（更早记录请点击「导出日志」查看完整文件）\n\n" + raw.takeLast(maxChars)
    }

    fun buildExportText(context: Context): String {
        val appCtx = context.applicationContext
        val now = try {
            LocalDateTime.now().format(TIME_FMT)
        } catch (_: Exception) {
            System.currentTimeMillis().toString()
        }
        val sb = StringBuilder(2048)
        sb.append("========================================\n")
        sb.append("DailyGoals 诊断日志报告\n")
        sb.append("导出时间: ").append(now).append('\n')
        sb.append("应用版本: v").append(Backup.APP_VERSION).append('\n')
        sb.append("设备型号: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append("系统版本: Android ").append(Build.VERSION.RELEASE)
            .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("外观主题: ").append(Prefs.themeMode(appCtx))
            .append(" | 翻篇时间: ").append(Prefs.rolloverText(appCtx)).append('\n')
        sb.append("通知权限: ").append(if (Reminder.hasNotifyPermission(appCtx)) "已开启" else "未开启")
            .append(" | 电池白名单: ").append(if (Reminder.batteryUnrestricted(appCtx)) "已放行" else "受限").append('\n')
        sb.append("全局提醒: ").append(Prefs.remindSummaryText(appCtx)).append('\n')
        sb.append("========================================\n\n")
        val raw = readRaw(appCtx)
        if (raw.isBlank()) {
            sb.append("（暂无运行日志或崩溃记录）\n")
        } else {
            sb.append(raw)
        }
        return sb.toString()
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                val f = logFile(context)
                if (f.exists()) f.writeText("", StandardCharsets.UTF_8)
            } catch (_: Exception) {
            }
        }
    }

    private fun readRaw(context: Context): String = synchronized(lock) {
        try {
            val f = logFile(context)
            if (!f.exists()) "" else f.readText(StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }
}
