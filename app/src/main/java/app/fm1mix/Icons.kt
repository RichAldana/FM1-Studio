/*
 * FM1 Mix: the drawn icons (0.77.1; 0.80 shared): stroked on a 24-unit grid, like the mock-up's, so they look the
 * same on every phone (no emoji). The scenes' planning, its small panels and the sound's tiles draw them.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

object Icons {
    val NAMES = setOf("back", "repeat", "after", "switch", "tempo", "more", "link", "fx", "sound", "length", "sheet", "trash",
        "loop", "once", "reverse", "random", "glitch", "scissors", "dice", "solo", "play", "stop")

    /** icon [name], [size] px wide, centred on ([cx], [cy]); [p] is left filled, its stroke reset */
    fun draw(cv: Canvas, p: Paint, name: String, cx: Float, cy: Float, size: Float, color: Int) {
        val u = size / 24f
        cv.save(); cv.translate(cx - 12f * u, cy - 12f * u); cv.scale(u, u)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = color
        fun line(vararg v: Float) { val q = Path(); q.moveTo(v[0], v[1]); var i = 2; while (i < v.size) { q.lineTo(v[i], v[i + 1]); i += 2 }; cv.drawPath(q, p) }
        fun shut(vararg v: Float) { val q = Path(); q.moveTo(v[0], v[1]); var i = 2; while (i < v.size) { q.lineTo(v[i], v[i + 1]); i += 2 }; q.close(); cv.drawPath(q, p) }
        fun repeat() {
            line(17f, 2f, 21f, 6f, 17f, 10f); val a = Path(); a.moveTo(3f, 11f); a.lineTo(3f, 10f); a.quadTo(3f, 6f, 7f, 6f); a.lineTo(21f, 6f); cv.drawPath(a, p)
            line(7f, 22f, 3f, 18f, 7f, 14f); val b = Path(); b.moveTo(21f, 13f); b.lineTo(21f, 14f); b.quadTo(21f, 18f, 17f, 18f); b.lineTo(3f, 18f); cv.drawPath(b, p)
        }
        when (name) {
            "back" -> line(15f, 5f, 8f, 12f, 15f, 19f)
            "repeat", "loop" -> repeat()
            "after" -> { shut(5f, 4f, 15f, 12f, 5f, 20f); line(19f, 5f, 19f, 19f) }
            "switch" -> { line(16f, 3f, 20f, 7f, 16f, 11f); line(20f, 7f, 4f, 7f); line(8f, 21f, 4f, 17f, 8f, 13f); line(4f, 17f, 20f, 17f) }
            "tempo" -> { shut(12f, 2f, 5f, 22f, 19f, 22f); line(12f, 17f, 16f, 8f) }
            "more" -> { p.style = Paint.Style.FILL; for (x in floatArrayOf(5f, 12f, 19f)) cv.drawCircle(x, 12f, 1.8f, p) }
            "link" -> {
                cv.save(); cv.rotate(-45f, 12f, 12f)
                cv.drawRoundRect(RectF(1f, 8.5f, 13f, 15.5f), 3.5f, 3.5f, p); cv.drawRoundRect(RectF(11f, 8.5f, 23f, 15.5f), 3.5f, 3.5f, p)
                cv.restore()
            }
            "fx" -> {
                line(4f, 21f, 4f, 14f); line(4f, 10f, 4f, 3f); line(12f, 21f, 12f, 12f); line(12f, 8f, 12f, 3f); line(20f, 21f, 20f, 16f); line(20f, 12f, 20f, 3f)
                line(1f, 14f, 7f, 14f); line(9f, 8f, 15f, 8f); line(17f, 16f, 23f, 16f)
            }
            "sound" -> { line(3f, 10f, 3f, 14f); line(7f, 6f, 7f, 18f); line(11f, 3f, 11f, 21f); line(15f, 7f, 15f, 17f); line(19f, 9f, 19f, 15f); line(22f, 11f, 22f, 13f) }
            "length" -> { cv.drawCircle(12f, 13f, 8f, p); line(12f, 9f, 12f, 13f, 14f, 15f); line(9f, 2f, 15f, 2f) }
            "sheet" -> {
                val a = Path(); a.moveTo(14f, 2f); a.lineTo(6f, 2f); a.quadTo(4f, 2f, 4f, 4f); a.lineTo(4f, 20f); a.quadTo(4f, 22f, 6f, 22f)
                a.lineTo(18f, 22f); a.quadTo(20f, 22f, 20f, 20f); a.lineTo(20f, 8f); a.close(); cv.drawPath(a, p); line(14f, 2f, 14f, 8f, 20f, 8f)
            }
            "trash" -> {
                line(3f, 6f, 21f, 6f)
                val a = Path(); a.moveTo(19f, 6f); a.lineTo(18f, 20f); a.quadTo(18f, 22f, 16f, 22f); a.lineTo(8f, 22f); a.quadTo(6f, 22f, 6f, 20f); a.lineTo(5f, 6f); cv.drawPath(a, p)
                line(10f, 11f, 10f, 17f); line(14f, 11f, 14f, 17f)
            }
            "once" -> { line(4f, 12f, 17f, 12f); line(13f, 7f, 18f, 12f, 13f, 17f); line(21f, 5f, 21f, 19f) }
            "reverse" -> { line(20f, 12f, 7f, 12f); line(11f, 7f, 6f, 12f, 11f, 17f); line(3f, 5f, 3f, 19f) }
            "random" -> { line(16f, 3f, 21f, 3f, 21f, 8f); line(4f, 20f, 21f, 3f); line(21f, 16f, 21f, 21f, 16f, 21f); line(15f, 15f, 21f, 21f); line(4f, 4f, 9f, 9f) }
            "glitch" -> line(2f, 12f, 6f, 12f, 8f, 5f, 11f, 19f, 13f, 9f, 15f, 14f, 17f, 12f, 22f, 12f)
            "scissors" -> { cv.drawCircle(6f, 6f, 3f, p); cv.drawCircle(6f, 18f, 3f, p); line(20f, 4f, 8.1f, 15.9f); line(14.5f, 14.5f, 20f, 20f); line(8.1f, 8.1f, 12f, 12f) }
            "solo" -> {   // headphones
                val a = Path(); a.moveTo(3f, 18f); a.lineTo(3f, 12f); a.cubicTo(3f, 4f, 21f, 4f, 21f, 12f); a.lineTo(21f, 18f); cv.drawPath(a, p)
                cv.drawRoundRect(RectF(3f, 14f, 7f, 21f), 2f, 2f, p); cv.drawRoundRect(RectF(17f, 14f, 21f, 21f), 2f, 2f, p)
            }
            "play" -> { p.style = Paint.Style.FILL; val a = Path(); a.moveTo(7f, 4f); a.lineTo(20f, 12f); a.lineTo(7f, 20f); a.close(); cv.drawPath(a, p) }
            "stop" -> { p.style = Paint.Style.FILL; cv.drawRoundRect(RectF(6f, 6f, 18f, 18f), 2f, 2f, p) }
            "dice" -> {
                cv.drawRoundRect(RectF(3f, 3f, 21f, 21f), 3f, 3f, p); p.style = Paint.Style.FILL
                for ((x, y) in listOf(8f to 8f, 16f to 16f, 12f to 12f, 16f to 8f, 8f to 16f)) cv.drawCircle(x, y, 1.5f, p)
            }
        }
        cv.restore(); p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT; p.strokeJoin = Paint.Join.MITER
    }
}
