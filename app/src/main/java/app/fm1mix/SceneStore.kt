/*
 * FM1 Mix: the scenes being worked on (0.73). Kept in the app's files between two openings, and written into the
 * project with the rest (MainActivity's save and load), so a project carries its scenes.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import java.io.File

object SceneStore {
    val scenes = mutableListOf<Scenes.Scene>()
    var current = 0
    private var loaded = false

    private fun file(ctx: Context) = File(ctx.filesDir, "scenes.json")

    fun ensure(ctx: Context) {
        if (loaded) return
        loaded = true
        scenes.clear()
        scenes += Scenes.fromJson(runCatching { file(ctx).readText() }.getOrNull())
        current = current.coerceIn(0, (scenes.size - 1).coerceAtLeast(0))
    }

    fun save(ctx: Context) { runCatching { file(ctx).writeText(Scenes.toJson(scenes)) } }

    /** the scene shown; a first one made when there is none */
    fun scene(ctx: Context): Scenes.Scene {
        ensure(ctx)
        if (scenes.isEmpty()) { scenes += Scenes.Scene(tr("Scène 1", "Scene 1")); save(ctx) }
        current = current.coerceIn(0, scenes.size - 1)
        return scenes[current]
    }

    /** the project's scenes (JSON array text) */
    fun json(ctx: Context): String { ensure(ctx); return Scenes.toJson(scenes) }

    /** a project's scenes, in place of these (none in an older project) */
    fun replace(ctx: Context, text: String?) {
        loaded = true
        scenes.clear()
        scenes += Scenes.fromJson(text)
        current = 0
        save(ctx)
    }
}
