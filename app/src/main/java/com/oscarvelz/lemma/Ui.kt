package com.oscarvelz.lemma

import android.app.Activity
import android.app.AlertDialog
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
        0, "Oro obsidiana",
        bg = Color.rgb(12, 12, 15), card = Color.rgb(27, 26, 33),
        sunken = Color.rgb(18, 17, 23), stroke = Color.rgb(54, 51, 62),
        accent = Color.rgb(216, 164, 65), accentHi = Color.rgb(231, 193, 105),
        accentLo = Color.rgb(206, 154, 56), onAccent = Color.rgb(23, 19, 10),
        tintAlpha = 34,
        text = Color.rgb(242, 237, 228), muted = Color.rgb(167, 158, 141),
        danger = Color.rgb(216, 96, 84), dangerText = Color.rgb(232, 160, 154),
        success = Color.rgb(120, 199, 132)
    )
    val NAVY = ThemeDef(
        1, "Azul medianoche",
        bg = Color.rgb(11, 21, 48), card = Color.rgb(27, 42, 82),
        sunken = Color.rgb(18, 32, 63), stroke = Color.rgb(46, 68, 118),
        accent = Color.rgb(124, 155, 245), accentHi = Color.rgb(147, 175, 247),
        accentLo = Color.rgb(110, 143, 238), onAccent = Color.rgb(11, 21, 48),
        tintAlpha = 34,
        text = Color.rgb(237, 241, 253), muted = Color.rgb(147, 165, 207),
        danger = Color.rgb(224, 102, 90), dangerText = Color.rgb(242, 164, 155),
        success = Color.rgb(94, 201, 139)
    )
    val IVORY = ThemeDef(
        2, "Bronce marfil",
        bg = Color.rgb(244, 240, 230), card = Color.rgb(252, 250, 244),
        sunken = Color.rgb(236, 230, 214), stroke = Color.rgb(213, 204, 180),
        accent = Color.rgb(150, 105, 15), accentHi = Color.rgb(172, 122, 23),
        accentLo = Color.rgb(138, 95, 12), onAccent = Color.rgb(255, 249, 236),
        tintAlpha = 34,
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

    // The theme each activity was BUILT with, recorded per activity. Until
    // 1.6 this was one global: the accessibility service re-applies the
    // theme every time it builds a floating panel, which moved the global,
    // so an activity whose views still wore the old theme could be told
    // "nothing changed" and render half in one theme, half in another.
    private val builtTheme = java.util.WeakHashMap<Activity, Int>()

    /** Call first in onCreate: dress the surface in the chosen theme. */
    fun boot(activity: Activity) {
        val t = Themes.byId(Prefs(activity).themeId)
        applyTheme(t)
        builtTheme[activity] = t.id
        activity.window.statusBarColor = BG
        activity.window.navigationBarColor = BG
    }

    /** Call in onResume: if the theme changed elsewhere, rebuild this surface. */
    fun ensureTheme(activity: Activity) {
        val built = builtTheme[activity] ?: return
        if (built != Prefs(activity).themeId) activity.recreate()
    }

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun box(ctx: Context, fill: Int, radiusDp: Int, stroke: Boolean): GradientDrawable {
        val bg = GradientDrawable()
        bg.setColor(fill)
        bg.cornerRadius = dp(ctx, radiusDp).toFloat()
        if (stroke) bg.setStroke(1, STROKE)
        return bg
    }

    /** A box with its own border color: tint grounds carry a 45% border. */
    private fun box(ctx: Context, fill: Int, radiusDp: Int, strokeColor: Int): GradientDrawable {
        val bg = GradientDrawable()
        bg.setColor(fill)
        bg.cornerRadius = dp(ctx, radiusDp).toFloat()
        bg.setStroke(dp(ctx, 1), strokeColor)
        return bg
    }

    /** A color at 45% strength, for the border of its own tint ground. */
    fun borderOf(color: Int): Int =
        Color.argb(115, Color.red(color), Color.green(color), Color.blue(color))

    /**
     * An opaque blend: [f] of c1 over (1 - f) of c2. A translucent
     * tint laid over a pale ground washes out to nothing (the
     * active theme row in Ivory, 2026-12-22); a state that must be
     * seen is blended solid instead.
     */
    fun mix(c1: Int, c2: Int, f: Float): Int = Color.rgb(
        (Color.red(c1) * f + Color.red(c2) * (1 - f)).toInt(),
        (Color.green(c1) * f + Color.green(c2) * (1 - f)).toInt(),
        (Color.blue(c1) * f + Color.blue(c2) * (1 - f)).toInt()
    )

    /** A stronger tint, for the moment a finger is on the surface. */
    fun pressedTintOf(color: Int): Int =
        Color.argb(84, Color.red(color), Color.green(color), Color.blue(color))

    /**
     * The pressed answer every tappable surface gives: until 1.6 no row,
     * door or chip changed under the finger at all, and a tap that changes
     * nothing reads as a dead control. Wraps the view's background in a
     * state list whose pressed state is the accent tint, stronger.
     */
    fun pressable(v: View, radiusDp: Int = 12) {
        val ctx = v.context
        val normal = v.background ?: box(ctx, CARD, radiusDp, stroke = true)
        val pressed = box(ctx, pressedTintOf(GOLD), radiusDp, borderOf(GOLD))
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), normal)
        v.background = states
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
    fun card(parent: ViewGroup, gapBefore: Int = 0): LinearLayout {
        val lay = LinearLayout(parent.context)
        lay.orientation = LinearLayout.VERTICAL
        lay.background = box(parent.context, CARD, 16, stroke = true)
        lay.setPadding(dp(parent.context, 16), dp(parent.context, 14), dp(parent.context, 16), dp(parent.context, 14))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        if (gapBefore > 0) lp.topMargin = dp(parent.context, gapBefore)
        lp.bottomMargin = dp(parent.context, 12)
        parent.addView(lay, lp)
        return lay
    }

    /** The premium divider (wrap law rule 16): a hairline that
     *  carries the accent at 45% through its middle and fades to
     *  nothing at both ends. A plain straight line is class 26. */
    fun premiumDivider(parent: ViewGroup) {
        val v = View(parent.context)
        val c = borderOf(GOLD)
        val g = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0, c, c, 0)
        )
        v.background = g
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(parent.context, 1)
        )
        lp.topMargin = dp(parent.context, 2)
        lp.bottomMargin = dp(parent.context, 10)
        parent.addView(v, lp)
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

    /** The small accent label that names a territory inside its card.
     *  A territory can speak in another voice when its meaning demands it:
     *  the Danger territory is headed in the danger color, not gold. */
    fun sectionLabel(parent: ViewGroup, s: String, color: Int = GOLD): TextView {
        val tv = TextView(parent.context)
        tv.text = s.uppercase()
        tv.textSize = 12f
        tv.setTextColor(color)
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

    /** An explanation: the quiet line that says what the piece below
     *  it does. It carries its own air, 10dp beneath it toward the
     *  piece it explains, because a row card brings no top margin of
     *  its own: until 1.9.31 the Settings explanations were plain
     *  text laid directly on the row that followed, glued with zero
     *  air (Oscar's photos, 2026-12-22; wrap law rule 13). */
    fun explain(parent: ViewGroup, s: String, airAbove: Int = 0): TextView {
        val tv = TextView(parent.context)
        tv.text = s
        tv.textSize = 13f
        tv.setTextColor(MUTED)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        if (airAbove > 0) lp.topMargin = dp(parent.context, airAbove)
        lp.bottomMargin = dp(parent.context, 10)
        parent.addView(tv, lp)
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
        val pressed = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ACCENT_LO, ACCENT_HI))
        pressed.cornerRadius = dp(parent.context, 12).toFloat()
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), grad)
        b.background = states
        b.minHeight = dp(parent.context, 52)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    /** Secondary action: translucent accent ground with its 45% border. */
    fun ghostButton(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(GOLD)
        val normal = box(parent.context, GOLD_TINT, 12, borderOf(GOLD))
        val pressed = box(parent.context, pressedTintOf(GOLD), 12, borderOf(GOLD))
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), normal)
        b.background = states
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
        val normal = box(parent.context, RED_TINT, 12, borderOf(RED))
        val pressed = box(parent.context, pressedTintOf(RED), 12, borderOf(RED))
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), normal)
        b.background = states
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
        pressable(host)
        host.setOnClickListener { onClick() }
        return host
    }

    /**
     * The category picker every editor carries: a row naming the current
     * category, opening the house chooser with the categories in use, a
     * door to name a new one, and No category. Returns a setter so an
     * editor can refresh the row after loading an existing record.
     */
    fun categoryRow(
        activity: Activity, parent: LinearLayout, db: LemmaDb,
        initial: String, onPick: (String) -> Unit
    ): (String) -> Unit {
        var current = initial
        val row = navRow(parent, "") { }
        val labelTv = row.getChildAt(0) as TextView
        fun paint() {
            labelTv.text = if (current.isEmpty()) "Categoría: ninguna" else "Categoría: $current"
        }
        paint()
        row.setOnClickListener {
            val cats = db.categories()
            val items = ArrayList<String>()
            items.add("Sin categoría")
            items.addAll(cats)
            val found = cats.indexOf(current)
            val sel = if (current.isEmpty() || found < 0) 0 else found + 1
            // Adding a category is a door in the box's header now
            // (Oscar's order, 2026-12-22), not the last row of the
            // list where it waited under fifteen categories.
            choose(
                activity, "Categoría", items, sel,
                headerActionIcon = R.drawable.ic_plus,
                onHeaderAction = {
                    input(
                        activity, "Categoría nueva", "Ponle nombre a la categoría de este atajo.",
                        if (found < 0) current else "", false, "Usarla"
                    ) { name ->
                        current = name.trim()
                        paint(); onPick(current)
                    }
                }
            ) { which ->
                if (which == 0) {
                    current = ""; paint(); onPick("")
                } else {
                    current = cats[which - 1]; paint(); onPick(current)
                }
            }
        }
        return { v -> current = v; paint() }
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

    /** A search field: the sunken box, wearing its magnifier at the left. */
    fun searchField(parent: ViewGroup, hint: String): EditText {
        val e = field(parent, hint)
        val ctx = parent.context
        val d = ctx.getDrawable(R.drawable.ic_search)
        if (d != null) {
            // The lens wears the accent: the search is the working
            // field of the shelf, and its mark says so (Oscar,
            // 2026-12-22: the filter pair must not look flat).
            d.setTint(GOLD)
            val s = dp(ctx, 20)
            d.setBounds(0, 0, s, s)
            e.setCompoundDrawables(d, null, null, null)
            e.compoundDrawablePadding = dp(ctx, 10)
        }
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
        // The track must read in both states. Until 1.9.29 the off
        // track was tinted SUNKEN, the row's own color, so the
        // switch was a lone dot and its state hung on the dot's
        // color alone; the on track was the 13% tint, nearly as
        // faint. Now the on track is the accent at half strength
        // and the off track a visible grey, so position and track
        // together tell the state.
        sw.trackTintList = ColorStateList(
            states,
            intArrayOf(
                Color.argb(140, Color.red(GOLD), Color.green(GOLD), Color.blue(GOLD)),
                Color.argb(97, Color.red(MUTED), Color.green(MUTED), Color.blue(MUTED))
            )
        )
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

    // ------------------------------------------------------------ dialogs
    // One visual language, the dialogs included. Until 1.6 every dialog,
    // dropdown and choice was stock Android bursting through the register
    // the moment the user had to decide something. These builders dress a
    // dialog in the house card, house rows and house buttons, and every
    // call site in the app goes through them.

    private fun dialogShell(
        activity: Activity, title: String, body: String?,
        iconRes: Int = R.drawable.ic_medallion,
        headerActionIcon: Int? = null,
        onHeaderAction: (() -> Unit)? = null
    ): Pair<AlertDialog, LinearLayout> {
        var dlgRef: AlertDialog? = null
        val lay = LinearLayout(activity)
        lay.orientation = LinearLayout.VERTICAL
        lay.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18))
        // The premium finish (Oscar, 2026-12-21: the doors box read
        // flat): the dialog carries its icon beside its title, as wrap
        // law rule 12 has always demanded, the title speaks in the
        // accent, and under it runs the house's premium line, rule 16:
        // the accent at border strength, fading at both ends. The shell
        // itself is bordered in that same 45% accent, so the box has a
        // rim of light instead of a plain grey edge.
        val headRow = LinearLayout(activity)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.gravity = Gravity.CENTER_VERTICAL
        val icon = android.widget.ImageView(activity)
        try { icon.setImageResource(iconRes) } catch (_: Exception) {}
        // The header glyph is tinted with the accent, always: the
        // stroke icons are drawn white for runtime tinting, and
        // untinted they vanished against the light theme (Oscar's
        // Doors photo, 2026-12-22: the doors glyph was a ghost).
        // The medallion is a monochrome gold mark, so the tint is
        // faithful to it too.
        icon.setColorFilter(GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
        val ilp = LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 26))
        ilp.rightMargin = dp(activity, 10)
        headRow.addView(icon, ilp)
        val t = TextView(activity)
        t.text = title
        t.textSize = 17f
        t.setTextColor(GOLD)
        t.setTypeface(t.typeface, Typeface.BOLD)
        if (headerActionIcon != null && onHeaderAction != null) {
            t.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headRow.addView(t)
        if (headerActionIcon != null && onHeaderAction != null) {
            // A door in the header (Oscar's order, 2026-12-22, for the
            // Category box: adding must live at the top, not buried
            // as the last row of the list).
            val addBtn = android.widget.ImageView(activity)
            try { addBtn.setImageResource(headerActionIcon) } catch (_: Exception) {}
            addBtn.setColorFilter(GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
            addBtn.contentDescription = "Añadir"
            addBtn.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8))
            addBtn.background = box(activity, GOLD_TINT, 10, borderOf(GOLD))
            val alp = LinearLayout.LayoutParams(dp(activity, 36), dp(activity, 36))
            headRow.addView(addBtn, alp)
            pressable(addBtn)
            addBtn.setOnClickListener { dlgRef?.dismiss(); onHeaderAction() }
        }
        lay.addView(headRow)
        val line = View(activity)
        val fade = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                android.graphics.Color.TRANSPARENT,
                borderOf(GOLD),
                android.graphics.Color.TRANSPARENT
            )
        )
        line.background = fade
        val llp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 1))
        llp.topMargin = dp(activity, 12)
        lay.addView(line, llp)
        if (body != null) {
            val b = TextView(activity)
            b.text = body
            b.textSize = 14f
            b.setTextColor(MUTED)
            b.setPadding(0, dp(activity, 10), 0, 0)
            lay.addView(b)
        }
        val dlg = AlertDialog.Builder(activity).setView(lay).create()
        dlgRef = dlg
        dlg.setOnShowListener {
            dlg.window?.setBackgroundDrawable(box(activity, CARD, 20, borderOf(GOLD)))
            // A dialog that opens while another closes, or over a
            // raised keyboard, can come up without the window focus
            // its rows and fields expect (Oscar's report,
            // 2026-12-24: choosing in the boxes gave him a battle).
            // The window clears any not-focusable flag and takes
            // its focus by name.
            dlg.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            dlg.window?.decorView?.requestFocus()
        }
        return dlg to lay
    }

    /** style: 0 = quiet cancel, 1 = the filled action, 2 = the danger tint. */
    private fun dialogButton(activity: Activity, label: String, style: Int, onClick: () -> Unit): Button {
        val b = Button(activity)
        b.text = label
        b.isAllCaps = false
        b.textSize = 15f
        b.minHeight = dp(activity, 48)
        when (style) {
            1 -> {
                b.setTextColor(ON_ACCENT)
                val grad = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ACCENT_HI, ACCENT_LO))
                grad.cornerRadius = dp(activity, 12).toFloat()
                b.background = grad
            }
            2 -> {
                b.setTextColor(RED_SOFT)
                b.background = box(activity, RED_TINT, 12, borderOf(RED))
            }
            else -> {
                b.setTextColor(MUTED)
                b.background = box(activity, SUNKEN, 12, stroke = true)
            }
        }
        b.setOnClickListener { onClick() }
        return b
    }

    private fun dialogButtonRow(activity: Activity, lay: LinearLayout): LinearLayout {
        val rowLay = LinearLayout(activity)
        rowLay.orientation = LinearLayout.HORIZONTAL
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(activity, 14)
        lay.addView(rowLay, lp)
        return rowLay
    }

    private fun addDialogButton(activity: Activity, rowLay: LinearLayout, b: Button, first: Boolean) {
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        if (!first) lp.leftMargin = dp(activity, 8)
        rowLay.addView(b, lp)
    }

    /** A yes/no the house way: quiet Cancel, and the action in its own voice. */
    fun confirm(
        activity: Activity, title: String, body: String?,
        confirmLabel: String, danger: Boolean = false, onConfirm: () -> Unit
    ) {
        val (dlg, lay) = dialogShell(activity, title, body)
        val rowLay = dialogButtonRow(activity, lay)
        addDialogButton(activity, rowLay, dialogButton(activity, "Cancelar", 0) { dlg.dismiss() }, first = true)
        addDialogButton(activity, rowLay, dialogButton(activity, confirmLabel, if (danger) 2 else 1) {
            dlg.dismiss(); onConfirm()
        }, first = false)
        dlg.show()
    }

    /** A single choice from a list of house rows; the current one wears the tint. */
    fun choose(
        activity: Activity, title: String, items: List<String>,
        selectedIndex: Int = -1, iconRes: Int = R.drawable.ic_medallion,
        headerActionIcon: Int? = null, onHeaderAction: (() -> Unit)? = null,
        itemIcons: List<Int>? = null,
        onPick: (Int) -> Unit
    ) {
        val (dlg, lay) = dialogShell(activity, title, null, iconRes, headerActionIcon, onHeaderAction)
        // The list scrolls inside a capped window (1.9.22): until now
        // every row was stacked in the dialog with no scroll and no
        // cap, so a long list (his fifteen categories) overflowed
        // the screen and the dialog clipped its last card in half,
        // with the final entries and the Cancel row unreachable. The
        // scroll area takes at most 55% of the screen; short lists
        // keep their natural height; Cancel stays pinned below.
        val scroll = android.widget.ScrollView(activity)
        val maxH = (activity.resources.displayMetrics.heightPixels * 0.55).toInt()
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        val slp = scroll.layoutParams as LinearLayout.LayoutParams
        slp.topMargin = dp(activity, 12)
        scroll.layoutParams = slp
        lay.addView(scroll)
        val listBox = LinearLayout(activity)
        listBox.orientation = LinearLayout.VERTICAL
        scroll.addView(listBox)
        scroll.post {
            if (listBox.height > maxH && scroll.layoutParams.height != maxH) {
                scroll.layoutParams.height = maxH
                scroll.requestLayout()
            }
        }
        items.forEachIndexed { i, item ->
            val host = rowCard(listBox)
            host.orientation = LinearLayout.HORIZONTAL
            host.gravity = Gravity.CENTER_VERTICAL
            host.minimumHeight = dp(activity, 52)
            if (i == selectedIndex) {
                host.background = box(activity, GOLD_TINT, 12, borderOf(GOLD))
            }
            // A row may carry its own icon (wrap law rule 15: the
            // icons order the pieces), tinted with the accent.
            val itemIcon = itemIcons?.getOrNull(i) ?: 0
            if (itemIcon != 0) {
                val iv = android.widget.ImageView(activity)
                try { iv.setImageResource(itemIcon) } catch (_: Exception) {}
                iv.setColorFilter(GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
                val iilp = LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22))
                iilp.rightMargin = dp(activity, 10)
                host.addView(iv, iilp)
            }
            val tv = TextView(activity)
            tv.text = item
            tv.textSize = 15f
            tv.setTextColor(if (i == selectedIndex) GOLD else TEXT)
            tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            host.addView(tv)
            pressable(host)
            host.setOnClickListener { dlg.dismiss(); onPick(i) }
        }
        val rowLay = dialogButtonRow(activity, lay)
        addDialogButton(activity, rowLay, dialogButton(activity, "Cancelar", 0) { dlg.dismiss() }, first = true)
        dlg.show()
    }

    /** A short text answer: a number, or a line of text, in a house field. */
    fun input(
        activity: Activity, title: String, message: String?, initial: String,
        numberOnly: Boolean = false, okLabel: String = "Añadir",
        onOk: (String) -> Unit
    ) {
        val (dlg, lay) = dialogShell(activity, title, message)
        val field = field(lay, "")
        field.setText(initial)
        field.setSelection(initial.length)
        if (numberOnly) field.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        val rowLay = dialogButtonRow(activity, lay)
        addDialogButton(activity, rowLay, dialogButton(activity, "Cancelar", 0) { dlg.dismiss() }, first = true)
        addDialogButton(activity, rowLay, dialogButton(activity, okLabel, 1) {
            val v = field.text.toString()
            dlg.dismiss(); onOk(v)
        }, first = false)
        // The keyboard is part of the question (Oscar's report,
        // 2026-12-24: naming a category from the chooser's header
        // door, the phone's keyboard gave him a battle). A field
        // inside a dialog does not raise the IME by itself: the
        // dialog's window must ask for the keyboard by name, the
        // field must hold the focus, and the IME is shown to the
        // field in so many words.
        dlg.window?.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        )
        dlg.show()
        field.requestFocus()
        field.post {
            val imm = activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as? android.view.inputmethod.InputMethodManager
            imm?.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** A message the user must see, with one way out. */
    fun inform(activity: Activity, title: String, body: String) {
        val (dlg, lay) = dialogShell(activity, title, body)
        val rowLay = dialogButtonRow(activity, lay)
        addDialogButton(activity, rowLay, dialogButton(activity, "Aceptar", 1) { dlg.dismiss() }, first = true)
        dlg.show()
    }
}
