#!/bin/sh
# Builds libfm1mix.so for arm64 phones into app/src/main/jniLibs.
# Needs: rustup (stable, recent: fm1-core uses `if let` guards), the Android NDK
# (ANDROID_NDK_HOME set), and `cargo install cargo-ndk`.
set -e
[ -d third_party/fm1-emu/crates ] || git submodule update --init --recursive
# FM1 Mix's patches over fm1-emu (patches/README.md): those already there taken off (newest first), then all applied
for p in $(ls patches/fm1-emu-*.patch | sort -r); do git -C third_party/fm1-emu apply --reverse --check "../../$p" 2>/dev/null && git -C third_party/fm1-emu apply --reverse "../../$p"; done; for p in patches/fm1-emu-*.patch; do git -C third_party/fm1-emu apply "../../$p"; done
rustup target add aarch64-linux-android
cd native
cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release
