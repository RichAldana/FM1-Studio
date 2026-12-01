// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

/**
 * Adaptive clock (0.59): the emulated firmware's MHz, lowered by steps when the phone cannot keep up. Pure logic, no
 * Android: the activity feeds the [Breaker] now and then, and acts on what it says.
 *
 * The loop: (1) the advised clock is loaded; the breaker watches for crackling or a saturated processor; when it trips,
 * the user picks a strategy (the app's: cut effects, lighten the interface; the phone's: lower the clock by
 * [STEP] MHz); (2) the clock is lowered, the firmware's state saved and the firmware started again; (3) again at (1).
 * The floor is the firmware's measured minimum: below it the firmware itself no longer holds.
 */
object AutoMhz {
    const val STEP = 20
    /** nothing is judged for this long after a start (the queues learn their margins, the firmware boots) */
    const val GRACE_MS = 10_000L
    /** the emulation over [LOAD_PCT] % this long trips the breaker */
    const val LOAD_MS = 3_000L
    const val LOAD_PCT = 98
    /** or [EVENTS] dropouts within [WINDOW_MS] */
    const val EVENTS = 3
    const val WINDOW_MS = 10_000L
    /** at most this many lowerings in a row; the count starts over after [CALM_MS] without one */
    const val MAX_DOWN = 3
    const val CALM_MS = 300_000L
    /** "Ignore": the breaker keeps quiet this long */
    const val IGNORE_MS = 120_000L

    class Breaker {
        private val events = ArrayDeque<Long>()
        private var lastU = -1L
        private var highSince = 0L
        private var started = 0L
        private var quietUntil = 0L

        /** a (re)start at [now]: grace period, nothing counted */
        fun reset(now: Long) { events.clear(); lastU = -1; highSince = 0; started = now; quietUntil = 0 }

        /** keep quiet until [until] (the user ignored it) */
        fun hold(until: Long) { quietUntil = until; events.clear(); highSince = 0 }

        /** the emulation's load (%) and the dropouts' running count at [now]: true when the breaker trips */
        fun feed(now: Long, load: Int, dropouts: Long): Boolean {
            if (now - started < GRACE_MS || now < quietUntil) { lastU = dropouts; highSince = 0; return false }
            if (lastU in 0 until dropouts) events.addLast(now)
            lastU = dropouts
            while (events.isNotEmpty() && now - events.first() > WINDOW_MS) events.removeFirst()
            if (load >= LOAD_PCT) { if (highSince == 0L) highSince = now } else highSince = 0
            val trip = events.size >= EVENTS || (highSince != 0L && now - highSince >= LOAD_MS)
            if (trip) { events.clear(); highSince = 0 }
            return trip
        }
    }

    /** the lowest clock for a firmware: its measured minimum (to the ten), never under 80; 120 when never measured */
    fun floor(minMhz: Int?): Int = if (minMhz == null) 120 else maxOf(80, (minMhz + 9) / 10 * 10)

    /** the next clock down from [current], or null when [current] is at the floor already */
    fun next(current: Int, floor: Int): Int? = if (current <= floor) null else maxOf(floor, current - STEP)

    /** the lowerings in a row */
    class Descents {
        private var n = 0
        private var last = 0L
        fun allowed(now: Long): Boolean { if (last != 0L && now - last > CALM_MS) n = 0; return n < MAX_DOWN }
        fun done(now: Long) { if (last != 0L && now - last > CALM_MS) n = 0; n++; last = now }
        fun reset() { n = 0; last = 0 }
    }
}
