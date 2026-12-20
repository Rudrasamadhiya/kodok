---
title: Limitations
description: What the Kodok app cannot run, and what to do instead.
sidebar:
  order: 8
---

The Kodok app is one installed app that runs many projects, so a few things need your own installed app,
a [development build](/kodok/build/development/):

- **Native libraries** (`.so` files).
- **Manifest changes**: new activities, services, receivers, providers, permissions, intent filters.
- **Build-time plugins**: Hilt (Dagger), Firebase's `google-services` plugin, other bytecode transforms.
- **Firebase**: its SDKs check the package name and signing key of the installed app, which is Kodok's.
  Plain HTTP backends (Supabase, your own API, Ktor or OkHttp clients) work in Kodok.
- **A first screen written in Java** (an activity with XML layouts or Views): the Kodok app starts a first
  screen written in Kotlin with Compose. Java files anywhere else in the app are compiled with `javac`; see [Java apps](/kodok/develop/java/).
- **Build file changes**: restart `kodok start`.

Kotlin Multiplatform projects have a few of their own; see [Kotlin Multiplatform apps](/kodok/develop/multiplatform/).

Everything else (UI, navigation, ViewModels, networking, images, camera, media, local storage) works in
the Kodok app.
