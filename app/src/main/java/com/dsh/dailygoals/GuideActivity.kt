package com.dsh.dailygoals

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 独立使用说明页：静谧星夜氛围背景 + 柔和渐变遮罩 + v0.5.0 核心玩法说明。
 */
class GuideActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Ui.palette(this)

        val root = FrameLayout(this)

        // 主人专属照片背景
        val bg = ImageView(this).apply {
            setImageResource(R.drawable.guide_bg)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(bg)

        // 顶部柔和深蓝渐变遮罩，兼顾插画通透感与极高文字对比度
        val scrim = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x990C111B.toInt(), 0xB80C111B.toInt(), 0xDC0A0F18.toInt())
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(scrim)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), Ui.topSafe(this@GuideActivity) + dp(20), dp(26), Ui.bottomSafe(this@GuideActivity) + dp(32))
        }

        col.addView(TextView(this).apply {
            text = "DAILYGOALS · V0.5"
            textSize = 11.5f
            letterSpacing = 0.14f
            setTextColor(0xFFE4C070.toInt())
            setTypeface(null, Typeface.BOLD)
            Ui.tabular(this)
        })

        col.addView(TextView(this).apply {
            text = "每天怎么用"
            textSize = 28f
            letterSpacing = -0.02f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        })

        col.addView(TextView(this).apply {
            text = "设置页或首页右上角的问号随时能翻出来。"
            textSize = 13.5f
            setTextColor(0xB8FFFFFF.toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6); bottomMargin = dp(24) }
        })

        val tips = listOf(
            "一键快捷记录与撤销" to "计数/时长卡片直接提供快捷步进胶囊（如 +5 / +10），点一下立即入账；手滑也不怕，底部 4 秒内随时点「撤销」。",
            "时长类自带专注计时器" to "时长目标支持正向计时与倒计时番茄，锁屏或切出 App 时由前台常驻通知精准计秒，结束一键写入进度。",
            "时光机补卡与自由排序" to "顶部日期栏可左右切换回顾任意历史日补记进度；点右上角排序按钮即可通过上下箭头自由调整目标顺序。",
            "多时段与单任务精准提醒" to "设置页可配置多个全局汇总提醒，每个目标还能绑定独立提醒时间，支持直接在通知栏点「完成 / +步进」或延后提醒。",
            "热力图、趋势图与双口径均分" to "统计页提供 12 周打卡热力图与 7/30 天趋势柱图，并同时展示「有记录日均」与「自然周期均分」，进度一眼看清。",
            "深浅主题与 JSON 安全备份" to "设置页支持浅色/深色/跟随系统主题切换、精确到分钟的翻篇时间，以及一键 JSON 导出与恢复，换机不丢记录。"
        )

        tips.forEachIndexed { idx, (head, body) ->
            col.addView(tipRow(idx + 1, head, body))
        }

        val okBtn = TextView(this).apply {
            text = "开始使用"
            textSize = 15.5f
            setTextColor(0xFF151F33.toInt())
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = Ui.ripple(this@GuideActivity, Color.WHITE, 18f, 0x26151F33)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply { topMargin = dp(24) }
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { finish() }
        }
        col.addView(okBtn)

        scroll.addView(col)
        root.addView(scroll)

        // 右上角关闭按钮
        val close = FrameLayout(this).apply {
            background = Ui.rippleOn(
                Ui.stroke(0x33FFFFFF, 0x33FFFFFF, dp(1).coerceAtLeast(1), Ui.dpF(this@GuideActivity, 20f)),
                0x33FFFFFF,
                Ui.dpF(this@GuideActivity, 20f)
            )
            layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP or Gravity.END).apply {
                topMargin = Ui.topSafe(this@GuideActivity) + dp(8)
                marginEnd = dp(20)
            }
            Ui.attachPressScale(this, 0.96f)
            setOnClickListener { finish() }
        }
        close.addView(ImageView(this).apply {
            setImageDrawable(Icons.drawable(this@GuideActivity, Icons.Kind.CLOSE, Color.WHITE, 18f))
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
        })
        root.addView(close)

        setContentView(root)
        // 照片深底始终使用浅色系统栏图标
        Ui.setupEdgeToEdge(this, Ui.DARK)
    }

    private fun tipRow(num: Int, title: String, body: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            background = Ui.stroke(0x18FFFFFF, 0x1EFFFFFF, dp(1).coerceAtLeast(1), Ui.dpF(this@GuideActivity, 16f))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val badge = TextView(this).apply {
            text = String.format("%02d", num)
            Ui.tabular(this)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFFE4C070.toInt())
            gravity = Gravity.CENTER
            background = Ui.rounded(0x28E4C070, Ui.dpF(this@GuideActivity, 9f))
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(26)).apply {
                marginEnd = dp(12)
                topMargin = dp(2)
            }
        }
        row.addView(badge)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        textCol.addView(TextView(this).apply {
            text = body
            textSize = 13f
            setTextColor(0xCCFFFFFF.toInt())
            setLineSpacing(0f, 1.45f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })
        row.addView(textCol)
        return row
    }

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())
}
