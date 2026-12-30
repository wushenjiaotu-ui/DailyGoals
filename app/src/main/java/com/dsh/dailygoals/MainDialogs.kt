package com.dsh.dailygoals

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.util.Locale

/**
 * 主界面弹窗集合：
 * - 快捷录入 / 修改当日目标弹窗
 * - 跨天未完待处理弹窗（结转剩余量 / 过期作废）
 * - 翻篇时间（时+分）选择器
 * - 多时段全局提醒新增/编辑弹窗
 * - JSON 备份导入方式选择弹窗
 */
object MainDialogs {

    /** 录入增量、直接设完成量、或修改当日目标。 */
    fun showRecordDialog(
        activity: Activity,
        p: Ui.Palette,
        task: Task,
        entry: Entry,
        date: LocalDate,
        today: LocalDate,
        onRegister: (AlertDialog) -> Unit,
        onDelta: (Double) -> Unit,
        onSetExact: (Double) -> Unit,
        onSetTarget: (Double) -> Unit
    ) {
        val unitText = if (task.unit.isBlank()) "" else " ${task.unit}"
        val dateTag = if (date == today) "今天" else "${date.monthValue}月${date.dayOfMonth}日"

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 14), dp(activity, 20), dp(activity, 6))
        }

        // 当前状态摘要
        val summary = TextView(activity).apply {
            text = "$dateTag 已完成 ${Plan.numberText(entry.done)} / ${Plan.numberText(entry.target)}$unitText"
            Ui.styleCaption(this, p)
            Ui.tabular(this)
        }
        box.addView(summary)

        // 快捷增量胶囊行
        val steps = task.resolvedQuickSteps()
        if (steps.isNotEmpty() && task.type != "once") {
            val quickLabel = TextView(activity).apply {
                text = "一键追加"
                Ui.styleSection(this, p)
                setPadding(0, dp(activity, 12), 0, dp(activity, 6))
            }
            box.addView(quickLabel)

            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            var dlgRef: AlertDialog? = null
            for ((idx, step) in steps.withIndex()) {
                val pill = TextView(activity).apply {
                    text = "+${Plan.numberText(step)}"
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(p.accent)
                    Ui.tabular(this)
                    gravity = Gravity.CENTER
                    setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8))
                    background = Ui.rippleOn(
                        Ui.rounded(p.accentSoft, Ui.dpF(activity, 12f)),
                        p.ripple,
                        Ui.dpF(activity, 12f)
                    )
                    Ui.attachPressScale(this)
                    setOnClickListener {
                        dlgRef?.dismiss()
                        onDelta(step)
                    }
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) leftMargin = dp(activity, 8)
                }
                row.addView(pill, lp)
            }
            box.addView(row)

            // 输入增量或直接设定
            val addLabel = TextView(activity).apply {
                text = "追加数量（可填负数扣减）"
                Ui.styleSection(this, p)
                setPadding(0, dp(activity, 14), 0, dp(activity, 6))
            }
            box.addView(addLabel)

            val addEt = makeNumberInput(activity, p, "例如 10 或 -5", allowSigned = true)
            box.addView(addEt)

            val exactLabel = TextView(activity).apply {
                text = "或直接设为当日完成量"
                Ui.styleSection(this, p)
                setPadding(0, dp(activity, 12), 0, dp(activity, 6))
            }
            box.addView(exactLabel)

            val exactEt = makeNumberInput(activity, p, "当前 ${Plan.numberText(entry.done)}", allowSigned = false)
            box.addView(exactEt)

            val targetLabel = TextView(activity).apply {
                text = "当日目标（留空不变）"
                Ui.styleSection(this, p)
                setPadding(0, dp(activity, 12), 0, dp(activity, 6))
            }
            box.addView(targetLabel)

            val targetEt = makeNumberInput(activity, p, "当前 ${Plan.numberText(entry.target)}", allowSigned = false)
            box.addView(targetEt)

            val dlg = AlertDialog.Builder(activity, Ui.dialogTheme(activity))
                .setTitle(task.name)
                .setView(box)
                .setPositiveButton("确定") { _, _ ->
                    val addStr = addEt.text.toString().trim()
                    val exactStr = exactEt.text.toString().trim()
                    val targetStr = targetEt.text.toString().trim()
                    var changed = false

                    if (targetStr.isNotEmpty()) {
                        val tv = targetStr.toDoubleOrNull()
                        if (tv != null && tv > 0.0) {
                            onSetTarget(tv)
                            changed = true
                        } else {
                            Toast.makeText(activity, "当日目标需大于 0", Toast.LENGTH_SHORT).show()
                        }
                    }

                    if (exactStr.isNotEmpty()) {
                        val ev = exactStr.toDoubleOrNull()
                        if (ev != null && ev >= 0.0) {
                            onSetExact(ev)
                            changed = true
                        } else {
                            Toast.makeText(activity, "完成量需大于等于 0", Toast.LENGTH_SHORT).show()
                        }
                    } else if (addStr.isNotEmpty()) {
                        val dv = addStr.toDoubleOrNull()
                        if (dv != null && dv != 0.0) {
                            onDelta(dv)
                            changed = true
                        }
                    }
                    if (!changed && addStr.isEmpty() && exactStr.isEmpty() && targetStr.isEmpty()) {
                        // 无输入静默关闭
                    }
                }
                .setNegativeButton("取消", null)
                .create()
            dlgRef = dlg
            onRegister(dlg)
            dlg.show()
        }
    }

    /** 跨天未完成任务逐条询问：结转剩余量到今天，或判为过期作废。 */
    fun showPendingStaleDialog(
        activity: Activity,
        items: List<Pair<Entry, Task>>,
        index: Int,
        today: LocalDate,
        onRegister: (AlertDialog) -> Unit,
        onKeep: (Entry) -> Unit,
        onVoid: (Entry) -> Unit,
        onAllDone: () -> Unit
    ) {
        if (index >= items.size) {
            onAllDone()
            return
        }
        val (entry, task) = items[index]
        val unit = if (task.unit.isBlank()) "" else " ${task.unit}"
        val remain = maxOf(0.0, entry.target - entry.done)
        val progress = if (task.type == "once") {
            "尚未勾选完成"
        } else {
            "已完成 ${Plan.numberText(entry.done)} / ${Plan.numberText(entry.target)}$unit，还差 ${Plan.numberText(remain)}$unit"
        }
        val msg = "${entry.date} 的「${task.name}」跨天未完成（$progress）。\n\n" +
            "选择「结转到今天」会把剩余量并入今日目标；选择「作废」则不计入今天，但已完成的量仍保留在历史累计里。"

        val dlg = AlertDialog.Builder(activity, Ui.dialogTheme(activity))
            .setTitle("有未完成的昨日目标（${index + 1}/${items.size}）")
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("结转到今天") { _, _ ->
                onKeep(entry)
                showPendingStaleDialog(activity, items, index + 1, today, onRegister, onKeep, onVoid, onAllDone)
            }
            .setNegativeButton("判为作废") { _, _ ->
                onVoid(entry)
                showPendingStaleDialog(activity, items, index + 1, today, onRegister, onKeep, onVoid, onAllDone)
            }
            .create()
        onRegister(dlg)
        dlg.show()
    }

    /** 翻篇时间选择器（精确到分钟）。 */
    fun showRolloverPickerDialog(
        activity: Activity,
        currentHour: Int,
        currentMinute: Int,
        onRegister: (AlertDialog) -> Unit,
        onPicked: (Int, Int) -> Unit
    ) {
        val dlg = TimePickerDialog(
            activity,
            Ui.dialogTheme(activity),
            { _, h, m -> onPicked(h, m) },
            currentHour,
            currentMinute,
            true
        )
        dlg.setTitle("设置每日翻篇时间")
        onRegister(dlg)
        dlg.show()
    }

    /** 新增或编辑一个全局提醒时段。 */
    fun showGlobalSlotDialog(
        activity: Activity,
        p: Ui.Palette,
        existing: GlobalSlot?,
        onRegister: (AlertDialog) -> Unit,
        onSave: (hour: Int, minute: Int, enabled: Boolean) -> Unit,
        onDelete: (() -> Unit)? = null
    ) {
        var pickedH = existing?.hour ?: 21
        var pickedM = existing?.minute ?: 0
        var enabled = existing?.enabled ?: true

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 14), dp(activity, 20), dp(activity, 6))
        }

        val timeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
            background = Ui.rippleOn(
                Ui.subtleSurface(activity, p, 14f),
                p.ripple,
                Ui.dpF(activity, 14f)
            )
        }
        val timeLabel = TextView(activity).apply {
            text = "提醒时间"
            Ui.styleBody(this, p)
        }
        val timeVal = TextView(activity).apply {
            text = String.format(Locale.US, "%02d:%02d", pickedH, pickedM)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(p.accent)
            Ui.tabular(this)
        }
        timeRow.addView(timeLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        timeRow.addView(timeVal)
        timeRow.setOnClickListener {
            val tp = TimePickerDialog(
                activity,
                Ui.dialogTheme(activity),
                { _, h, m ->
                    pickedH = h
                    pickedM = m
                    timeVal.text = String.format(Locale.US, "%02d:%02d", pickedH, pickedM)
                },
                pickedH,
                pickedM,
                true
            )
            tp.show()
        }
        box.addView(timeRow)

        val enableCb = CheckBox(activity).apply {
            text = "启用该时段提醒"
            isChecked = enabled
            setTextColor(p.inkSoft)
            textSize = 14.5f
            setPadding(dp(activity, 4), dp(activity, 14), 0, dp(activity, 4))
            setOnCheckedChangeListener { _, isChecked -> enabled = isChecked }
        }
        box.addView(enableCb)

        val builder = AlertDialog.Builder(activity, Ui.dialogTheme(activity))
            .setTitle(if (existing == null) "新增全局提醒时段" else "编辑提醒时段")
            .setView(box)
            .setPositiveButton("保存") { _, _ -> onSave(pickedH, pickedM, enabled) }
            .setNegativeButton("取消", null)
        if (existing != null && onDelete != null) {
            builder.setNeutralButton("删除") { _, _ -> onDelete() }
        }
        val dlg = builder.create()
        onRegister(dlg)
        dlg.show()
    }

    /** 备份导入模式选择：合并 vs 覆盖。 */
    fun showImportModeDialog(
        activity: Activity,
        onRegister: (AlertDialog) -> Unit,
        onPick: (replaceExisting: Boolean) -> Unit
    ) {
        val dlg = AlertDialog.Builder(activity, Ui.dialogTheme(activity))
            .setTitle("选择导入方式")
            .setMessage(
                "• 合并导入：保留当前目标与记录，按名称合并备份内容。\n\n" +
                    "• 覆盖导入：清空现有全部数据后，按备份文件完整恢复。"
            )
            .setPositiveButton("合并导入") { _, _ -> onPick(false) }
            .setNeutralButton("覆盖导入") { _, _ -> onPick(true) }
            .setNegativeButton("取消", null)
            .create()
        onRegister(dlg)
        dlg.show()
    }

    /** 故障诊断日志查看、一键导出 .txt、一键复制与清空弹窗。 */
    fun showDiagnosticsDialog(
        activity: Activity,
        p: Ui.Palette,
        previewText: String,
        onRegister: (AlertDialog) -> Unit,
        onExportFile: () -> Unit,
        onCopyAll: () -> Unit,
        onClear: () -> Unit
    ) {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), dp(activity, 12), dp(activity, 18), dp(activity, 4))
        }

        val hint = TextView(activity).apply {
            text = "遇到闪退或异常时，可点「导出 .txt」保存文件或点「复制」发给开发者排查（纯本地记录，不自动上传）。"
            Ui.styleCaption(this, p)
            setPadding(0, 0, 0, dp(activity, 10))
        }
        wrap.addView(hint)

        val logScroll = ScrollView(activity).apply {
            background = Ui.subtleSurface(activity, p, 12f)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            val tv = TextView(activity).apply {
                text = previewText
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setTextColor(p.inkSoft)
                setTextIsSelectable(true)
            }
            addView(tv)
        }
        wrap.addView(
            logScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(activity, 220)
            )
        )

        val dlg = AlertDialog.Builder(activity, Ui.dialogTheme(activity))
            .setTitle("故障诊断日志")
            .setView(wrap)
            .setPositiveButton("导出 .txt") { _, _ -> onExportFile() }
            .setNeutralButton("复制全文") { _, _ -> onCopyAll() }
            .setNegativeButton("清空") { _, _ -> onClear() }
            .create()
        onRegister(dlg)
        dlg.show()
    }

    private fun makeNumberInput(
        activity: Activity,
        p: Ui.Palette,
        hintText: String,
        allowSigned: Boolean
    ): EditText = EditText(activity).apply {
        hint = hintText
        setTextColor(p.ink)
        setHintTextColor(p.mutedSoft)
        textSize = 15f
        Ui.tabular(this)
        inputType = InputType.TYPE_CLASS_NUMBER or
            InputType.TYPE_NUMBER_FLAG_DECIMAL or
            (if (allowSigned) InputType.TYPE_NUMBER_FLAG_SIGNED else 0)
        background = Ui.subtleSurface(activity, p, 12f)
        setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    private fun dp(activity: Activity, v: Int): Int = Ui.dp(activity, v.toFloat())
}
