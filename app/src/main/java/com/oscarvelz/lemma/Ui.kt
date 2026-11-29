package com.oscarvelz.lemma

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/**
 * The house register under the wrap law: near-black ground, bordered cards,
 * every row its own sunken card, nothing loose, gold filled for the main
 * action and gold tint for the secondary ones, red only as a tint and never
 * as the voice of a permanent button. Same family as Tactus.
 */
object Ui {
    val BG = Color.rgb(12, 12, 15)
    val CARD = Color.rgb(27, 26, 33)
    val SUNKEN = Color.rgb(19, 18, 24)
    val STROKE = Color.rgb(54, 51, 62)
    val GOLD = Color.rgb(216, 164, 65)
    val GOLD_TINT = Color.argb(36, 216, 164, 65)
    val TEXT = Color.rgb(242, 237, 228)
    val MUTED = Color.rgb(167, 158, 141)
    val RED = Color.rgb(216, 96, 84)
    val RED_SOFT = Color.rgb(232, 160, 154)
    val RED_TINT = Color.argb(36, 216, 96, 84)
    val GREEN = Color.rgb(120, 199, 132)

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
        lay.setPadding(dp(activity, 18), dp(activity, 20), dp(activity, 18), dp(activity, 20))
        val scroll = ScrollView(activity)
        scroll.addView(lay)
        activity.setContentView(scroll)
        return lay
    }

    fun title(parent: ViewGroup, text: String): TextView {
        val tv = TextView(parent.context)
        tv.text = text
        tv.textSize = 26f
        tv.setTextColor(GOLD)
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

    /** The small gold label that names a territory inside its card. */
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
        rowLay.gravity = android.view.Gravity.CENTER_VERTICAL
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

    fun button(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(Color.rgb(20, 18, 12))
        b.background = box(parent.context, GOLD, 12, stroke = false)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    /** Secondary action: translucent gold ground, gold voice. */
    fun ghostButton(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(GOLD)
        b.background = box(parent.context, GOLD_TINT, 12, stroke = false)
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
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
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
        if (multi) { e.minLines = 3; e.setSingleLine(false) } else e.setSingleLine(true)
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
        rowLay.gravity = android.view.Gravity.CENTER_VERTICAL
        val host = rowCard(parent)
        host.orientation = LinearLayout.HORIZONTAL
        host.addView(rowLay)
        val tv = TextView(parent.context)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(TEXT)
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        rowLay.addView(tv)
        val sw = Switch(parent.context)
        sw.isChecked = checked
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
