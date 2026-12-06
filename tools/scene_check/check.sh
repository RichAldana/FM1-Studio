#!/bin/sh
# Checks Scenes.kt on the JVM: the planning and the flow chart drawn from one list of clips (links, moves, loops
# refused, removal, the player's schedule, the project's JSON).   KOTLINC=/path/to/kotlinc tools/scene_check/check.sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
SRC="$HERE/../../app/src/main/java/app/fm1mix"
OUT=${TMPDIR:-/tmp}/fm1mix-scene-check.jar
rm -f "$OUT"
"${KOTLINC:-kotlinc}" -jvm-target 17 -include-runtime -d "$OUT" "$SRC/Scenes.kt" "$SRC/Json.kt" "$SRC/Lang.kt" "$HERE/SceneTest.kt" 2>&1 | grep -v "^warning: \|^Picked up" || true
java -cp "$OUT" app.fm1mix.SceneTestKt 2>&1 | grep -v "^Picked up"
