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
import android.widget.TextView

class QuickPanel(private val act: Activity) {
    private val dialog = Dialog(act)
    private val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    private var build: (QuickPanel.() -> Unit)? = null
    private var heading = ""
    private val titleView: TextView
    private val rows = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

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
        box.addView(rows)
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

    fun note(t: String) = rows.addView(TextView(act).apply { text = t; textSize = 12f; setTextColor(Sheet.DIM); setPadding(dp(2), dp(10), 0, 0) })
}
