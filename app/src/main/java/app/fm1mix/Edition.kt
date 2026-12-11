/*
 * FM1 Mix: the edition (0.82): this is "FM1 Mix", without the scenes (tools/editions/make.sh puts this file in place
 * of the scenes edition's). A project made with the scenes keeps them: they are read as they are and written back.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.app.Activity
import android.content.Context
import org.json.JSONObject

object Edition {
    const val SCENES = false
    const val NAME = ""
    const val UPDATE_REPO = "RichAldana/FM1-Studio"

    fun openScenes(a: Activity, bpm: Float) {}

    /** the scenes of the project last opened, untouched (the other edition's work is not lost) */
    private var kept: String? = null

    fun projectSave(ctx: Context, json: JSONObject) { kept?.let { json.put("scenes", org.json.JSONArray(it)) } }

    fun projectLoad(ctx: Context, json: JSONObject) { kept = json.optJSONArray("scenes")?.toString() }
}
