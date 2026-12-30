package com.dsh.dailygoals

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * 主界面「设置」标签页渲染器：
 * - 外观主题（跟随系统 / 浅色 / 深色）
 * - 每日翻篇时间（支持精确到分钟）
 * - 多时段全局提醒管理（新增/编辑/开关/删除 + 倒计时 + 通知权限/电池白名单引导）
 * - 本地 JSON 备份导出与导入恢复
 * - 使用说明与版本信息
 */
object MainSettingsTab {

    interface Callbacks {
        fun onSelectTheme(mode: String)
        fun onPickRollover()
        fun onAddGlobalSlot()
        fun onEditGlobalSlot(slot: GlobalSlot)
        fun onToggleGlobalSlot(slot: GlobalSlot)
        fun onRequestNotifyPermission()
        fun onAskIgnoreBattery()
        fun onExportBackup()
        fun onImportBackup()
        fun onOpenGuide()
        fun onOpenDiagnostics()
    }

    fun render(
        activity: Activity,
        parent: LinearLayout,
        p: Ui.Palette,
        cb: Callbacks
    ) {
        // 1. 页头
        val title = TextView(activity).apply {
            text = "设置与备份"
            Ui.styleTitle(this, p)
            setPadding(dp(activity, 2), dp(activity, 4), 0, dp(activity, 2))
        }
        val subtitle = TextView(activity).apply {
            text = "外观主题、翻篇规则、提醒与本地备份"
            Ui.styleCaption(this, p)
            setPadding(dp(activity, 2), 0, 0, dp(activity, 16))
        }
        parent.addView(title)
        parent.addView(subtitle)

        // 2. 外观主题卡
        parent.addView(buildThemeCard(activity, p, cb))

        // 3. 翻篇规则卡
        parent.addView(buildRolloverCard(activity, p, cb))

        // 4. 多时段全局提醒卡
        parent.addView(buildRemindersCard(activity, p, cb))

        // 5. 本地 JSON 备份恢复卡
        parent.addView(buildBackupCard(activity, p, cb))

        // 6. 使用说明与版本卡
        parent.addView(buildAboutCard(activity, p, cb))
    }

    private fun buildThemeCard(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val card = sectionCard(activity, p, "外观主题")
        val current = Prefs.themeMode(activity)

        val seg = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.subtleSurface(activity, p, 14f)
            setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3))
        }
        val modes = listOf(
            Triple("system", "跟随系统", Icons.Kind.SETTINGS),
            Triple("light", "素纸浅色", Icons.Kind.SUN),
            Triple("dark", "午夜深色", Icons.Kind.MOON)
        )
        for ((mode, label, icon) in modes) {
            val selected = current == mode
            val btn = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(activity, 6), dp(activity, 10), dp(activity, 6), dp(activity, 10))
                background = if (selected) {
                    Ui.cardSurface(activity, p, 11f)
                } else {
                    Ui.ripple(activity, 0x00000000, 11f, p.ripple)
                }
                setOnClickListener {
                    if (!selected) {
                        Ui.hapticTick(this)
                        cb.onSelectTheme(mode)
                    }
                }
            }
            val iv = ImageView(activity).apply {
                setImageDrawable(
                    Icons.drawable(activity, icon, if (selected) p.accent else p.muted, 15f, selected)
                )
            }
            val tv = TextView(activity).apply {
                text = label
                textSize = 12.5f
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) p.ink else p.muted)
                setPadding(dp(activity, 5), 0, 0, 0)
            }
            btn.addView(iv, LinearLayout.LayoutParams(dp(activity, 15), dp(activity, 15)))
            btn.addView(tv)
            seg.addView(btn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        card.addView(seg)
        return card
    }

    private fun buildRolloverCard(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val card = sectionCard(activity, p, "每日翻篇时间")
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleOn(Ui.subtleSurface(activity, p, 14f), p.ripple, Ui.dpF(activity, 14f))
            setPadding(dp(activity, 14), dp(activity, 13), dp(activity, 14), dp(activity, 13))
            Ui.attachPressScale(this)
            setOnClickListener { cb.onPickRollover() }
        }
        val left = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        left.addView(TextView(activity).apply {
            text = "次日几点算新的一天"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
        })
        left.addView(TextView(activity).apply {
            text = "支持精确到分钟；熬夜党设成 04:00 就不怕过零点断签"
            Ui.styleCaption(this, p)
            setPadding(0, dp(activity, 2), 0, 0)
        })
        row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val valTv = TextView(activity).apply {
            text = Prefs.rolloverText(activity)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
            Ui.tabular(this)
            setPadding(dp(activity, 10), 0, 0, 0)
        }
        row.addView(valTv)
        card.addView(row)
        return card
    }

    private fun buildRemindersCard(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(activity, p, 20f)
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16))
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 12) }

        // 标题 + 新增时段按钮
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(activity, 12))
        }
        val title = TextView(activity).apply {
            text = "全局每日提醒"
            Ui.styleSection(this, p)
        }
        val addBtn = TextView(activity).apply {
            text = "+ 添加时段"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
            setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5))
            background = Ui.rippleOn(
                Ui.rounded(p.accentSoft, Ui.dpF(activity, 10f)),
                p.ripple,
                Ui.dpF(activity, 10f)
            )
            Ui.attachPressScale(this)
            setOnClickListener { cb.onAddGlobalSlot() }
        }
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(addBtn)
        card.addView(head)

        // 权限与省电提醒条
        if (!Reminder.hasNotifyPermission(activity)) {
            card.addView(
                noticeBanner(
                    activity,
                    p.danger,
                    p.dangerSoft,
                    "通知权限未开启，提醒将无法弹出",
                    "去开启"
                ) { cb.onRequestNotifyPermission() }
            )
        } else if (!Reminder.batteryUnrestricted(activity)) {
            card.addView(
                noticeBanner(
                    activity,
                    p.gold,
                    p.goldSoft,
                    "系统省电策略可能延迟后台提醒",
                    "放行"
                ) { cb.onAskIgnoreBattery() }
            )
        }

        val slots = Prefs.globalReminders(activity)
        if (slots.isEmpty()) {
            card.addView(TextView(activity).apply {
                text = "暂无全局提醒时段。点击右上角「+ 添加时段」可设置多个每日催办时刻，也可在单个目标编辑页配置专属提醒。"
                Ui.styleCaption(this, p)
            })
        } else {
            for ((idx, slot) in slots.withIndex()) {
                val timeStr = String.format(Locale.US, "%02d:%02d", slot.hour, slot.minute)
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.rippleOn(
                        Ui.subtleSurface(activity, p, 14f),
                        p.ripple,
                        Ui.dpF(activity, 14f)
                    )
                    setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 12), dp(activity, 12))
                    setOnClickListener { cb.onEditGlobalSlot(slot) }
                }
                row.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp(activity, 8)
                }

                val bell = ImageView(activity).apply {
                    setImageDrawable(
                        Icons.drawable(
                            activity,
                            Icons.Kind.BELL,
                            if (slot.enabled) p.accent else p.mutedSoft,
                            18f,
                            slot.enabled
                        )
                    )
                }
                row.addView(bell, LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)))

                val info = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(activity, 12), 0, dp(activity, 8), 0)
                }
                info.addView(TextView(activity).apply {
                    text = timeStr
                    textSize = 18f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (slot.enabled) p.ink else p.muted)
                    Ui.tabular(this)
                })
                info.addView(TextView(activity).apply {
                    text = if (slot.enabled) {
                        Reminder.countdownTo(slot.hour, slot.minute)
                    } else {
                        "已暂停 · 点击编辑或删除"
                    }
                    Ui.styleCaption(this, p)
                    Ui.tabular(this)
                })
                row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                // 开关胶囊
                val pill = TextView(activity).apply {
                    text = if (slot.enabled) "已开" else "已关"
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (slot.enabled) p.onAccent else p.muted)
                    setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
                    background = Ui.rippleOn(
                        Ui.rounded(if (slot.enabled) p.accent else p.mutedBg, Ui.dpF(activity, 12f)),
                        p.ripple,
                        Ui.dpF(activity, 12f)
                    )
                    Ui.attachPressScale(this)
                    setOnClickListener { cb.onToggleGlobalSlot(slot) }
                }
                row.addView(pill)
                card.addView(row)
            }

            card.addView(TextView(activity).apply {
                text = "点击时段可修改时间或删除；单任务独立提醒可在各目标编辑页配置。"
                Ui.styleCaption(this, p)
                setPadding(dp(activity, 2), dp(activity, 10), 0, 0)
            })
        }
        return card
    }

    private fun buildBackupCard(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val card = sectionCard(activity, p, "本地数据备份")
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val exportBtn = backupActionButton(
            activity, p, Icons.Kind.BACKUP, "导出 JSON", "保存到手机文件", p.accent, p.accentSoft
        ) { cb.onExportBackup() }
        val importBtn = backupActionButton(
            activity, p, Icons.Kind.RESTORE, "导入恢复", "合并或覆盖恢复", p.ok, p.okSoft
        ) { cb.onImportBackup() }

        row.addView(
            exportBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(activity, 8)
            }
        )
        row.addView(
            importBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        card.addView(row)

        card.addView(TextView(activity).apply {
            text = "完全离线保存在本地，涵盖所有目标、历史打卡、专注计时与提醒偏好，换机无忧。"
            Ui.styleCaption(this, p)
            setPadding(dp(activity, 2), dp(activity, 10), 0, 0)
        })
        return card
    }

    private fun buildAboutCard(
        activity: Activity,
        p: Ui.Palette,
        cb: Callbacks
    ): LinearLayout {
        val card = sectionCard(activity, p, "关于")

        val guideRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleOn(Ui.subtleSurface(activity, p, 14f), p.ripple, Ui.dpF(activity, 14f))
            setPadding(dp(activity, 14), dp(activity, 13), dp(activity, 14), dp(activity, 13))
            Ui.attachPressScale(this)
            setOnClickListener { cb.onOpenGuide() }
        }
        val gIcon = ImageView(activity).apply {
            setImageDrawable(Icons.drawable(activity, Icons.Kind.HELP, p.accent, 18f))
        }
        val gLabel = TextView(activity).apply {
            text = "使用说明与功能小贴士"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            setPadding(dp(activity, 10), 0, 0, 0)
        }
        val gArrow = ImageView(activity).apply {
            setImageDrawable(Icons.drawable(activity, Icons.Kind.CHEVRON_RIGHT, p.muted, 16f))
        }
        guideRow.addView(gIcon, LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)))
        guideRow.addView(gLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        guideRow.addView(gArrow, LinearLayout.LayoutParams(dp(activity, 16), dp(activity, 16)))
        card.addView(guideRow)

        val logRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleOn(Ui.subtleSurface(activity, p, 14f), p.ripple, Ui.dpF(activity, 14f))
            setPadding(dp(activity, 14), dp(activity, 13), dp(activity, 14), dp(activity, 13))
            Ui.attachPressScale(this)
            setOnClickListener { cb.onOpenDiagnostics() }
        }
        logRow.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 8) }

        val lIcon = ImageView(activity).apply {
            setImageDrawable(Icons.drawable(activity, Icons.Kind.BACKUP, p.muted, 18f))
        }
        val lLabel = TextView(activity).apply {
            text = "故障诊断日志（一键导出）"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            setPadding(dp(activity, 10), 0, dp(activity, 6), 0)
        }
        val lSize = TextView(activity).apply {
            text = CrashLog.sizeLabel(activity)
            textSize = 12f
            setTextColor(p.muted)
            Ui.tabular(this)
        }
        logRow.addView(lIcon, LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)))
        logRow.addView(lLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        logRow.addView(lSize)
        card.addView(logRow)

        val verRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 4), dp(activity, 12), dp(activity, 4), 0)
        }
        verRow.addView(TextView(activity).apply {
            text = "每日目标 DailyGoals"
            Ui.styleCaption(this, p)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        verRow.addView(TextView(activity).apply {
            text = "v${Backup.APP_VERSION}"
            Ui.styleCaption(this, p)
            Ui.tabular(this)
        })
        card.addView(verRow)
        return card
    }

    private fun sectionCard(activity: Activity, p: Ui.Palette, title: String): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardSurface(activity, p, 20f)
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16))
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 12) }

        card.addView(TextView(activity).apply {
            text = title
            Ui.styleSection(this, p)
            setPadding(0, 0, 0, dp(activity, 10))
        })
        return card
    }

    private fun noticeBanner(
        activity: Activity,
        fg: Int,
        bg: Int,
        msg: String,
        btnText: String,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(bg, Ui.dpF(activity, 12f))
            setPadding(dp(activity, 12), dp(activity, 9), dp(activity, 10), dp(activity, 9))
        }
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 10) }

        row.addView(TextView(activity).apply {
            text = msg
            textSize = 12f
            setTextColor(fg)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        row.addView(TextView(activity).apply {
            text = btnText
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(fg)
            setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4))
            setOnClickListener { onClick() }
        })
        return row
    }

    private fun backupActionButton(
        activity: Activity,
        p: Ui.Palette,
        icon: Icons.Kind,
        title: String,
        sub: String,
        accent: Int,
        accentSoft: Int,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.rippleOn(Ui.subtleSurface(activity, p, 14f), p.ripple, Ui.dpF(activity, 14f))
        setPadding(dp(activity, 14), dp(activity, 14), dp(activity, 14), dp(activity, 14))
        Ui.attachPressScale(this)
        setOnClickListener { onClick() }

        val badge = LinearLayout(activity).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(accentSoft, Ui.dpF(activity, 10f))
        }
        val iv = ImageView(activity).apply {
            setImageDrawable(Icons.drawable(activity, icon, accent, 18f))
        }
        badge.addView(iv, LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)))
        addView(badge, LinearLayout.LayoutParams(dp(activity, 34), dp(activity, 34)))

        addView(TextView(activity).apply {
            text = title
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.ink)
            setPadding(0, dp(activity, 10), 0, dp(activity, 2))
        })
        addView(TextView(activity).apply {
            text = sub
            textSize = 11.5f
            setTextColor(p.muted)
        })
    }

    private fun dp(activity: Activity, v: Int): Int = Ui.dp(activity, v.toFloat())
}
