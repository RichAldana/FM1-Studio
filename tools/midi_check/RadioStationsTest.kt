package app.fm1mix

fun checkRadioStations() {
    val json = """[
      {"stationuuid":"a1","name":"  Radio  Un ","url":"http://x/1","url_resolved":"https://x/1.mp3","codec":"MP3","bitrate":128,"hls":0},
      {"stationuuid":"a2","name":"Radio Deux","url":"http://x/2","url_resolved":"","codec":"AAC+","bitrate":64,"hls":0},
      {"stationuuid":"a3","name":"Radio HLS","url_resolved":"https://x/3.m3u8","codec":"AAC","hls":1},
      {"stationuuid":"a4","name":"Radio Ogg","url_resolved":"https://x/4.ogg","codec":"OGG","hls":0},
      {"stationuuid":"a5","name":"radio un","url_resolved":"https://x/5.mp3","codec":"MP3","hls":0},
      {"stationuuid":"a6","name":"Sans adresse","codec":"MP3","hls":0},
      {"stationuuid":"a7","name":"Radio Sept","url_resolved":"ftp://x/7","codec":"MP3","hls":0}
    ]"""
    val l = RadioStations.parse(json)
    check(l.map { it.name } == listOf("Radio Un", "Radio Deux"), "MP3 and AAC kept, HLS, Ogg, doubles, no address and odd schemes left out: ${l.map { it.name }}")
    check(l[0].url == "https://x/1.mp3" && l[1].url == "http://x/2", "the resolved address first, else the plain one")
    check(l[0].bitrate == 128 && l[0].uuid == "a1", "bitrate and id kept")
    check(RadioStations.parse("not json").isEmpty() && RadioStations.parse("{}").isEmpty(), "what is not a list gives nothing")
    check(RadioStations.parse(json, max = 1).size == 1, "the list is cut at the maximum")
    check(RadioStations.listPath("fr").startsWith("/json/stations/bycountrycodeexact/FR?"), "the path takes the country in capitals")
    check(RadioStations.listPath("f/../x").contains("bycountrycodeexact/FX?") || RadioStations.listPath("f/../x").contains("/FX"), "the country code cannot change the path")
    check(RadioStations.builtIn("FR").first().name == "FIP" && RadioStations.builtIn("US").size == 2, "the built-in list: Radio France for FR, two world ones always")
}
