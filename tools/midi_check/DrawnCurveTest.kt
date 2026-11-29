package app.fm1mix

/** read the points back as Motion.Lane.at does: in lines between them */
private fun readBack(t: IntArray, v: FloatArray, pos: Float): Float {
    if (pos <= t[0]) return v[0]
    if (pos >= t[t.size - 1]) return v[v.size - 1]
    var i = 1
    while (t[i] < pos) i++
    val a = t[i - 1].toFloat(); val b = t[i].toFloat()
    return v[i - 1] + (v[i] - v[i - 1]) * (pos - a) / (b - a)
}

private fun sameBack(c: DrawnCurve): Boolean {
    val (t, v) = c.points()
    return (0 until c.ticks()).all { kotlin.math.abs(readBack(t, v, it.toFloat()) - c.v[it]) < 1e-3f }
}

fun checkDrawnCurve() {
    val c = DrawnCurve(2)
    check(c.ticks() == 192 && c.v.all { it == 0.5f }, "two bars, 96 ticks a bar, flat in the middle")
    check(c.points().first.size == 2, "a flat curve is two points")
    c.paint(0, 0f, 95, 1f)
    check(c.v[0] == 0f && c.v[95] == 1f && kotlin.math.abs(c.v[48] - 48f / 95f) < 1e-5f, "a stroke is a line between its ends")
    check(c.points().first.size <= 5 && sameBack(c), "a line is few points, and reads back the same")
    c.paint(150, 0.9f, 120, 0.1f)
    check(c.v[150] == 0.9f && c.v[120] == 0.1f, "a stroke backwards too")
    c.paint(10, 2f, 10, -1f)
    check(c.v[10] == 0f, "values stay inside 0..1")
    c.step = 12
    c.paint(30, 0.3f, 30, 0.3f)
    check((24 until 36).all { c.v[it] == 0.3f }, "on a 1/8 grid the whole step takes the value")
    c.shape(DrawnCurve.SQUARE)
    check(c.v[0] == 1f && c.v[60] == 0f && sameBack(c), "a square: steps, kept as two points each, read back the same")
    c.step = 0
    c.shape(DrawnCurve.SINE, 2)
    check(c.v[0] < 0.01f && kotlin.math.abs(c.v[24] - 1f) < 0.01f && sameBack(c), "a sine twice a bar, read back the same")
    c.shape(DrawnCurve.RANDOM, seed = 7)
    val a = c.v.copyOf(); c.shape(DrawnCurve.RANDOM, seed = 7)
    check(a.contentEquals(c.v) && (0 until 6).all { c.v[it] == c.v[0] }, "random: the same seed the same curve, one value a step")
    c.shape(DrawnCurve.RAMP_UP); c.resize(4)
    check(c.bars == 4 && c.ticks() == 384 && c.v[0] < 0.02f && c.v[383] > 0.95f, "stretched onto 4 bars")
    c.resize(1)
    check(c.ticks() == 96, "squeezed onto 1 bar")
    c.load(2, floatArrayOf(0f, 1f))
    check(c.bars == 2 && c.v[0] == 0f && c.v[191] == 1f, "loaded from a lane's values")
}
