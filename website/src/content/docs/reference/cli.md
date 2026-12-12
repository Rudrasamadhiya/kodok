---
title: CLI reference
description: Every kotlingo command and option.
---

```
kotlingo start [project folder] [--port <port>] [--dev-client]
kotlingo build <development|preview|production> [project folder] [--no-share]
kotlingo mcp [--port <port>]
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

## kotlingo mcp

An [MCP](/kotlin-go/ai/overview/) server on stdio for AI agents. It talks to the `kotlingo start` serving
the folder it runs in.

| Option | |
|---|---|
| `--port <port>` | Talk to the dev server on this port instead of searching 8081–8100. |

## Environment

| Variable | |
|---|---|
| `ANDROID_HOME`, `ANDROID_SDK_ROOT` | Where the Android SDK is, if not in `local.properties`. |
| `JAVA_HOME` | The JDK (17 or newer) to run with. |
| `JAVA_OPTS`, `KOTLINGO_OPTS` | Extra JVM options, like `-Xmx2g`. |
