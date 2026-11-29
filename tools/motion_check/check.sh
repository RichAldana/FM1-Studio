#!/bin/sh
# Plays Motion.kt's chain of patterns on the JVM (a stand-in for Native, a fake clock) and checks it.
#   KOTLINC=/path/to/kotlinc ANDROID_JAR=/path/to/android.jar tools/motion_check/check.sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
SRC="$HERE/../../app/src/main/java/app/fm1mix"
OUT=${TMPDIR:-/tmp}/fm1mix-motion-check.jar
"${KOTLINC:-kotlinc}" -jvm-target 17 -classpath "$ANDROID_JAR" -include-runtime -d "$OUT" "$SRC/Motion.kt" "$HERE"/*.kt 2>&1 \
  | grep -v "^warning: \|^Picked up" || true
java -cp "$OUT:$ANDROID_JAR" app.fm1mix.ChainTestKt 2>&1 | grep -v "^Picked up"
