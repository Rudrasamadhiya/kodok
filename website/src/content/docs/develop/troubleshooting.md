---
title: Troubleshooting
description: Fixes for the common problems.
sidebar:
  order: 9
---

## The project does not appear on the phone

- Same Wi-Fi on both? Guest networks often keep devices apart.
- On Windows, allow **Java** on private networks when the firewall asks. To check later: Windows Security →
  Firewall → Allow an app through firewall.
- Use the QR code or **Enter link** instead: discovery can be blocked while connections work.

## "No Android SDK found"

Install Android Studio, or set `ANDROID_HOME`, or add `sdk.dir=…` to your project's `local.properties`.

## "Ports 8081 to 8100 are all in use"

Other dev servers (or Metro) are running. Stop some, or pick a port: `kotlingo start --port 9000`.

## Reading the project fails

`kotlingo start` runs your Gradle wrapper; the error above the message is Gradle's. Make sure
`./gradlew assembleDebug` works in the project first.

## A library "needs a development build"

See [Libraries](/kotlin-go/develop/libraries/). Make a [development build](/kotlin-go/build/development/).

## The app crashed

Open Kotlin Go again: it shows the crash. The full stack trace is in the dev server's terminal.
With an AI agent connected, `app_logs` returns it too.

## Out of memory on the computer

Big projects compile in a 1 GB heap. Close other Gradle builds, or set `JAVA_OPTS=-Xmx2g` before `kotlingo start`.
