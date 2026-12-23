<div align="center">

<picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-01-primary.svg"><img src="brand/readme/light/kodok-01-primary.svg" width="128" align="absmiddle" alt="Kodok"></picture>

# Kodok

**Your Android Compose app on your phone, live from your computer.**<br>
Save a Kotlin or Java file and it is running on the phone a few seconds later. No USB cable, no APK per change.

[![Latest release](https://img.shields.io/github/v/release/Rudrasamadhiya/kodok?label=release&color=8B3BE0)](https://github.com/Rudrasamadhiya/kodok/releases/latest)
[![CI](https://github.com/Rudrasamadhiya/kodok/actions/workflows/ci.yml/badge.svg)](https://github.com/Rudrasamadhiya/kodok/actions/workflows/ci.yml)
[![Android 8.1+](https://img.shields.io/badge/Android-8.1%2B-3DDC84?logo=android&logoColor=white)](#-the-kodok-app)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE)

**[Download](https://rudrasamadhiya.github.io/kodok/go/)** · **[Docs](https://rudrasamadhiya.github.io/kodok/)** · **[Release notes](https://rudrasamadhiya.github.io/kodok/download/changelog/)**

<br>

<a href="https://rudrasamadhiya.github.io/kodok/demo/kodok-demo.mp4"><img src="brand/readme/kodok-demo.gif" width="860" alt="Three edits saved in App.kt on the PC; each one shows on a real Android phone a second or two later"></a>

<sub>Real recording: <code>examples/hello</code> on a Samsung Galaxy A70s. Each save is on the phone in under two seconds.</sub>

</div>

Kodok does for native Android (Kotlin, Java and Jetpack Compose) what Expo Go does for React Native.
Run `kodok start` in your project, open the Kodok app on the phone, and every change you save is
compiled and shown there. Your project stays as it is: Kodok reads it with its own Gradle and adds
nothing to it.

**Java apps too.** Java files are compiled with `javac` beside the Kotlin code, Java 21 included. A
Compose app with Java files runs in the Kodok app; an app whose first screen is a Java activity with
Views runs as a [development build](https://rudrasamadhiya.github.io/kodok/build/development/), still
live on every save. See [Java apps](https://rudrasamadhiya.github.io/kodok/develop/java/).

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-06-playground.svg"><img src="brand/readme/light/kodok-06-playground.svg" width="34" align="absmiddle" alt=""></picture> Quick start

```sh
# 1. Install the CLI (Windows; macOS and Linux below)
irm https://github.com/Rudrasamadhiya/kodok/releases/latest/download/install.ps1 | iex

# 2. In your Android project's folder
kodok start
```

3. Open the Kodok app on the phone and tap your project under **On this network**, or scan the QR code
   in the terminal. The phone and the computer only need to be on the same Wi-Fi.

Not sure the project runs in Kodok? `kodok doctor` checks it without building, like `expo doctor`,
and says what is in the way and how to fix it.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-05-cli.svg"><img src="brand/readme/light/kodok-05-cli.svg" width="34" align="absmiddle" alt=""></picture> The CLI

The installers bring their own Java and put `kodok` on your `PATH`: no JDK, Android Studio or
`ANDROID_HOME` to set up. One line, always the newest release:

| Where | Run |
|---|---|
| Windows (PowerShell) | `irm https://github.com/Rudrasamadhiya/kodok/releases/latest/download/install.ps1 \| iex` |
| Windows (Command Prompt) | `powershell -c "irm https://github.com/Rudrasamadhiya/kodok/releases/latest/download/install.ps1 \| iex"` |
| macOS, Linux | `curl -fsSL https://github.com/Rudrasamadhiya/kodok/releases/latest/download/install.sh \| sh` |

### <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-08-multiplatform.svg"><img src="brand/readme/light/kodok-08-multiplatform.svg" width="26" align="absmiddle" alt=""></picture> Direct downloads

Every installer and archive, for Windows x64, macOS (Apple silicon and Intel) and Linux (x64 and arm64),
is on the [Download page](https://rudrasamadhiya.github.io/kodok/download/) and in the
[latest release](https://github.com/Rudrasamadhiya/kodok/releases/latest), with `SHA256SUMS.txt` beside them. The installers are not code-signed yet: on Windows choose
**More info → Run anyway**; on macOS right-click the package and choose **Open**. From an archive, add its
`bin` folder to your `PATH`. Linux means any glibc distribution (not Alpine). Without Android Studio, the
first `kodok start` offers to install the Android SDK parts Kodok needs.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-01-primary.svg"><img src="brand/readme/light/kodok-01-primary.svg" width="34" align="absmiddle" alt=""></picture> The Kodok app

Download the **Kodok APK** from the [latest release](https://github.com/Rudrasamadhiya/kodok/releases/latest) on the phone and open it (Android asks once to
allow installs from your browser), scan the QR code on the [download page](https://rudrasamadhiya.github.io/kodok/go/), or run
`adb install kodok-<version>.apk`. Android 8.1 or newer. Updates install over the old version and keep your
projects and settings.

<p align="center">
  <picture><source media="(prefers-color-scheme: dark)" srcset="website/src/assets/app-home-dark.webp"><img src="website/src/assets/app-home.webp" width="30%" alt="Projects on this network"></picture>
  &nbsp;
  <img src="website/src/assets/app-connecting.webp" width="30%" alt="A project building">
  &nbsp;
  <img src="website/src/assets/app-running.webp" width="30%" alt="A project running">
</p>

## Builds of your own app

When your app needs more than the Kodok app can run, build it with your project's own Gradle into
`.kodok/dist/`. Your build files are not changed.

| Build | Command | For |
|:---:|---|---|
| <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-04-dev.svg"><img src="brand/readme/light/kodok-04-dev.svg" width="44" alt="Development build"></picture><br>**Development** | `kodok build development`<br>then `kodok start --dev-client` | Native code, Hilt, Firebase, services: your app with Kodok's dev client, still live on every save. compileSdk 34+; Kotlin 2.1+ if it uses Kotlin. Java-only apps too. |
| <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-03-preview.svg"><img src="brand/readme/light/kodok-03-preview.svg" width="44" alt="Preview build"></picture><br>**Preview** | `kodok build preview` | The release APK, shared on your Wi-Fi with a QR code for testers. |
| <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-10-accelerator.svg"><img src="brand/readme/light/kodok-10-accelerator.svg" width="44" alt="Production build"></picture><br>**Production** | `kodok build production` | The release AAB for Google Play. |

See [tested apps and reference timings](docs/tested-apps.md).

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-02-default.svg"><img src="brand/readme/light/kodok-02-default.svg" width="34" align="absmiddle" alt=""></picture> How it works

`kodok start` asks your project's Gradle what it is made of once, then watches it. On every save it compiles
only the changed files (and those that use what changed), converts them with D8 and sends the parts the phone
does not have yet. While a project loads, the blue rocket flies on the phone; it is also the icon of projects
without one of their own. Libraries the app does not carry are sent once; native code, services and Gradle
plugins such as Hilt need a development build, and the terminal names each.
More: [limitations](https://rudrasamadhiya.github.io/kodok/develop/limitations/) · [CLI reference](https://rudrasamadhiya.github.io/kodok/reference/cli/) · [AI agents (MCP)](https://rudrasamadhiya.github.io/kodok/ai/overview/).

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-07-canary.svg"><img src="brand/readme/light/kodok-07-canary.svg" width="34" align="absmiddle" alt=""></picture> Build from source

```sh
gradlew :shell:installDebug          # the Kodok app, on a phone plugged in over USB
gradlew :devserver:installDist       # the CLI, in devserver/build/install/kodok/bin
```

`brand/make_icons.py` draws the ten Launch rockets and `brand/make_readme_art.py` the flying ones on this page.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kodok-09-nightly.svg"><img src="brand/readme/light/kodok-09-nightly.svg" width="34" align="absmiddle" alt=""></picture> Roadmap

Next: ViewModels kept across saves, rereading the project when a build file changes, and logs
streamed to the computer.

## Contributing

Issues and pull requests are welcome: read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md) first, and report security problems as [SECURITY.md](SECURITY.md) says.
Licensed under [Apache 2.0](LICENSE). Kodok is not affiliated with JetBrains, Google or Expo.
