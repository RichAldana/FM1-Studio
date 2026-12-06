/*
 * FM1 Mix: the machine kept on behind the scenes' screen (0.80.1). The main screen switches the emulated FM-1 and
 * the audio engine off when it is covered (onStop); the scenes play through that engine, so while their screen is
 * in front the main screen leaves everything on. When the app itself goes away from the scenes' screen, that
 * screen asks the main one to switch off (sleep), and on again when it comes back (wake).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

object AudioKeep {
    /** set by the main screen as it opens the scenes' screen: its next onStop leaves the machine on */
    @Volatile var forScenes = false
    /** the main screen left the machine on (it is covered by the scenes' screen) */
    @Volatile var kept = false
    /** the scenes' screen switched it off (the app went away) and switches it on when it comes back */
    @Volatile var slept = false
    /** the main screen's own switching off and on (its onStop's and onStart's work) */
    var sleep: (() -> Unit)? = null
    var wake: (() -> Unit)? = null
}
