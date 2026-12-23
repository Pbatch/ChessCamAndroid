# ChessCam for Android

[![Check](https://github.com/Pbatch/ChessCamAndroid/actions/workflows/check.yml/badge.svg)](https://github.com/Pbatch/ChessCamAndroid/actions/workflows/check.yml)

A native Android port of [ChessCam](https://github.com/Pbatch/ChessCam): point your phone at a real chess board and get
the moves as they're played.

* **Record** a game with the camera
* **Upload** a video of a game and turn it into a PGN
* **Play** your Lichess games on a real board
* **Broadcast** a game to Lichess as you play
* Copy or share the PGN, open it in Lichess, or add it to a study

## How it works

| Part | What does it |
|---|---|
| Camera and video | CameraX, and Media3 for files (`ui/Feeds.kt`, `mode/VideoPlayer.kt`) |
| Reading the board | [v6 static INT8](https://huggingface.co/PBatch23888/chesscam-mobilenetv4) on LiteRT's CPU runtime with 4 threads (`vision/PieceModel.kt`) |
| Finding the board, tracking moves, PGN | `chesscam-core`, the Rust core of [ChessCamRecorder](https://github.com/Pbatch/ChessCamRecorder), which the web app also runs |
| The loop between them | `recorder/Recorder.kt`, a port of the recorder's `recorder.ts` |
| Lichess | `lichess/`, `mode/PlayController.kt`, `mode/BroadcastController.kt` |

The model runs on the CPU because LiteRT's GPU runtime can't compile the INT8 file.

## Build

You need:

* JDK 21
* the Android SDK (platform 37.1), with `ANDROID_HOME` set to it
* the Rust core, in one of two ways:
  * **From source:** check out ChessCamRecorder next to this repo and run `scripts/build-core.sh`. It needs the NDK
    (`ANDROID_NDK_HOME`), `cargo install cargo-ndk`, and the Rust targets `aarch64-linux-android` and
    `x86_64-linux-android`. Gradle then uses that checkout.
  * **From GitHub Packages:** set `GITHUB_ACTOR` and `GITHUB_TOKEN`, a token with `read:packages`.

Then:

```
./gradlew :app:installDebug          # onto a connected phone
scripts/check.sh                     # ktlint, unit tests, Android Lint (with compose-lints) and a debug build
```

`scripts/check.sh` needs [ktlint](https://github.com/pinterest/ktlint) 1.8.0; `scripts/check.sh --format` fixes formatting.
CI runs the same checks and a release build on every pull request (`.github/workflows/check.yml`), and keeps the debug APK
to try on a phone.

The build downloads the model from a pinned Hugging Face commit and checks its hash. To change the model, edit the top of
`app/build.gradle.kts`.

Translations come from the web app: run `scripts/sync_strings.py` with ChessCam checked out next to this repo.

## Not ported

* Stockfish's evaluation bar
* The FAQ
* Choosing between several back cameras (it switches between back and front)

## Licence

AGPL-3.0, as ChessCam is: see [LICENSE.md](LICENSE.md). The model has its own licence, which is packed into the app with
it.
