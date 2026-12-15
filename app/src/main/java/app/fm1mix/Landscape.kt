package app.fm1mix

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/*
 * 0.94: the phone on its side. The FM-1 stays on top ([LandTop]); a touch on its right edge brings out a column of
 * pastilles (the other top panels, in the user's order), and one of them folds its panel down over the FM-1 (a
 * drawer: the strip below stays playable). Below, [LandBottom]: the bottom panels on one strip, chosen with the
 * pastilles on its left (in the user's order too) or by a swipe.
 */

private fun detach(v: View) { (v.parent as? ViewGroup)?.removeView(v) }

private fun pillBg(fill: Int, stroke: Int, r: Float, d: Float) = GradientDrawable().apply {
    setColor(fill); cornerRadius = r; if (stroke != 0) setStroke((1.5f * d).toInt(), stroke)
}

/**
 * The screen on its side: [body] (the FM-1 on top, [topShare] of the height, the strip below), the drawers that
 * fold down over it and the pastilles at the FM-1's right edge. A drawer covers the FM-1; its grip pulled down makes
 * it taller (over part of the strip), pulled up or touched folds it back. Each panel keeps its height ([heights]).
 */
class LandTop(ctx: Context, body: View, private val topShare: Float, private val pages: List<Triple<String, String, View>>,
              private val heights: MutableMap<String, Float>, private val edgeRight: () -> Int,
              private val onHeight: (String, Float) -> Unit) : ViewGroup(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val tabsW = (78f * d).toInt()
    private val gripH = (22f * d).toInt()
    private val drawer = ClipFrame(ctx)
    private val holder = FrameLayout(ctx)
    private var shown = -1                       // the page in the drawer, -1: none
    private var open = false
    private var frac = topShare                  // the drawer's height, a share of the whole
    private var anim: ValueAnimator? = null
    private val tabs = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE }
    private val pills = ArrayList<TextView>()
    private val hide = Runnable { if (!open) tabs.visibility = View.GONE; edge.invalidate() }

    /** the drawer's foot: a grip. Pulled down: taller; pulled up or touched: folded back */
    private val grip = object : View(ctx) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var y0 = 0f; var f0 = 0f; var moved = false
        override fun onDraw(c: Canvas) {
            p.color = 0xFFF29B38.toInt(); c.drawRect(0f, height - 2.5f * d, width.toFloat(), height.toFloat(), p)
            p.color = 0xFF8A8C92.toInt()
            val r = RectF(width / 2f - 28f * d, height / 2f - 2.5f * d, width / 2f + 28f * d, height / 2f + 2.5f * d)
            c.drawRoundRect(r, 3f * d, 3f * d, p)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val full = this@LandTop.height.toFloat().coerceAtLeast(1f)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; f0 = frac; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - y0
                    if (Math.abs(dy) > 6f * d) moved = true
                    val f = f0 + dy / full
                    if (f >= topShare) { drawer.translationY = 0f; frac = f.coerceAtMost(1f); requestLayout() }
                    else { frac = topShare; drawer.translationY = (f - topShare) * full; requestLayout() }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved || drawer.translationY < -12f * d) close()
                    else { slide(0f, null); if (shown >= 0) { heights[pages[shown].first] = frac; onHeight(pages[shown].first, frac) } }
                }
            }
            return true
        }
    }

    /** the FM-1's right edge: a thin amber line; a touch there brings the pastilles out */
    private val edge = object : View(ctx) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            if (tabs.visibility == View.VISIBLE) return
            p.color = 0x99F29B38.toInt()
            val r = RectF(width - 5f * d, height * 0.3f, width.toFloat() + 4f * d, height * 0.7f)
            c.drawRoundRect(r, 3f * d, 3f * d, p)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) showTabs()
            return true
        }
    }

    init {
        (body.parent as? ViewGroup)?.removeView(body)
        addView(body)
        drawer.background = pillBg(0xF51A1B1F.toInt(), 0, 0f, d)
        drawer.visibility = View.GONE
        drawer.isClickable = true                  // (a touch on it does not reach what is under it)
        drawer.addView(holder, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = tabsW; bottomMargin = gripH })
        drawer.addView(grip, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, gripH, Gravity.BOTTOM))
        addView(drawer)
        addView(edge)
        for ((i, pg) in pages.withIndex()) {
            val t = TextView(ctx).apply {
                text = pg.second; textSize = 12f; gravity = Gravity.CENTER; maxLines = 1
                setOnClickListener { pick(i) }
            }
            pills += t
            tabs.addView(t, LinearLayout.LayoutParams(tabsW - (10f * d).toInt(), (30f * d).toInt()).apply { topMargin = (5f * d).toInt() })
        }
        addView(tabs)
        paint()
    }

    private fun topH() = (height * topShare).toInt()
    private fun drawerH() = (height * frac).toInt().coerceAtMost(height)

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        val th = (h * topShare).toInt(); val dh = (h * frac).toInt().coerceAtMost(h)
        fun ex(v: Int) = MeasureSpec.makeMeasureSpec(v, MeasureSpec.EXACTLY)
        getChildAt(0).measure(ex(w), ex(h))
        // (0.95.2: the drawer as wide as the FM-1, its pastilles at its right edge: the bar beside it stays in sight)
        val er = edgeRight().takeIf { it > 0 } ?: w
        drawer.measure(ex(er), ex(dh))
        edge.measure(ex((22f * d).toInt()), ex(th))
        tabs.measure(ex(tabsW), ex(maxOf(th, if (open) dh - gripH else th)))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        getChildAt(0).layout(0, 0, w, b - t)
        val er = edgeRight().takeIf { it > 0 } ?: w
        drawer.layout(0, 0, er, drawer.measuredHeight)
        edge.layout(er - edge.measuredWidth, 0, er, edge.measuredHeight)
        tabs.layout(er - tabsW, 0, er, tabs.measuredHeight)
    }

    private fun paint() {
        for ((i, t) in pills.withIndex()) {
            val on = open && i == shown
            t.background = pillBg(if (on) 0xFFF29B38.toInt() else 0xFF3A3C41.toInt(), if (on) 0xFFF29B38.toInt() else 0xFF66686E.toInt(), 15f * d, d)
            t.setTextColor(if (on) 0xFF15161A.toInt() else 0xFFE8E6E1.toInt())
        }
    }

    private fun showTabs() {
        if (pages.isEmpty()) return
        tabs.visibility = View.VISIBLE
        edge.invalidate()
        removeCallbacks(hide); if (!open) postDelayed(hide, 3000)
    }

    /** a pastille: its panel folds down (or back, when it is the one shown) */
    private fun pick(i: Int) {
        removeCallbacks(hide)
        if (open && i == shown) { close(); return }
        if (i != shown) {
            holder.removeAllViews()
            val v = pages[i].third
            detach(v)
            v.translationX = 0f; v.visibility = View.VISIBLE
            holder.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            shown = i
        }
        frac = (heights[pages[i].first] ?: topShare).coerceIn(topShare, 1f)
        requestLayout()
        if (!open) {
            open = true
            drawer.visibility = View.VISIBLE
            drawer.translationY = -drawerH().toFloat()
            slide(0f, null)
        }
        paint()
    }

    /** fold the drawer back up (the pastilles go a moment later) */
    fun close() {
        if (!open) return
        open = false
        paint()
        slide(-drawerH().toFloat()) { drawer.visibility = View.GONE; requestLayout() }
        removeCallbacks(hide); postDelayed(hide, 1500)
    }

    /** take the drawer's panel back out (the screen is laid out again) */
    fun release() { holder.removeAllViews(); removeCallbacks(hide); anim?.cancel() }

    private fun slide(to: Float, end: (() -> Unit)?) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(drawer.translationY, to).apply {
            duration = 220; interpolator = DecelerateInterpolator()
            addUpdateListener { drawer.translationY = it.animatedValue as Float }
            if (end != null) addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) = end()
            })
            start()
        }
    }
}

/** the bottom strip: its pastilles on the left (one per panel, in the user's order), the panels on the right */
class LandBottom(ctx: Context, names: List<String>, pages: List<View>, start: Int, onPage: (Int) -> Unit) : LinearLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val pills = ArrayList<TextView>()
    val zone: SwipeZone

    init {
        orientation = HORIZONTAL
        val col = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding((4f * d).toInt(), 0, (4f * d).toInt(), 0) }
        pages.forEach { detach(it) }
        zone = SwipeZone(ctx, pages, names, start, false) { i -> onPage(i); paint(i) }
        for ((i, n) in names.withIndex()) {
            val t = TextView(ctx).apply {
                text = n; textSize = 10f; gravity = Gravity.CENTER; maxLines = 1
                setOnClickListener { zone.show(i, i > zone.index) }
            }
            pills += t
            col.addView(t, LayoutParams((44f * d).toInt(), 0, 1f).apply { topMargin = (2f * d).toInt(); bottomMargin = (2f * d).toInt() })
        }
        addView(col, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(zone, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        paint(zone.index)
    }

    private fun paint(k: Int) {
        for ((i, t) in pills.withIndex()) {
            val on = i == k
            t.background = pillBg(if (on) 0xFFF29B38.toInt() else 0xFF2E2F34.toInt(), 0, 7f * d, d)
            t.setTextColor(if (on) 0xFF15161A.toInt() else 0xFFE8E6E1.toInt())
        }
    }
}

/** landscape's two parts: the FM-1 on top ([topShare] of the height), the strip below */
class LandZones(ctx: Context, private val top: View, private val bottom: View, private val topShare: Float) : ViewGroup(ctx) {
    init { addView(top); addView(bottom) }
    private fun topH(h: Int) = (h * topShare).toInt()
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs); val t = topH(h)
        top.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(t, MeasureSpec.EXACTLY))
        bottom.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h - t, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val th = topH(b - t)
        top.layout(0, 0, r - l, th)
        bottom.layout(0, th, r - l, b - t)
    }
}

/** landscape's top: the FM-1 as wide as its height asks (from the left), the bar and the app's line beside it */
class LandHead(ctx: Context, private val panel: View, private val side: View) : ViewGroup(ctx) {
    private val d = ctx.resources.displayMetrics.density
    /** where the FM-1 ends (the drawers stop there) */
    var panelRight = 0
        private set
    init { addView(panel); addView(side) }
    private fun fmW(w: Int, h: Int) = minOf(w - (196f * d).toInt(), (h * PanelLayout.WIDE_W / PanelLayout.WIDE_H).toInt()).coerceAtLeast(w / 2)
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs); val f = fmW(w, h)
        panel.measure(MeasureSpec.makeMeasureSpec(f, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        side.measure(MeasureSpec.makeMeasureSpec(w - f, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val f = fmW(r - l, b - t)
        panel.layout(0, 0, f, b - t)
        side.layout(f, 0, r - l, b - t)
        panelRight = f
    }
}
