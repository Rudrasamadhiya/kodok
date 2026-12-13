---
title: Quick start
description: From nothing to your app on the phone, live, in five steps.
sidebar:
  order: 2
---

## 1. Install the Kotlin Go app

On your phone, download the APK from [Download](/kotlin-go/download/) and open it. See
[Install the app](/kotlin-go/get-started/install-app/) if Android asks questions.

## 2. Install the CLI

Run the installer for your computer from [Get Kotlin Go](/kotlin-go/go/). It brings its own Java and
puts `kotlingo` on your PATH ([Install the CLI](/kotlin-go/get-started/install-cli/)). In a new terminal,
check it:

```sh
kotlingo
```

It prints its usage.

## 3. Start your project

In your Android project's folder (the one with `settings.gradle.kts`):

```sh
kotlingo start
```

The first start reads the project with Gradle (up to a minute on a big project), then builds. It prints
a QR code and your project's links:

```
  Kotlin Go · MyApp · SDK 1
  Scan the code with the Kotlin Go app (or the phone's camera), or pick MyApp
  under "On this network" in the app. The phone must be on the same Wi-Fi.
    kotlingo://192.168.1.20:8081
```

## 4. Open it on the phone

Open Kotlin Go. Your project appears under **On this network** with its icon; tap it. Or tap
**Scan QR code** and scan the terminal. Your app's first screen opens.

## 5. Edit and save

Change some text in a composable and save. The phone shows **Building…** for a moment, then your change arrives in a ripple across the screen.

## Next

- [Open on your phone](/kotlin-go/develop/open-on-phone/): every way to connect.
- [Dev menu](/kotlin-go/develop/dev-menu/): reload, reconnect, go home.
- [Libraries](/kotlin-go/develop/libraries/): what runs in the app, and what needs a development build.
