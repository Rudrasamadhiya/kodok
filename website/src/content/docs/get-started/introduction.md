---
title: Introduction
description: What Kodok is, what it is for, and how it compares to Expo Go.
sidebar:
  order: 1
---

Kodok runs your **native Android app, written in Kotlin or Java**, on your phone, straight from the
project on your computer. Every time you save a file, the phone shows the change. Compose apps run in
the Kodok app; apps built on Java activities and Views run as a development build (see
[Java apps](/kodok/develop/java/)).

It has two parts:

| Part | Where it runs | What it does |
|---|---|---|
| **Kodok app** | Your Android phone | Finds your computer on the Wi-Fi, downloads your compiled app and runs it. One app for all your projects. |
| **`kodok` CLI** | Your computer (Windows, macOS, Linux) | Reads your project with its own Gradle build, compiles what changed, and serves it to the phone. Also builds APKs and AABs, and runs an MCP server for AI agents. |

## Why

Building and installing an Android app on every change is slow. Kodok skips the install: the app
on the phone stays the same, and only your code and resources travel. It is what Expo Go does for
React Native, for native Kotlin and Java.

## What you need

- An Android phone with Android 8.1 or newer, on the same Wi-Fi as your computer.
- An Android project that builds with Gradle (Android Studio's templates do), in Kotlin, Java or both.
  The Kodok app runs Compose apps; others run as a development build.
- On the computer: Windows, macOS or Linux. The `kodok` installer brings its own Java and sets up the
  Android SDK parts it needs on first start.

No USB cable, developer options, USB debugging or wireless debugging are needed.

## How a project runs

1. `kodok start` asks your project's own Gradle build to describe it: sources, resources, libraries.
2. It compiles your Kotlin and resources on your computer and converts them for Android.
3. The Kodok app downloads the result over Wi-Fi and runs your app's first screen.
4. You save a file; only what changed is compiled again, and the phone updates.

Read [How it works](/kodok/get-started/how-it-works/) for the details.

## When you need more

The Kodok app carries a fixed set of libraries, its [SDK](/kodok/reference/sdk/). Plain Kotlin and Java
libraries outside it are sent to the phone. Native code, Hilt, Firebase's Gradle plugin and new manifest
entries need your own app: a [development build](/kodok/build/development/), which is still updated live.

| | Kodok app | Development build |
|---|---|---|
| Install per project | No | Yes, once |
| Live updates on save | Yes | Yes |
| Libraries | SDK + plain Kotlin/Java | Everything your app uses |
| Native code, Hilt, Firebase plugin | No | Yes |
| App name and icon | Kodok | Your app's |
