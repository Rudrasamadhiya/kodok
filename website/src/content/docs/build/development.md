---
title: Development builds
description: Your own app with Kotlin Go inside — native code, Hilt and Firebase, still live on every save.
sidebar:
  order: 2
---

A development build is **your app** — its package name, name, icon, manifest, native libraries and
every dependency — with Kotlin Go's **dev client** added. It opens to a screen where you pick your dev
server, then runs the newest code from your computer on every save.

Use it when your project needs something the [Kotlin Go app cannot run](/kotlin-go/develop/limitations/).

## Make one

```sh
kotlingo build development
```

This runs your `assembleDebug` with the dev client added to debug builds only (your release builds never
carry it). The APK is written to `.kotlingo/dist/<applicationId>-development.apk`. Install it on the phone
(copy the file, or `adb install`).

The app needs **Kotlin 2.1 or newer** and **compileSdk 34 or newer**: the dev client's libraries are built
for those. On an older Kotlin, `kotlingo build development` says so and which version you have. The
development build runs on Android 7.0 and newer, even when the app's minSdk is lower; your own builds keep it.

## Run it

```sh
kotlingo start --dev-client
```

Open your app on the phone. The first time, it shows **Development build**: pick your computer under
**On this network**, or enter the link. The app restarts on your latest code, and again after every save.
It remembers the dev server.

Shake the phone for the menu: **Reload**, **Change dev server**, **Run the installed code**.

## When to build again

| Change | Live with `--dev-client` | Needs `kotlingo build development` |
|---|---|---|
| Kotlin code | Yes | |
| Resources, manifest | | Yes |
| New or updated libraries | | Yes |
| Build files | | Yes |

## How it works

On each save the dev server compiles your Kotlin against your app's own libraries and sends the code.
The dev client saves it and restarts the app with that code loaded first, so your `Application`, Hilt and
Firebase run as in a normal build. A saved build that crashes in the first seconds is dropped, so the app
can always reach the dev server again. Requires Android 7.0 or newer.
