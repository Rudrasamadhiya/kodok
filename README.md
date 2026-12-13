<div align="center">

<picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-01-primary.svg"><img src="brand/readme/light/kotlin-go-01-primary.svg" width="128" align="absmiddle" alt="Kotlin Go"></picture>

# Kotlin Go

**Your Android Compose app on your phone, live from your computer.**<br>
Save a Kotlin file and it is running on the phone about a second later. No USB cable, no APK per change.

[![Latest release](https://img.shields.io/github/v/release/Rudrasamadhiya/kotlin-go?label=release&color=8B3BE0)](https://github.com/Rudrasamadhiya/kotlin-go/releases/latest)
[![CI](https://github.com/Rudrasamadhiya/kotlin-go/actions/workflows/ci.yml/badge.svg)](https://github.com/Rudrasamadhiya/kotlin-go/actions/workflows/ci.yml)
[![Android 8.1+](https://img.shields.io/badge/Android-8.1%2B-3DDC84?logo=android&logoColor=white)](#-the-kotlin-go-app)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE)

**[Download](https://rudrasamadhiya.github.io/kotlin-go/go/)** · **[Docs](https://rudrasamadhiya.github.io/kotlin-go/)** · **[Release notes](https://rudrasamadhiya.github.io/kotlin-go/download/changelog/)**

</div>

Kotlin Go does for Kotlin and Jetpack Compose what Expo Go does for React Native. Run `kotlingo start` in
your project, open the Kotlin Go app on the phone, and every change you save is compiled and shown there.
Your project stays as it is: Kotlin Go reads it with its own Gradle and adds nothing to it.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-06-playground.svg"><img src="brand/readme/light/kotlin-go-06-playground.svg" width="34" align="absmiddle" alt=""></picture> Quick start

```sh
# 1. Install the CLI (Windows; macOS and Linux below)
irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 | iex

# 2. In your Android project's folder
kotlingo start
```

3. Open the Kotlin Go app on the phone and tap your project under **On this network**, or scan the QR code
   in the terminal. The phone and the computer only need to be on the same Wi-Fi.

Not sure the project runs in Kotlin Go? `kotlingo doctor` checks it without building, like `expo doctor`,
and says what is in the way and how to fix it.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-05-cli.svg"><img src="brand/readme/light/kotlin-go-05-cli.svg" width="34" align="absmiddle" alt=""></picture> The CLI

The installers bring their own Java and put `kotlingo` on your `PATH`: no JDK, Android Studio or
`ANDROID_HOME` to set up. One line, always the newest release:

| Where | Run |
|---|---|
| Windows (PowerShell) | `irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 \| iex` |
| Windows (Command Prompt) | `powershell -c "irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 \| iex"` |
| macOS, Linux | `curl -fsSL https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.sh \| sh` |

### <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-08-multiplatform.svg"><img src="brand/readme/light/kotlin-go-08-multiplatform.svg" width="26" align="absmiddle" alt=""></picture> Direct downloads

| Computer | Installer | Archive |
|---|---|---|
| Windows x64 | [kotlingo-0.2.1-windows-x64-setup.exe](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-windows-x64-setup.exe) | [.zip](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-windows-x64.zip) |
| macOS Apple silicon | [kotlingo-0.2.1-macos-arm64.pkg](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-macos-arm64.pkg) | [.tar.gz](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-macos-arm64.tar.gz) |
| macOS Intel | [kotlingo-0.2.1-macos-x64.pkg](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-macos-x64.pkg) | [.tar.gz](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-macos-x64.tar.gz) |
| Linux x64 | | [kotlingo-0.2.1-linux-x64.tar.gz](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-linux-x64.tar.gz) |
| Linux arm64 | | [kotlingo-0.2.1-linux-arm64.tar.gz](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlingo-0.2.1-linux-arm64.tar.gz) |

Checksums: [SHA256SUMS.txt](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/SHA256SUMS.txt). The installers are not code-signed yet: on Windows choose
**More info → Run anyway**; on macOS right-click the package and choose **Open**. From an archive, add its
`bin` folder to your `PATH`. Linux means any glibc distribution (not Alpine). Without Android Studio, the
first `kotlingo start` offers to install the Android SDK parts Kotlin Go needs.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-01-primary.svg"><img src="brand/readme/light/kotlin-go-01-primary.svg" width="34" align="absmiddle" alt=""></picture> The Kotlin Go app

Download **[kotlin-go-0.2.1.apk](https://github.com/Rudrasamadhiya/kotlin-go/releases/download/v0.2.1/kotlin-go-0.2.1.apk)** on the phone and open it (Android asks once to
allow installs from your browser), scan the QR code on the [download page](https://rudrasamadhiya.github.io/kotlin-go/go/), or run
`adb install kotlin-go-0.2.1.apk`. Android 8.1 or newer. Updates install over the old version and keep your
projects and settings.

<p align="center">
  <picture><source media="(prefers-color-scheme: dark)" srcset="website/src/assets/app-home-dark.webp"><img src="website/src/assets/app-home.webp" width="30%" alt="Projects on this network"></picture>
  &nbsp;
  <img src="website/src/assets/app-connecting.webp" width="30%" alt="A project loading">
  &nbsp;
  <img src="website/src/assets/app-running.webp" width="30%" alt="A project running">
</p>

## Builds of your own app

When your app needs more than the Kotlin Go app can run, build it with your project's own Gradle into
`.kotlingo/dist/`. Your build files are not changed.

| Build | Command | For |
|:---:|---|---|
| <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-04-dev.svg"><img src="brand/readme/light/kotlin-go-04-dev.svg" width="44" alt="Development build"></picture><br>**Development** | `kotlingo build development`<br>then `kotlingo start --dev-client` | Native code, Hilt, Firebase, services: your app with Kotlin Go's dev client, still live on every save. Kotlin 2.1+, compileSdk 34+. |
| <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-03-preview.svg"><img src="brand/readme/light/kotlin-go-03-preview.svg" width="44" alt="Preview build"></picture><br>**Preview** | `kotlingo build preview` | The release APK, shared on your Wi-Fi with a QR code for testers. |
| <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-10-accelerator.svg"><img src="brand/readme/light/kotlin-go-10-accelerator.svg" width="44" alt="Production build"></picture><br>**Production** | `kotlingo build production` | The release AAB for Google Play. |

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-02-default.svg"><img src="brand/readme/light/kotlin-go-02-default.svg" width="34" align="absmiddle" alt=""></picture> How it works

`kotlingo start` asks your project's Gradle what it is made of once, then watches it. On every save it compiles
only the changed files (and those that use what changed), converts them with D8 and sends the parts the phone
does not have yet. While a project loads, the blue rocket flies on the phone; it is also the icon of projects
without one of their own. Libraries the app does not carry are sent once; native code, services and Gradle
plugins such as Hilt need a development build, and the terminal names each.
More: [limitations](https://rudrasamadhiya.github.io/kotlin-go/develop/limitations/) · [CLI reference](https://rudrasamadhiya.github.io/kotlin-go/reference/cli/) · [AI agents (MCP)](https://rudrasamadhiya.github.io/kotlin-go/ai/overview/).

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-07-canary.svg"><img src="brand/readme/light/kotlin-go-07-canary.svg" width="34" align="absmiddle" alt=""></picture> Build from source

```sh
gradlew :shell:installDebug          # the Kotlin Go app, on a phone plugged in over USB
gradlew :devserver:installDist       # the CLI, in devserver/build/install/kotlingo/bin
```

`brand/make_icons.py` draws the ten Launch rockets and `brand/make_readme_art.py` the flying ones on this page.

## <picture><source media="(prefers-color-scheme: dark)" srcset="brand/readme/dark/kotlin-go-09-nightly.svg"><img src="brand/readme/light/kotlin-go-09-nightly.svg" width="34" align="absmiddle" alt=""></picture> Roadmap

Next: Java sources, per-class DEX, rereading the project when a build file changes, state kept across reloads
and logs streamed to the computer.

## Contributing

Issues and pull requests are welcome: read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md) first, and report security problems as [SECURITY.md](SECURITY.md) says.
Licensed under [Apache 2.0](LICENSE). Kotlin Go is not affiliated with JetBrains, Google or Expo.
