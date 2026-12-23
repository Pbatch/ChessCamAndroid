#!/usr/bin/env bash
# Builds Stockfish 19 with the small network for Android, from the source of the engine the web app runs, into
# app/src/main/jniLibs. The results are committed, so this is only needed to change the engine.
#   ANDROID_NDK_HOME=~/android/android-ndk-r28c scripts/build-stockfish.sh
set -euo pipefail
commit=0d5dd7944f88c817c07a26bc4fb1905d5f9c46d6 # nmrugg/stockfish.js v19.0.1
api=26                                          # minSdk
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the NDK root}"
libs="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/jniLibs"
bin=("$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin)
export PATH="${bin[0]}:$PATH"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

git init -q "$work/arm64-v8a"
git -C "$work/arm64-v8a" fetch -q --depth 1 https://github.com/nmrugg/stockfish.js.git "$commit"
git -C "$work/arm64-v8a" checkout -q FETCH_HEAD
# The fork is only built for browsers, and its native main doesn't compile without this
sed -i.bak 's/uci\.loop();/uci->loop();/' "$work/arm64-v8a/src/main.cpp"
# Checks the network against the hash in its name
make -C "$work/arm64-v8a/src" net LITE_NET=yes
cp -r "$work/arm64-v8a" "$work/x86_64"

build() { # ABI, Stockfish's ARCH, compiler prefix
    make -C "$work/$1/src" -j4 build ARCH="$2" COMP=ndk LITE_NET=yes COMPCXX="$3-linux-android$api-clang++" \
        >"$work/$1.log" 2>&1 || { tail -n 40 "$work/$1.log" >&2; return 1; }
    mkdir -p "$libs/$1"
    # Android only unpacks, and lets an app run, files named like a library
    llvm-strip -o "$libs/$1/libstockfish.so" "$work/$1/src/stockfish"
}
build arm64-v8a armv8 aarch64 & arm=$!
build x86_64 x86-64-sse41-popcnt x86_64 & x86=$!
wait "$arm"
wait "$x86"
# Its licence has to travel with it
mkdir -p "$libs/../assets"
cp "$work/arm64-v8a/Copying.txt" "$libs/../assets/stockfish-LICENSE"
ls -l "$libs"/*/libstockfish.so
