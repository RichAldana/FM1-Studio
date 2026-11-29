#!/bin/sh
# Checks MidiProfiles.kt on the JVM (finding a profile from a device name, writing a taught one), then has fm1-map read
# the profile it wrote.   KOTLINC=/path/to/kotlinc tools/midi_check/check.sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
SRC="$HERE/../../app/src/main/java/app/fm1mix"
OUT=${TMPDIR:-/tmp}/fm1mix-midi-check.jar
rm -f "$OUT"
JSON=${TMPDIR:-/tmp}/fm1mix-taught.json
"${KOTLINC:-kotlinc}" -jvm-target 17 -include-runtime -d "$OUT" "$SRC/MidiProfiles.kt" "$SRC/Faders.kt" "$SRC/Sources.kt" "$SRC/Feasibility.kt" "$SRC/StreamFrames.kt" "$SRC/RadioStations.kt" "$SRC/SessionProfiles.kt" "$SRC/InterfaceChoices.kt" "$SRC/DrawnCurve.kt" "$SRC/LoopTempo.kt" "$SRC/Json.kt" "$SRC/Lang.kt" "$HERE/MidiProfilesTest.kt" "$HERE/FadersTest.kt" "$HERE/SourcesTest.kt" "$HERE/FeasibilityTest.kt" "$HERE/StreamFramesTest.kt" "$HERE/RadioStationsTest.kt" "$HERE/SessionProfilesTest.kt" "$HERE/InterfaceChoicesTest.kt" "$HERE/DrawnCurveTest.kt" "$HERE/LoopTempoTest.kt" 2>&1 | grep -v "^warning: \|^Picked up" || true
java -cp "$OUT" app.fm1mix.MidiProfilesTestKt "$JSON" "$HERE/../../app/src/main/assets/fader-profiles" 2>&1 | grep -v "^Picked up"
(cd "$HERE/../../native" && cargo run --release --example profile_check -- "$JSON" "$HERE"/../../app/src/main/assets/profiles/*.json 2>&1 | tail -12)
