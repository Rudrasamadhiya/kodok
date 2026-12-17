---
title: Java apps
description: Running Android apps written in Java, or in Java and Kotlin together, with Kodok.
sidebar:
  order: 2
---

Kodok compiles the Java files in your app with `javac`, next to its Kotlin files, and sends the result
to the phone like any other code. Save a `.java` file and the phone updates, the same as with Kotlin.

## Which way to run it

| Your app | Runs in | How |
|---|---|---|
| Kotlin and Compose, with some Java files (models, helpers, older screens) | The Kodok app | `kodok start` |
| Java first screen: an activity with XML layouts or Views | Your own [development build](/kodok/build/development/) | `kodok build development` once, then `kodok start --dev-client` |

The Kodok app starts a first screen written in Kotlin with Compose. When your app's launcher activity is
a Java file, `kodok start` and `kodok doctor` say so and give the two commands for a development build,
which starts your app's own activities, Java or Kotlin.

## What works

- **Java 21**: records, sealed types, pattern matching in `switch` and `instanceof`, text blocks, `var`.
  D8 turns it into code every Android version runs, down to your app's `minSdk`. (On a JDK 17, if you run
  Kodok from source, Java 17.)
- **Kotlin and Java calling each other**, both ways, in the same module or across modules.
- **Generated code**: `BuildConfig`, ViewBinding, and Java annotation processors such as Room, Dagger or
  EventBus (`annotationProcessor` in Gradle). Gradle runs them when `kodok start` reads the project; their
  output is compiled with your code.
- **Errors** name the file, line and column, like `MainActivity.java:41:40: ';' expected`.

## Tried on

- [Vendroid](https://github.com/Vencord/Vendroid): 13 Java files, a Java first screen, AGP 9.1.
- [wallabag](https://github.com/wallabag/android-app): 165 Java files, no Kotlin, the EventBus annotation processor.

Both ran as development builds on an Android 9 phone, and a saved Java change showed on it in 2 to 7 seconds.

## On every save

A changed Java file compiles the app's Kotlin again too, so a Java method whose signature changed is
reported where Kotlin calls it, instead of failing on the phone. Builds stay quick: a few seconds for a
small app.

## Not yet

- **Annotation processors run when `kodok start` starts**, not on every save. After changing what they
  read (a Room `@Entity`, a Dagger module), restart `kodok start`.
- **Lombok** changes code while `javac` runs, which Kodok's compile does not do: apps using it need
  Android Studio's build.
- **Java newer than 21** (Java 22's unnamed variables, for example).
