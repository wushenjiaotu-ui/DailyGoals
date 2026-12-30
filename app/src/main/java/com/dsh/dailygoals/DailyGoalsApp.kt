package com.dsh.dailygoals

import android.app.Application

/** 应用入口：安装纯本地崩溃与故障诊断日志。 */
class DailyGoalsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
