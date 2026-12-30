package com.dsh.dailygoals

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.TextView

/**
 * DailyGoals v0.5.0 统一设计系统（Neon Design Tokens）。
 * 遵循 better-ui / better-typography / better-motion 精确数值规范。
 */
object Ui {

    data class Palette(
        val isDark: Boolean,
        val paper: Int,
        val card: Int,
        val cardSubtle: Int,
        val ink: Int,
        val inkSoft: Int,
        val accent: Int,
        val accentSoft: Int,
        val gold: Int,
        val goldSoft: Int,
        val ok: Int,
        val okSoft: Int,
        val danger: Int,
        val dangerSoft: Int,
        val muted: Int,
        val mutedSoft: Int,
        val mutedBg: Int,
        val track: Int,
        val divider: Int,
        val cardStroke: Int,
        val navBg: Int,
        val navPill: Int,
        val navStroke: Int,
        val scrim: Int,
        val ripple: Int,
        val onAccent: Int,
        val heat0: Int,
        val heat1: Int,
        val heat2: Int,
        val heat3: Int,
        val heat4: Int
    )

    val LIGHT = Palette(
        isDark = false,
        paper = 0xFFF4F5F8.toInt(),
        card = 0xFFFFFFFF.toInt(),
        cardSubtle = 0xFFF8F9FC.toInt(),
        ink = 0xFF151F33.toInt(),
        inkSoft = 0xFF37435A.toInt(),
        accent = 0xFF1D3557.toInt(),
        accentSoft = 0xFFEBF0F7.toInt(),
        gold = 0xFFB98E3E.toInt(),
        goldSoft = 0xFFFBF4E4.toInt(),
        ok = 0xFF2A7A58.toInt(),
        okSoft = 0xFFE9F5EF.toInt(),
        danger = 0xFFBE4646.toInt(),
        dangerSoft = 0xFFFBECEC.toInt(),
        muted = 0xFF667389.toInt(),
        mutedSoft = 0xFF99A4B8.toInt(),
        mutedBg = 0xFFEAEFF6.toInt(),
        track = 0xFFE5E9F1.toInt(),
        divider = 0xFFEBEEF4.toInt(),
        cardStroke = 0x12151F33,
        navBg = 0xFAFFFFFF.toInt(),
        navPill = 0xFFEBF0F7.toInt(),
        navStroke = 0x14151F33,
        scrim = 0xB80E1626.toInt(),
        ripple = 0x1C1D3557,
        onAccent = 0xFFFFFFFF.toInt(),
        heat0 = 0xFFEAEEF4.toInt(),
        heat1 = 0xFFCBE7D9.toInt(),
        heat2 = 0xFF89C9AA.toInt(),
        heat3 = 0xFF46A37A.toInt(),
        heat4 = 0xFF1F6E4C.toInt()
    )

    val DARK = Palette(
        isDark = true,
        paper = 0xFF0C111B.toInt(),
        card = 0xFF151C2B.toInt(),
        cardSubtle = 0xFF1B2436.toInt(),
        ink = 0xFFF0F4FA.toInt(),
        inkSoft = 0xFFC4CEE0.toInt(),
        accent = 0xFF7BA8EC.toInt(),
        accentSoft = 0xFF1D2B42.toInt(),
        gold = 0xFFE4C070.toInt(),
        goldSoft = 0xFF2C2517.toInt(),
        ok = 0xFF4DC08E.toInt(),
        okSoft = 0xFF142B22.toInt(),
        danger = 0xFFE87474.toInt(),
        dangerSoft = 0xFF301B1E.toInt(),
        muted = 0xFF8896AE.toInt(),
        mutedSoft = 0xFF5A677E.toInt(),
        mutedBg = 0xFF1E283B.toInt(),
        track = 0xFF243046.toInt(),
        divider = 0xFF212C40.toInt(),
        cardStroke = 0x18FFFFFF,
        navBg = 0xFA141B29.toInt(),
        navPill = 0xFF202E46.toInt(),
        navStroke = 0x1CFFFFFF,
        scrim = 0xCC060910.toInt(),
        ripple = 0x26FFFFFF,
        onAccent = 0xFF0C111B.toInt(),
        heat0 = 0xFF1B2435.toInt(),
        heat1 = 0xFF193A2E.toInt(),
        heat2 = 0xFF225F48.toInt(),
        heat3 = 0xFF318C68.toInt(),
        heat4 = 0xFF4DC08E.toInt()
    )

    // 兼容旧引用别名
    val INK = LIGHT.ink
    val INK_SOFT = LIGHT.inkSoft
    val GOLD = LIGHT.gold
    val PAPER = LIGHT.paper
    val CARD = LIGHT.card
    val MUTED = LIGHT.muted
    val MUTED_SOFT = LIGHT.mutedSoft
    val MUTED_BG = LIGHT.mutedBg
    val TRACK = LIGHT.track
    val OK = LIGHT.ok
    val DANGER = LIGHT.danger
    val DIVIDER = LIGHT.divider

    val TAG_KEYS = listOf("ink", "gold", "ok", "coral", "violet", "teal")
    val TAG_NAMES = listOf("墨蓝", "鎏金", "翠玉", "珊瑚", "暮紫", "青碧")

    fun palette(c: Context): Palette = if (Prefs.isDark(c)) DARK else LIGHT

    fun tagColor(p: Palette, tag: String): Int = when (tag) {
        "gold" -> p.gold
        "ok" -> p.ok
        "coral" -> if (p.isDark) 0xFFED8A74.toInt() else 0xFFD4644B.toInt()
        "violet" -> if (p.isDark) 0xFFA98DF8.toInt() else 0xFF7455BA.toInt()
        "teal" -> if (p.isDark) 0xFF4EC5C5.toInt() else 0xFF238585.toInt()
        else -> p.accent
    }

    fun tagSoft(p: Palette, tag: String): Int {
        val base = tagColor(p, tag)
        val alpha = if (p.isDark) 0x28 else 0x16
        return (alpha shl 24) or (base and 0x00FFFFFF)
    }

    // ---------------- 尺寸与表面（better-ui） ----------------

    fun dp(c: Context, v: Float): Int =
        (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun dpF(c: Context, v: Float): Float =
        v * c.resources.displayMetrics.density

    fun rounded(fill: Int, radiusPx: Float): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fill)
    }

    fun stroke(fill: Int, strokeColor: Int, strokePx: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            setStroke(strokePx, strokeColor)
        }

    /** 标准卡片表面：柔和纯色 + 1dp 极细轮廓，兼顾暗色层次与浅色边界清晰度。 */
    fun cardSurface(c: Context, p: Palette, radiusDp: Float = 20f): GradientDrawable =
        stroke(p.card, p.cardStroke, dp(c, 1f).coerceAtLeast(1), dpF(c, radiusDp))

    fun subtleSurface(c: Context, p: Palette, radiusDp: Float = 14f): GradientDrawable =
        stroke(p.cardSubtle, p.cardStroke, dp(c, 1f).coerceAtLeast(1), dpF(c, radiusDp))

    fun ripple(c: Context, fill: Int, radiusDp: Float, pressColor: Int): Drawable {
        val r = dpF(c, radiusDp)
        return RippleDrawable(
            ColorStateList.valueOf(pressColor),
            rounded(fill, r),
            rounded(Color.WHITE, r)
        )
    }

    fun rippleOn(bg: Drawable, pressColor: Int, maskRadiusPx: Float = 0f): Drawable {
        val mask = if (maskRadiusPx > 0f) rounded(Color.WHITE, maskRadiusPx) else bg.constantState?.newDrawable() ?: bg
        return RippleDrawable(ColorStateList.valueOf(pressColor), bg, mask)
    }

    fun dialogTheme(c: Context): Int =
        if (Prefs.isDark(c)) android.R.style.Theme_Material_Dialog_Alert
        else android.R.style.Theme_Material_Light_Dialog_Alert

    // ---------------- 排版体系（better-typography） ----------------

    fun tabular(tv: TextView): TextView {
        tv.fontFeatureSettings = "tnum"
        return tv
    }

    fun styleHeroNumber(tv: TextView, p: Palette): TextView {
        tv.textSize = 44f
        tv.setTextColor(p.ink)
        tv.setTypeface(null, android.graphics.Typeface.BOLD)
        tv.includeFontPadding = false
        tv.letterSpacing = -0.025f
        tv.fontFeatureSettings = "tnum"
        return tv
    }

    fun styleTitle(tv: TextView, p: Palette): TextView {
        tv.textSize = 20f
        tv.setTextColor(p.ink)
        tv.setTypeface(null, android.graphics.Typeface.BOLD)
        tv.letterSpacing = -0.015f
        return tv
    }

    fun styleSection(tv: TextView, p: Palette): TextView {
        tv.textSize = 13f
        tv.setTextColor(p.muted)
        tv.setTypeface(null, android.graphics.Typeface.BOLD)
        tv.letterSpacing = 0.04f
        return tv
    }

    fun styleBody(tv: TextView, p: Palette): TextView {
        tv.textSize = 14.5f
        tv.setTextColor(p.inkSoft)
        tv.setLineSpacing(0f, 1.48f)
        return tv
    }

    fun styleCaption(tv: TextView, p: Palette): TextView {
        tv.textSize = 12.5f
        tv.setTextColor(p.muted)
        tv.setLineSpacing(0f, 1.38f)
        return tv
    }

    fun singleLineEnd(tv: TextView): TextView {
        tv.maxLines = 1
        tv.ellipsize = TextUtils.TruncateAt.END
        return tv
    }

    // ---------------- 动效与触感（better-motion） ----------------

    val EASE_OUT = PathInterpolator(0.2f, 0f, 0f, 1f)

    fun reducedMotion(c: Context): Boolean = try {
        Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
        false
    }

    /** 统一 0.96f 按压缩放（150ms ease-out），禁用态不缩放，不吞掉点击事件。 */
    fun attachPressScale(v: View, scale: Float = 0.96f, haptic: Boolean = true) {
        v.setOnTouchListener { view, ev ->
            if (!view.isEnabled) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!reducedMotion(view.context)) {
                        view.animate().cancel()
                        view.animate().scaleX(scale).scaleY(scale)
                            .setDuration(150L).setInterpolator(EASE_OUT).start()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (haptic) hapticTick(view)
                    if (!reducedMotion(view.context)) {
                        view.animate().cancel()
                        view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(150L).setInterpolator(EASE_OUT).start()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (!reducedMotion(view.context)) {
                        view.animate().cancel()
                        view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(150L).setInterpolator(EASE_OUT).start()
                    }
                }
            }
            false
        }
    }

    fun animateEntrance(v: View, delayMs: Long = 0L, dyDp: Float = 8f) {
        if (reducedMotion(v.context)) {
            v.alpha = 1f
            v.translationY = 0f
            return
        }
        v.alpha = 0f
        v.translationY = dpF(v.context, dyDp)
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(260L)
            .setInterpolator(EASE_OUT)
            .start()
    }

    fun hapticTick(v: View) {
        try {
            v.performHapticFeedback(
                HapticFeedbackConstants.CLOCK_TICK,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        } catch (_: Exception) {
        }
    }

    fun hapticConfirm(v: View) {
        try {
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            v.performHapticFeedback(code, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        } catch (_: Exception) {
        }
    }

    // ---------------- Edge-to-Edge 系统栏与安全区 ----------------

    /**
     * 必须在 setContentView 之后调用。
     * 采用透明系统栏 Edge-to-Edge，按浅/深色切换状态栏与导航栏图标明暗；兼容挖孔屏。
     */
    @Suppress("DEPRECATION")
    fun setupEdgeToEdge(activity: Activity, p: Palette = palette(activity)) {
        val w = activity.window ?: return
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = w.attributes
            lp.layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            w.attributes = lp
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false)
            w.isNavigationBarContrastEnforced = false
            val ctrl = w.insetsController ?: return
            val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            ctrl.setSystemBarsAppearance(if (p.isDark) 0 else lightMask, lightMask)
        } else {
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (!p.isDark) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            w.decorView.systemUiVisibility = flags
        }
    }

    fun immersive(activity: Activity) = setupEdgeToEdge(activity, palette(activity))

    fun statusBarHeight(c: Context): Int {
        val id = c.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) c.resources.getDimensionPixelSize(id) else dp(c, 28f)
    }

    fun navBarHeight(c: Context): Int {
        val id = c.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val h = if (id > 0) c.resources.getDimensionPixelSize(id) else 0
        // 手势导航或虚拟栏，给合理兜底避免贴边太死
        return h.coerceAtMost(dp(c, 48f))
    }

    fun topSafe(c: Context): Int = statusBarHeight(c) + dp(c, 8f)

    fun bottomSafe(c: Context): Int = navBarHeight(c).coerceAtLeast(dp(c, 12f))

    /** 键盘弹出时把底部 padding 抬起，叠加原有底部留白。 */
    fun imePadding(root: View, baseBottomPx: Int = 0) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                val bottom = maxOf(ime, nav) + baseBottomPx
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottom)
                insets
            }
        }
    }
}
