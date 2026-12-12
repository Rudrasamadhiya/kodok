---
title: Libraries
description: Which libraries run in the Kotlin Go app, which are sent to the phone, and which need a development build.
sidebar:
  order: 5
---

Every library your project uses falls into one of three groups. The terminal tells you which.

## Built in

The Kotlin Go app carries a fixed set of libraries: its [SDK](/kotlin-go/reference/sdk/). Compose, Material 3,
Navigation, Lifecycle, Activity, Coroutines, Serialization, OkHttp, CameraX, Coil, DataStore, Media3 and ZXing
are in [SDK 1](/kotlin-go/reference/sdk/1/).

Your app runs with the SDK's version of these. If your project asks for a newer version, the terminal warns
you; most apps work anyway.

## Sent to the phone

A plain Kotlin or Java library that the SDK lacks (Retrofit, Moshi, Ktor client, Kotlinx DateTime, your own
JVM modules…) is converted for Android on your computer **once**, downloaded **once**, and cached on the phone.
Nothing to do.

## Needs a development build

Some libraries need to be part of an installed app:

| Kind | Examples | Why |
|---|---|---|
| Native code (`.so`) | SQLCipher, some ML and media SDKs | Native libraries load from the installed APK. |
| Manifest components | Services, receivers, providers, WorkManager workers | Android only starts components an installed app declares. |
| Build-time code changes | Hilt, Firebase's Gradle plugin | They rewrite code during the Gradle build. |
| New permissions | `RECORD_AUDIO`, location | Permissions are declared by the installed app. |

For these, make a [development build](/kotlin-go/build/development/): your own app with Kotlin Go inside,
still updated live on every save.

## Asking for a library in the SDK

Libraries are added to new SDKs. Open an issue on
[GitHub](https://github.com/Rudrasamadhiya/kotlin-go/issues) with the library and what you build with it.
