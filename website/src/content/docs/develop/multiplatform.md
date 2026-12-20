---
title: Kotlin Multiplatform apps
description: Running the Android app of a Kotlin Multiplatform project with Kodok, shared code included.
sidebar:
  order: 2
---

Kodok runs the **Android app** of a Kotlin Multiplatform project. Run `kodok start` in the project, as for any
other app. Save a file in `commonMain` or `androidMain` and only what changed is compiled and sent.

This needs a Kodok version newer than 1.1.0.

## What works

- **Shared modules**, with `com.android.kotlin.multiplatform.library` or the older `com.android.library`, and
  apps whose one module is both the app and the shared code.
- **`expect` and `actual`**: saving either one compiles both. Source sets between `commonMain` and
  `androidMain` work too.
- **Generated code**: Room (KSP), BuildKonfig and Compose Multiplatform's `Res` class. Gradle runs the
  generators when `kodok start` reads the project.

Many of these apps use a library with native code, such as `sqlite-bundled`. They need a
[development build](/kodok/build/development/): `kodok build development` once, then `kodok start --dev-client`.
`kodok doctor` says which libraries do.

## Not yet

- **iOS, desktop and web**: Kodok is for Android. Their code is left out.
- **Files in `composeResources`**: after changing a text, image or font there, run
  `kodok start --refresh`.
- **Modules with only a `jvm()` target**, and plain Kotlin or Java modules: their code runs, but changes in them
  need `kodok start --refresh` too.
