/*
 * FM1 Mix: a small panel at the bottom of the screen (0.77), for the few choices an icon opens (the scenes' planning):
 * rows of chips, the screen kept visible above it. Not a page: nothing to go back to.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.content.res.ColorStateList
import android.widget.TextView

class QuickPanel(private val act: Activity) {
    private val dialog = Dialog(act)
    private val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    private var build: (QuickPanel.() -> Unit)? = null
    private var heading = ""
    private val titleView: TextView
    private val rows = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    /** the rows scroll when they are taller than 62% of the screen */
    private val scroll = object : ScrollView(act) {
        override fun onMeasure(w: Int, h: Int) {
            val max = (act.resources.displayMetrics.heightPixels * 0.62f).toInt()
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST))
        }
    }.apply { isVerticalScrollBarEnabled = false }

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * act.resources.displayMetrics.density

    init {
        box.background = GradientDrawable().apply {
            setColor(Sheet.BG)
            cornerRadii = floatArrayOf(dpf(20f), dpf(20f), dpf(20f), dpf(20f), 0f, 0f, 0f, 0f)
        }
        box.setPadding(dp(14), dp(10), dp(14), dp(18))
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleView = TextView(act).apply { textSize = 15f; setTextColor(Sheet.INK); typeface = Typeface.DEFAULT_BOLD; maxLines = 1 }
        head.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(TextView(act).apply {
            text = "✕"; textSize = 16f; setTextColor(Sheet.DIM); gravity = Gravity.CENTER
            contentDescription = tr("Fermer", "Close"); setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(dp(40), dp(36)))
        box.addView(head)
        scroll.addView(rows)
        box.addView(scroll)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(box)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setGravity(Gravity.BOTTOM)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setDimAmount(0.25f)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setWindowAnimations(android.R.style.Animation_InputMethod)
        }
    }

    /** the panel with its [title] (a lambda: it can give the title again when a value changes) and its rows */
    fun show(title: String, f: QuickPanel.() -> Unit): QuickPanel {
        heading = title; build = f
        refresh()
        dialog.show()
        return this
    }

    /** built again (a value changed) */
    fun refresh() {
        titleView.text = heading
        rows.removeAllViews()
        build?.invoke(this)
    }

    fun title(t: String) { heading = t; titleView.text = t }
    fun close() = dialog.dismiss()
    fun onClose(f: () -> Unit): QuickPanel { dialog.setOnDismissListener { f() }; return this }

    class Chip(val text: String, val on: Boolean = false, val danger: Boolean = false, val click: () -> Unit)

    /** a row: its small [label], then its chips (scrolling sideways when they do not fit) */
    fun row(label: String?, vararg chips: Chip) {
        if (label != null) rows.addView(TextView(act).apply {
            text = label; textSize = 12f; setTextColor(Sheet.DIM); setPadding(dp(2), dp(10), 0, dp(4))
        })
        val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        for (c in chips) {
            line.addView(TextView(act).apply {
                text = c.text; textSize = 14f; gravity = Gravity.CENTER; maxLines = 1
                setPadding(dp(14), 0, dp(14), 0)
                setTextColor(if (c.on) 0xFF14161A.toInt() else if (c.danger) Sheet.RED else Sheet.INK)
                background = GradientDrawable().apply {
                    cornerRadius = dpf(18f)
                    if (c.on) setColor(Sheet.AMBER) else { setColor(Sheet.CARD); setStroke(dp(1), Sheet.LINE) }
                }
                setOnClickListener { c.click() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { rightMargin = dp(8) })
        }
        rows.addView(HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(line) })
    }

    /** a slider: [label] and its value shown ([show]); [onChange] while it moves (the panel is not built again);
     *  a tap on the value brings it back to [rest]. [steps]: the number of positions (a fine slider by default) */
    fun slider(label: String, value: Float, min: Float, max: Float, rest: Float, steps: Int = 200, show: (Float) -> String, onChange: (Float) -> Unit) {
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(2), dp(10), 0, 0) }
        head.addView(TextView(act).apply { text = label; textSize = 12f; setTextColor(Sheet.DIM) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val v = TextView(act).apply { text = show(value); textSize = 13f; setTextColor(Sheet.INK); typeface = Typeface.DEFAULT_BOLD; setPadding(dp(10), dp(4), dp(2), dp(4)) }
        head.addView(v)
        rows.addView(head)
        fun toP(x: Float) = ((x - min) / (max - min) * steps).toInt().coerceIn(0, steps)
        fun toV(p: Int) = min + (max - min) * p / steps
        val bar = SeekBar(act).apply {
            this.max = steps; progress = toP(value)
            progressTintList = ColorStateList.valueOf(Sheet.AMBER); thumbTintList = ColorStateList.valueOf(Sheet.AMBER)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar, p: Int, user: Boolean) { if (user) { val x = toV(p); v.text = show(x); onChange(x) } }
                override fun onStartTrackingTouch(b: SeekBar) {}
                override fun onStopTrackingTouch(b: SeekBar) {}
            })
        }
        v.setOnClickListener { bar.progress = toP(rest); v.text = show(rest); onChange(rest) }
        rows.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
    }

    /** a view of its own (a curve), the panel's width */
    fun view(v: View) = rows.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

    class Tile(val icon: String, val text: String, val on: Boolean, val click: () -> Unit)

    /** a row of big tiles, each an icon over its name, side by side, the same width */
    fun tiles(label: String?, vararg ts: Tile) {
        if (label != null) rows.addView(TextView(act).apply { text = label; textSize = 12f; setTextColor(Sheet.DIM); setPadding(dp(2), dp(10), 0, dp(4)) })
        val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        for ((k, t) in ts.withIndex()) {
            line.addView(object : View(act) {
                val pp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(c: android.graphics.Canvas) {
                    val d = act.resources.displayMetrics.density
                    pp.style = android.graphics.Paint.Style.FILL; pp.color = if (t.on) Sheet.AMBER else Sheet.CARD
                    c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 12f * d, 12f * d, pp)
                    if (!t.on) { pp.style = android.graphics.Paint.Style.STROKE; pp.strokeWidth = 1f * d; pp.color = Sheet.LINE; c.drawRoundRect(0.5f * d, 0.5f * d, width - 0.5f * d, height - 0.5f * d, 12f * d, 12f * d, pp); pp.style = android.graphics.Paint.Style.FILL }
                    val ink = if (t.on) 0xFF14161A.toInt() else Sheet.INK
                    Icons.draw(c, pp, t.icon, width / 2f, height * 0.38f, 20f * d, ink)
                    pp.color = ink; pp.textSize = 11f * d; pp.textAlign = android.graphics.Paint.Align.CENTER
                    pp.typeface = if (t.on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    c.drawText(t.text, width / 2f, height - 9f * d, pp)
                }
            }.apply { contentDescription = t.text; isClickable = true; setOnClickListener { t.click() } },
                LinearLayout.LayoutParams(0, dp(56), 1f).apply { if (k > 0) leftMargin = dp(6) })
        }
        rows.addView(line)
    }

    class Card(val title: String, val value: String, val sub: String, val color: Int, val on: Boolean, val click: () -> Unit)

    /** a row of cards (a band of the equaliser: its colour, its name, its value): the one chosen is outlined */
    fun cards(vararg cs: Card) {
        val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        for ((k, c) in cs.withIndex()) {
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply { cornerRadius = dpf(12f); setColor(0xFF14161A.toInt()); if (c.on) setStroke(dp(1), Sheet.AMBER) }
                setOnClickListener { c.click() }
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    addView(View(act).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.color) } }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(6) })
                    addView(TextView(act).apply { text = c.title; textSize = 12f; setTextColor(Sheet.DIM) })
                })
                addView(TextView(act).apply { text = c.value; textSize = 16f; setTextColor(Sheet.INK); typeface = Typeface.DEFAULT_BOLD })
                addView(TextView(act).apply { text = c.sub; textSize = 11f; setTextColor(Sheet.DIM) })
            }
            line.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (k > 0) leftMargin = dp(8) })
        }
        rows.addView(line)
    }

    fun note(t: String) = rows.addView(TextView(act).apply { text = t; textSize = 12f; setTextColor(Sheet.DIM); setPadding(dp(2), dp(10), 0, 0) })
}
