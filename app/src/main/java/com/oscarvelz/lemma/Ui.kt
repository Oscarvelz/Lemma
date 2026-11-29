package com.oscarvelz.lemma

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** The house register: near-black ground, cards, fine gold. Same family as Tactus. */
object Ui {
    val BG = Color.rgb(12, 12, 15)
    val CARD = Color.rgb(27, 26, 33)
    val GOLD = Color.rgb(216, 164, 65)
    val TEXT = Color.rgb(242, 237, 228)
    val MUTED = Color.rgb(167, 158, 141)
    val RED = Color.rgb(216, 96, 84)
    val GREEN = Color.rgb(120, 199, 132)

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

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

    fun card(parent: ViewGroup): LinearLayout {
        val lay = LinearLayout(parent.context)
        lay.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(CARD)
        bg.cornerRadius = dp(parent.context, 14).toFloat()
        lay.background = bg
        lay.setPadding(dp(parent.context, 16), dp(parent.context, 14), dp(parent.context, 16), dp(parent.context, 14))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(parent.context, 12)
        parent.addView(lay, lp)
        return lay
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

    fun button(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.setTextColor(Color.rgb(20, 18, 12))
        val bg = GradientDrawable()
        bg.setColor(GOLD)
        bg.cornerRadius = dp(parent.context, 10).toFloat()
        b.background = bg
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    fun ghostButton(parent: ViewGroup, s: String, onClick: () -> Unit): Button {
        val b = Button(parent.context)
        b.text = s
        b.setTextColor(GOLD)
        val bg = GradientDrawable()
        bg.setColor(Color.TRANSPARENT)
        bg.cornerRadius = dp(parent.context, 10).toFloat()
        bg.setStroke(2, GOLD)
        b.background = bg
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(parent.context, 8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    fun switchRow(parent: ViewGroup, label: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch {
        val rowLay = LinearLayout(parent.context)
        rowLay.orientation = LinearLayout.HORIZONTAL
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
        rowLay.setPadding(0, dp(parent.context, 6), 0, dp(parent.context, 6))
        parent.addView(rowLay)
        return sw
    }

    fun spacer(parent: ViewGroup, h: Int) {
        val v = View(parent.context)
        v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(parent.context, h))
        parent.addView(v)
    }
}
