---
title: CLI reference
description: Every kotlingo command and option.
---

```
kotlingo start [project folder] [--port <port>] [--dev-client] [--refresh] [--no-qr]
kotlingo build <development|preview|production> [project folder] [--no-share]
kotlingo mcp [--port <port>]
kotlingo setup
kotlingo doctor [project folder]
```

Run `kotlingo` with no arguments to print this.

## kotlingo start

Serves an Android Compose app to the Kotlin Go app on your phone and updates it on every save. The project
is read from its own Gradle build; nothing is installed on the phone.

| Option | |
|---|---|
| `project folder` | Default: the current folder. |
| `--port <port>` | Port to serve on. Default 8081, or the next free one up to 8100. |
| `--dev-client` | Serve your app's [development build](/kotlin-go/build/development/) instead of the Kotlin Go app. |
| `--refresh` | Ask Gradle about the project again, even though no build file changed. |
| `--no-qr` | Leave the QR code out of the banner; the `kotlingo://` links are still printed. |

**Fast restarts.** What Gradle reported is kept in `.kotlingo/gradle-model.json`. While no build file
(`*.gradle.kts`, `*.gradle`, version catalogs, `gradle.properties`, `buildSrc`) changes, `kotlingo start`
skips Gradle and is ready in a few seconds. The app's compiled code and DEX are kept too, so a restart with
no code changes compiles no Kotlin: it only compiles the app's resources again, which takes a few seconds. Run with `--refresh` after changing something Gradle
generates code from that is not a build file.

**When a build fails**, the terminal shows the first 5 errors, grouped by cause with a one-line hint for
each, and the whole list is saved in `.kotlingo/last-build.log`. When the first build fails in an app that
uses Hilt, `kotlingo start` stops: saving cannot fix that, and it says how to run the app as a
[development build](/kotlin-go/build/development/).

`.kotlingo` holds only what Kotlin Go makes again by itself; a `.gitignore` inside it keeps it out of git.

The dev server answers on HTTP:

| Path | |
|---|---|
| `/info` | JSON: project name, SDK, whether it has an icon, build state. |
| `/icon` | The project's launcher icon. |
| `/agent` | Used by `kotlingo mcp`. |

## kotlingo build

Builds an installable app with the project's own Gradle, into `.kotlingo/dist`. See [Build profiles](/kotlin-go/build/overview/).

| Option | |
|---|---|
| `development` | Debug APK with Kotlin Go's dev client. |
| `preview` | Release APK, shared on your Wi-Fi with a QR code. |
| `production` | Release AAB for Google Play. |
| `project folder` | Default: the current folder. |
| `--no-share` | Preview only: do not share the APK on the Wi-Fi. |

The terminal shows the build in five steps (Prepare, Resources, Compile, Dex, Package) on one live line,
and each finished step with its time, instead of Gradle's list of tasks. Errors and Gradle's reason for a
failure are printed in full.

## kotlingo mcp

An [MCP](/kotlin-go/ai/overview/) server on stdio for AI agents. It talks to the `kotlingo start` serving
the folder it runs in.

| Option | |
|---|---|
| `--port <port>` | Talk to the dev server on this port instead of searching 8081–8100. |

## kotlingo setup

Checks that the Android SDK has what Kotlin Go builds with, and installs what is missing after you accept
Google's Android SDK terms. With no SDK on the computer, it installs one into `~/.kotlingo/android-sdk`.
`kotlingo start` and `kotlingo build` run it by themselves when something is missing.
See [The Android SDK](/kotlin-go/get-started/install-cli/#the-android-sdk).

## kotlingo doctor

Checks the computer and the project without building anything, like `expo doctor`, and says what is in the
way of running the app and how to fix it:

- this computer: an older `kotlingo` than the newest release, the Java in use, the Android SDK and the
  parts it lacks, phones adb sees over USB, the Wi-Fi address the phone reaches, and whether port 8081 is free;
- the project, found or not, and the app's Kotlin version, compileSdk and minSdk;
- in the Kotlin Go app: Gradle plugins that write code (Hilt, Firebase), native code, Java files (a generated
  `BuildConfig` is converted, so it is fine), libraries with services or receivers, libraries newer than Kotlin Go's;
- as a development build: Kotlin 2.1 or newer and compileSdk 34 or newer.

It ends with how to run the app: `kotlingo start`, or a development build. It exits with 1 when a problem
was found, so it can run in CI.

## kotlingo --version

Prints the installed version, such as `kotlingo 0.3.1`. `kotlingo version` and `-v` do the same.

## Environment

None of these are needed: the installed `kotlingo` brings its own Java and finds or installs the SDK.

| Variable | |
|---|---|
| `ANDROID_HOME`, `ANDROID_SDK_ROOT` | Use this Android SDK, if the project's `local.properties` names none. |
| `JAVA_HOME` | Run the project's Gradle with this JDK when it is at least as new as the bundled one (Java 21); an older one is passed over, as Android Studio does. |
| `KOTLINGO_ASCII=1` | Plain ASCII output, for consoles that cannot show UTF-8. |
| `JAVA_OPTS`, `KOTLINGO_OPTS` | Extra JVM options, like `-Xmx2g`. |
