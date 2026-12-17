---
title: Install the Kodok app
description: Install Kodok on your Android phone from its APK.
sidebar:
  order: 4
---

Kodok is installed from its APK, published on [GitHub Releases](https://github.com/Rudrasamadhiya/kodok/releases).

1. On the phone, open [Download](/kodok/download/) and tap the APK link.
2. Open the downloaded file. The first time, Android asks to allow installs from your browser or file
   app: allow it, then go back and tap **Install**.
3. Open **Kodok**.

Requirements: Android 8.1 (API 27) or newer. Android resources in your app (`R.drawable`, `R.string`, fonts)
need Android 11 or newer.

## Permissions

| Permission | Why |
|---|---|
| Internet | Find dev servers on your Wi-Fi and download your app. |
| Camera | Scan QR codes, and for your own apps that use CameraX. Asked when first needed. |

Kodok does not need USB debugging, wireless debugging or developer options.

## Update

Install a newer APK over the old one; your projects and settings stay. Each version runs one
[SDK](/kodok/reference/sdk/): see [app versions](/kodok/download/app-versions/).

## From source

```sh
./gradlew :shell:installDebug
```

with the phone connected over USB, or build `shell/build/outputs/apk/debug/shell-debug.apk` and copy it over.
