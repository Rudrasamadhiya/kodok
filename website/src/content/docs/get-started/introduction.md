---
title: Introduction
description: What Kotlin Go is, what it is for, and how it compares to Expo Go.
sidebar:
  order: 1
---

Kotlin Go runs your **native Android app written in Kotlin and Jetpack Compose** on your phone, straight
from the project on your computer. Every time you save a file, the phone shows the change.

It has two parts:

| Part | Where it runs | What it does |
|---|---|---|
| **Kotlin Go app** | Your Android phone | Finds your computer on the Wi-Fi, downloads your compiled app and runs it. One app for all your projects. |
| **`kotlingo` CLI** | Your computer (Windows, macOS, Linux) | Reads your project with its own Gradle build, compiles what changed, and serves it to the phone. Also builds APKs and AABs, and runs an MCP server for AI agents. |

## Why

Building and installing an Android app on every change is slow. Kotlin Go skips the install: the app
on the phone stays the same, and only your code and resources travel. It is what Expo Go does for
React Native, for native Kotlin.

## What you need

- An Android phone with Android 8.1 or newer, on the same Wi-Fi as your computer.
- An Android project that uses Compose and builds with Gradle (Android Studio's templates do).
- On the computer: Windows, macOS or Linux. The `kotlingo` installer brings its own Java and sets up the
  Android SDK parts it needs on first start.

No USB cable, developer options, USB debugging or wireless debugging are needed.

## How a project runs

1. `kotlingo start` asks your project's own Gradle build to describe it: sources, resources, libraries.
2. It compiles your Kotlin and resources on your computer and converts them for Android.
3. The Kotlin Go app downloads the result over Wi-Fi and runs your app's first screen.
4. You save a file; only what changed is compiled again, and the phone updates.

Read [How it works](/kotlin-go/get-started/how-it-works/) for the details.

## When you need more

The Kotlin Go app carries a fixed set of libraries, its [SDK](/kotlin-go/reference/sdk/). Plain Kotlin and Java
libraries outside it are sent to the phone. Native code, Hilt, Firebase's Gradle plugin and new manifest
entries need your own app: a [development build](/kotlin-go/build/development/), which is still updated live.

| | Kotlin Go app | Development build |
|---|---|---|
| Install per project | No | Yes, once |
| Live updates on save | Yes | Yes |
| Libraries | SDK + plain Kotlin/Java | Everything your app uses |
| Native code, Hilt, Firebase plugin | No | Yes |
| App name and icon | Kotlin Go | Your app's |
