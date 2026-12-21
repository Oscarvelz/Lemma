package com.oscarvelz.lemma

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/**
 * One theme: a complete token set. Themes swap tokens only; geometry,
 * radii, spacing and typography never change with the theme, so the app
 * can never be caught wearing two themes or two layouts at once.
 */
data class ThemeDef(
    val id: Int,
    val name: String,
    val bg: Int, val card: Int, val sunken: Int, val stroke: Int,
    val accent: Int, val accentHi: Int, val accentLo: Int, val onAccent: Int,
    val tintAlpha: Int,
    val text: Int, val muted: Int,
    val danger: Int, val dangerText: Int,
    val success: Int
)

object Themes {
    val OBSIDIAN = ThemeDef(
        0, "Obsidian Gold",
        bg = Color.rgb(12, 12, 15), card = Color.rgb(27, 26, 33),
        sunken = Color.rgb(18, 17, 23), stroke = Color.rgb(54, 51, 62),
        accent = Color.rgb(216, 164, 65), accentHi = Color.rgb(231, 193, 105),
        accentLo = Color.rgb(206, 154, 56), onAccent = Color.rgb(23, 19, 10),
        tintAlpha = 46,
        text = Color.rgb(242, 237, 228), muted = Color.rgb(167, 158, 141),
        danger = Color.rgb(216, 96, 84), dangerText = Color.rgb(232, 160, 154),
        success = Color.rgb(120, 199, 132)
    )
    val NAVY = ThemeDef(
        1, "Midnight Navy",
        bg = Color.rgb(11, 21, 48), card = Color.rgb(27, 42, 82),
        sunken = Color.rgb(18, 32, 63), stroke = Color.rgb(46, 68, 118),
        accent = Color.rgb(124, 155, 245), accentHi = Color.rgb(147, 175, 247),
        accentLo = Color.rgb(110, 143, 238), onAccent = Color.rgb(11, 21, 48),
        tintAlpha = 38,
        text = Color.rgb(237, 241, 253), muted = Color.rgb(147, 165, 207),
        danger = Color.rgb(224, 102, 90), dangerText = Color.rgb(242, 164, 155),
        success = Color.rgb(94, 201, 139)
    )
    val IVORY = ThemeDef(
        2, "Ivory Bronze",
        bg = Color.rgb(244, 240, 230), card = Color.rgb(252, 250, 244),
        sunken = Color.rgb(236, 230, 214), stroke = Color.rgb(213, 204, 180),
        accent = Color.rgb(150, 105, 15), accentHi = Color.rgb(172, 122, 23),
        accentLo = Color.rgb(138, 95, 12), onAccent = Color.rgb(255, 249, 236),
        tintAlpha = 41,
        text = Color.rgb(29, 26, 19), muted = Color.rgb(110, 100, 80),
        danger = Color.rgb(179, 64, 47), dangerText = Color.rgb(179, 64, 47),
        success = Color.rgb(62, 124, 79)
    )
    val ALL = listOf(OBSIDIAN, NAVY, IVORY)
    fun byId(id: Int): ThemeDef = ALL.firstOrNull { it.id == id } ?: OBSIDIAN
}

/**
 * The house register under the wrap law: bordered territory cards, every
 * row its own sunken card, nothing loose, the accent filled only for the
 * main action and as a tint for the secondary ones, red only as a tint.
 * Every color below is a live token of the current theme; surfaces are
 * built after applyTheme and rebuilt when the theme changes.
 */
object Ui {
    var BG = Themes.OBSIDIAN.bg
    var CARD = Themes.OBSIDIAN.card
    var SUNKEN = Themes.OBSIDIAN.sunken
    var STROKE = Themes.OBSIDIAN.stroke
    var GOLD = Themes.OBSIDIAN.accent
    var GOLD_TINT = Color.argb(Themes.OBSIDIAN.tintAlpha, 216, 164, 65)
    var ACCENT_HI = Themes.OBSIDIAN.accentHi
    var ACCENT_LO = Themes.OBSIDIAN.accentLo
    var ON_ACCENT = Themes.OBSIDIAN.onAccent
    var TEXT = Themes.OBSIDIAN.text
    var MUTED = Themes.OBSIDIAN.muted
    var RED = Themes.OBSIDIAN.danger
    var RED_SOFT = Themes.OBSIDIAN.dangerText
    var RED_TINT = Color.argb(Themes.OBSIDIAN.tintAlpha, 216, 96, 84)
    var GREEN = Themes.OBSIDIAN.success
    var appliedThemeId = -1

    fun applyTheme(t: ThemeDef) {
        BG = t.bg; CARD = t.card; SUNKEN = t.sunken; STROKE = t.stroke
        GOLD = t.accent
        GOLD_TINT = Color.argb(t.tintAlpha, Color.red(t.accent), Color.green(t.accent), Color.blue(t.accent))
        ACCENT_HI = t.accentHi; ACCENT_LO = t.accentLo; ON_ACCENT = t.onAccent
        TEXT = t.text; MUTED = t.muted
        RED = t.danger; RED_SOFT = t.dangerText
        RED_TINT = Color.argb(t.tintAlpha, Color.red(t.danger), Color.green(t.danger), Color.blue(t.danger))
        GREEN = t.success
        appliedThemeId = t.id
    }

    /** Call first in onCreate: dress the surface in the chosen theme. */
    fun boot(activity: Activity) {
        applyTheme(Themes.byId(Prefs(activity).themeId))
        activity.window.statusBarColor = BG
        activity.window.navigationBarColor = BG
    }

    /** Call in onResume: if the theme changed elsewhere, rebuild this surface. */
    fun ensureTheme(activity: Activity) {
        if (appliedThemeId != Prefs(activity).themeId) activity.recreate()
    }

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun box(ctx: Context, fill: Int, radiusDp: Int, stroke: Boolean): GradientDrawable {
        val bg = GradientDrawable()
        bg.setColor(fill)
        bg.cornerRadius = dp(ctx, radiusDp).toFloat()
        if (stroke) bg.setStroke(1, STROKE)
        return bg
    }

    fun root(activity: Activity): LinearLayout {
        val lay = LinearLayout(activity)
        lay.orientation = LinearLayout.VERTICAL
        lay.setBackgroundColor(BG)
        lay.setPadding(dp(activity, 16), dp(activity, 20), dp(activity, 16), dp(activity, 20))
        val scroll = ScrollView(activity)
        scroll.setBackgroundColor(BG)
        scroll.addView(lay)
        activity.setContentView(scroll)
        return lay
    }

    class Pinned(val column: LinearLayout, val bar: LinearLayout)

    /**
     * A screen whose main action stays pinned at the bottom: a scrolling
     * column and, under a hairline, a bar that never scrolls away.
     */
    fun pinnedScreen(activity: Activity): Pinned {
        val outer = LinearLayout(activity)
        outer.orientation = LinearLayout.VERTICAL
        outer.setBackgroundColor(BG)
        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(activity, 16), dp(activity, 20), dp(activity, 16), dp(activity, 20))
        val scroll = ScrollView(activity)
        scroll.setBackgroundColor(BG)
        scroll.addView(column)
        outer.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val hairline = View(activity)
        hairline.setBackgroundColor(STROKE)
        outer.addView(hairline, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 1)))
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.VERTICAL
        bar.setBackgroundColor(BG)
        bar.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 14))
        outer.addView(bar)
        activity.setContentView(outer)
        return Pinned(column, bar)
    }

    fun title(parent: ViewGroup, text: String): TextView {
        val tv = TextView(parent.context)
        tv.text = text
        tv.textSize = 22f
        tv.setTextColor(TEXT)
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.setPadding(0, 0, 0, dp(parent.context, 4))
        parent.addView(tv)
        return tv
    }

    fun subtitle(parent: ViewGroup, text: String): TextView {
        val tv = TextView(parent.context)
        tv.text = text
        tv.textSize = 14f
        tv.setTextColor(MUTED)
        tv.setPadding(0, 0, 0, dp(parent.context, 14))
        parent.addView(tv)
        return tv
    }

    /** A territory: one bordered card that groups what belongs together. */
    fun card(parent: ViewGroup): LinearLayout {
        val lay = LinearLayout(parent.context)
        lay.orientation = LinearLayout.VERTICAL
        lay.background = box(parent.context, CARD, 16, stroke = true)
        lay.setPadding(dp(parent.context, 16), dp(parent.context, 14), dp(parent.context, 16), dp(parent.context, 14))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(parent.context, 12)
        parent.addView(lay, lp)
        return lay
    }

    /** A row of its own inside a card: sunken, bordered, nothing loose. */
    fun rowCard(parent: ViewGroup): LinearLayout {
        val lay = LinearLayout(parent.context)
        lay.orientation = LinearLayout.VERTICAL
        lay.background = box(parent.context, SUNKEN, 12, stroke = true)
        lay.setPadding(dp(parent.context, 12), dp(parent.context, 10), dp(parent.context, 12), dp(parent.context, 10))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(parent.context, 8)
        parent.addView(lay, lp)
        return lay
    }

    /** The small accent label that names a territory inside its card. */
    fun sectionLabel(parent: ViewGroup, s: String): TextView {
        val tv = TextView(parent.context)
        tv.text = s.uppercase()
        tv.textSize = 12f
        tv.setTextColor(GOLD)
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.letterSpacing = 0.12f
        tv.setPadding(0, 0, 0, dp(parent.context, 10))
        parent.addView(tv)
        return tv
    }

    fun text(parent: ViewGroup, s: String, size: Float = 15f, color: Int = TEXT, bold: Boolean = false): TextView {
        val tv = TextView(parent.context)
        tv.text = s
        tv.textSize = size
        tv.setTextColor(color)
        if (bold) tv.setTypeface(tv.typeface, Typeface.BOLD)
        parent.addView(tv)
        return tv
    }

    /** A title with its state dot, aligned on one line. */
    fun statusTitle(parent: ViewGroup, s: String, ok: Boolean): LinearLayout {
        val rowLay = LinearLayout(parent.context)
        rowLay.orientation = LinearLayout.HORIZONTAL
        rowLay.gravity = Gravity.CENTER_VERTICAL
        val dot = View(parent.context)
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(if (ok) GREEN else RED)
        dot.background = d
        val dlp = LinearLayout.LayoutParams(dp(parent.context, 10), dp(parent.context, 10))
        dlp.rightMargin = dp(parent.context, 10)
        rowLay.addView(dot, dlp)
        val tv = TextView(parent.context)
        tv.text = s
        tv.textSize = 16f
        tv.setTextColor(GOLD)
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        rowLay.addView(tv)
        rowLay.setPadding(0, 0, 0, dp(parent.context, 6))
        parent.addView(rowLay)
        return rowLay
    }

    /** Label on the left, the user's number on the right, one line. */
    fun valueRow(parent: ViewGroup, label: String, value: String) {
        val rowLay = LinearLayout(parent.context)
        rowLay.orientation = LinearLayout.HORIZONTAL
        val l = TextView(parent.context)
        l.text = label
        l.textSize = 14f
        l.setTextColor(MUTED)
        l.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        rowLay.addView(l)
        val v = TextView(parent.context)
        v.text = value
        v.textSize = 14f
        v.setTextColor(TEXT)
        rowLay.addView(v)
        rowLay.setPadding(0, dp(parent.context, 3), 0, dp(parent.context, 3))
        parent.addView(rowLay)
    }

    /** The one filled action of a surface: an accent gradient, dark label. */
    fun button(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(ON_ACCENT)
        val grad = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ACCENT_HI, ACCENT_LO))
        grad.cornerRadius = dp(parent.context, 12).toFloat()
        b.background = grad
        b.minHeight = dp(parent.context, 52)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    /** Secondary action: translucent accent ground, accent voice. */
    fun ghostButton(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(GOLD)
        b.background = box(parent.context, GOLD_TINT, 12, stroke = false)
        b.minHeight = dp(parent.context, 48)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    /** Destructive action: red only as a tint, never a filled red button. */
    fun dangerButton(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(RED_SOFT)
        b.background = box(parent.context, RED_TINT, 12, stroke = false)
        b.minHeight = dp(parent.context, 48)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    /** A quiet door inside a card: label left, arrow right, sunken row. */
    fun navRow(parent: ViewGroup, label: String, onClick: () -> Unit): LinearLayout {
        val host = rowCard(parent)
        host.orientation = LinearLayout.HORIZONTAL
        host.gravity = Gravity.CENTER_VERTICAL
        host.minimumHeight = dp(parent.context, 52)
        val tv = TextView(parent.context)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(TEXT)
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        host.addView(tv)
        val arrow = TextView(parent.context)
        arrow.text = "›"
        arrow.textSize = 20f
        arrow.setTextColor(MUTED)
        host.addView(arrow)
        host.setOnClickListener { onClick() }
        return host
    }

    /** Two equal columns in one row, for paired secondary actions. */
    fun rowOfTwo(parent: ViewGroup): LinearLayout {
        val rowLay = LinearLayout(parent.context)
        rowLay.orientation = LinearLayout.HORIZONTAL
        parent.addView(rowLay)
        return rowLay
    }

    /** A text field in its own sunken box, never loose on the ground. */
    fun field(parent: ViewGroup, hint: String, multi: Boolean = false): EditText {
        val e = EditText(parent.context)
        e.hint = hint
        e.setTextColor(TEXT)
        e.setHintTextColor(MUTED)
        e.textSize = 15f
        e.background = box(parent.context, SUNKEN, 12, stroke = true)
        e.setPadding(dp(parent.context, 12), dp(parent.context, 10), dp(parent.context, 12), dp(parent.context, 10))
        if (multi) { e.minLines = 3; e.setSingleLine(false) } else { e.setSingleLine(true); e.minHeight = dp(parent.context, 52) }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(parent.context, 8)
        parent.addView(e, lp)
        return e
    }

    /** A switch in its own row-card: label left, switch right, one line. */
    fun switchRow(parent: ViewGroup, label: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch {
        val rowLay = LinearLayout(parent.context)
        rowLay.orientation = LinearLayout.HORIZONTAL
        rowLay.gravity = Gravity.CENTER_VERTICAL
        val host = rowCard(parent)
        host.orientation = LinearLayout.HORIZONTAL
        host.minimumHeight = dp(parent.context, 52)
        host.addView(rowLay)
        val tv = TextView(parent.context)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(TEXT)
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        rowLay.addView(tv)
        val sw = Switch(parent.context)
        sw.isChecked = checked
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        sw.thumbTintList = ColorStateList(states, intArrayOf(GOLD, MUTED))
        sw.trackTintList = ColorStateList(states, intArrayOf(GOLD_TINT, SUNKEN))
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        rowLay.addView(sw)
        rowLay.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return sw
    }

    fun spacer(parent: ViewGroup, h: Int) {
        val v = View(parent.context)
        v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(parent.context, h))
        parent.addView(v)
    }
}
