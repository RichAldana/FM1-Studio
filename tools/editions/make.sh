#!/bin/sh
# FM1 Mix: the two editions from these sources (0.82).
#   tools/editions/make.sh OUT_DIR
# OUT_DIR/fm1mix-scenes : "FM1 Mix Scènes", these sources as they are (versionName ends "-scenes")
# OUT_DIR/fm1mix        : "FM1 Mix", without the scenes: their files out, tools/editions/base/Edition.kt in place of
#                         Edition.kt, the scenes' screen out of the manifest, "-scenes" out of the version.
# Both are the same application (app.fm1mix): one installed replaces the other, its settings kept.
set -e
HERE=$(cd "$(dirname "$0")/../.." && pwd)
OUT=${1:?OUT_DIR}
rm -rf "$OUT/fm1mix" "$OUT/fm1mix-scenes"
mkdir -p "$OUT"
copy() { mkdir -p "$1"; (cd "$HERE" && tar cf - --exclude='target' --exclude='*/build' --exclude='.gradle' .) | (cd "$1" && tar xf -); }
copy "$OUT/fm1mix-scenes"
copy "$OUT/fm1mix"
B="$OUT/fm1mix"
K="$B/app/src/main/java/app/fm1mix"
# the scenes' own files (the engine's scene player, native/src/scene.rs, stays: silent while nothing queues a scene)
for f in Scenes.kt SceneStore.kt ScenePlayer.kt ScenesActivity.kt PlanningView.kt GesturePadView.kt EnvelopeView.kt EqView.kt; do rm -f "$K/$f"; done
rm -rf "$B/tools/scene_check"
cp "$HERE/tools/editions/base/Edition.kt" "$K/Edition.kt"
# the manifest: the block between the edition marks
sed -i '/<!-- edition: scenes -->/,/<!-- \/edition: scenes -->/d' "$B/app/src/main/AndroidManifest.xml"
sed -i 's/versionName = "\(.*\)-scenes"/versionName = "\1"/' "$B/app/build.gradle.kts"
sed -i 's/^const val APP_VERSION = "\(.*\)-scenes"/const val APP_VERSION = "\1"/' "$K/MainActivity.kt"
echo "made: $OUT/fm1mix (FM1 Mix) and $OUT/fm1mix-scenes (FM1 Mix Scènes)"
