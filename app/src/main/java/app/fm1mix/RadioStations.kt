package app.fm1mix

/*
 * FM1 Mix, the web radio's stations (no Android in here, so it is checked on a computer).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

/**
 * The list a person picks a web radio from. Two sources: the community directory radio-browser.info (free and open; the
 * most listened stations of the person's country, fetched when the list is opened) and a short list kept in the app, for
 * when the phone has no network at that moment or the directory is down. A station is a name and the address of its
 * stream: MP3 or AAC only (what the app decodes); Ogg and HLS streams are left out.
 */
object RadioStations {
    class Station(val name: String, val url: String, val codec: String = "", val bitrate: Int = 0, val uuid: String = "")

    /** the directory's servers, tried in turn (its pages say the names change, and that an app must try the next one) */
    val SERVERS = listOf("de1", "de2", "fi1", "nl1", "at1").map { "https://$it.api.radio-browser.info" }

    /** the path that lists a country's stations, the most listened first (ISO 3166 code: "FR") */
    fun listPath(country: String, limit: Int = 60) =
        "/json/stations/bycountrycodeexact/${country.uppercase().filter { it in 'A'..'Z' }.take(2)}?order=clickcount&reverse=true&hidebroken=true&limit=$limit"

    /** what the directory said (a JSON list), kept to MP3 and AAC streams, one a name, at most [max] */
    fun parse(json: String, max: Int = 40): List<Station> {
        val arr = Json.arr(runCatching { Json.parse(json) }.getOrNull()) ?: return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<Station>()
        for (v in arr) {
            val o = Json.obj(v) ?: continue
            val name = (Json.str(o, "name") ?: continue).trim().replace(Regex("\\s+"), " ")
            val url = Json.str(o, "url_resolved") ?: Json.str(o, "url") ?: continue
            val codec = (Json.str(o, "codec") ?: "").uppercase()
            val hls = (o["hls"] as? Double ?: 0.0) != 0.0 || o["hls"] == true
            if (hls || !(url.startsWith("http://") || url.startsWith("https://"))) continue
            if (codec != "MP3" && !codec.startsWith("AAC")) continue
            if (name.isEmpty() || !seen.add(name.lowercase())) continue
            out += Station(name, url, codec, (Json.num(o, "bitrate") ?: 0.0).toInt(), Json.str(o, "stationuuid") ?: "")
            if (out.size >= max) break
        }
        return out
    }

    /** the stations the app knows by itself: public radios that have kept the same stream address for years, and two
     *  that are heard everywhere; the address of one that stops working is changed here, or typed in by hand */
    fun builtIn(country: String): List<Station> {
        val world = listOf(
            Station("Radio Paradise", "https://stream.radioparadise.com/mp3-128", "MP3", 128),
            Station("SomaFM · Groove Salad", "https://ice1.somafm.com/groovesalad-128-mp3", "MP3", 128))
        val fr = listOf("FIP" to "fip", "France Inter" to "franceinter", "France Culture" to "franceculture",
            "France Musique" to "francemusique", "franceinfo" to "franceinfo", "Mouv'" to "mouv")
            .map { (n, k) -> Station(n, "https://icecast.radiofrance.fr/$k-midfi.mp3", "MP3", 128) }
        return (if (country.equals("FR", true)) fr else emptyList()) + world
    }
}
