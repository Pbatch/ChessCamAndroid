<div align="center">

<table>
  <tr>
    <td align=center>
      <img src="https://github.com/user-attachments/assets/f7e73c25-36f6-42b7-aae9-e970e7bcebeb" alt="ChessCam" width="512">
    </td>
  </tr>
</table>

[![Discord](https://img.shields.io/badge/Discord-00c8d6?logo=discord&logoColor=white&style=flat)](https://discord.gg/3yQth8YBp8)
[![Check](https://github.com/Pbatch/ChessCamAndroid/actions/workflows/check.yml/badge.svg)](https://github.com/Pbatch/ChessCamAndroid/actions/workflows/check.yml)
[![Licence: AGPL-3.0](https://img.shields.io/badge/licence-AGPL--3.0-blue?style=flat)](LICENSE.md)
[![Hugging Face model](https://img.shields.io/badge/%F0%9F%A4%97%20model-chesscam--mobilenetv4-ffd21e?style=flat)](https://huggingface.co/PBatch23888/chesscam-mobilenetv4)

Replace Chess eBoards with your phone camera: the native Android version of [ChessCam](https://github.com/Pbatch/ChessCam).

Do you have ideas, bugs to report or training footage? Join our [Discord Server](https://discord.gg/3yQth8YBp8).

</div>

## Features

* **Record**: point your camera at the board and the moves are recorded as you play
* **Upload**: turn a video of a game into a PGN
* **Play**: play your Lichess games on a real board
* **Broadcast**: stream a game to Lichess as you play
* **Evaluation**: see Stockfish's evaluation beside the video (on for Upload, off by default for Record and Broadcast,
  never shown in Play)
* Copy or share the PGN, open it in Lichess, or add it to a study

Unlike the web app, it can't yet choose between several back cameras, only switch between back and front.

## Model

The model is the static INT8 version of ChessCam's v6 model, published on
[Hugging Face](https://huggingface.co/PBatch23888/chesscam-mobilenetv4). It runs on the CPU with LiteRT, because LiteRT's
GPU runtime can't compile the INT8 file.

## Tracker

Finding the board, tracking the moves and writing the PGN are done by the Rust core of
[ChessCamRecorder](https://github.com/Pbatch/ChessCamRecorder), which the web app also runs.

## Engine

The evaluation comes from Stockfish 19 with its small network, built from the same source as the web app's engine.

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

Stockfish is committed ready-built, in `app/src/main/jniLibs`. `scripts/build-stockfish.sh` rebuilds it from a pinned
commit of [stockfish.js](https://github.com/nmrugg/stockfish.js), and needs the NDK.

Translations come from the web app: run `scripts/sync_strings.py` with ChessCam checked out next to this repo.
The FAQ's do too, but for the answers that differ here, which are in each language's `strings_app.xml`
with the app's other strings of its own, and are edited by hand.

## Licence

AGPL-3.0, as ChessCam is: see [LICENSE.md](LICENSE.md). The model has its own licence, which is packed into the app with
it. Stockfish is GPL-3.0, and its licence is packed in too.
