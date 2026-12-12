---
title: How it works
description: What happens between saving a file and seeing it on the phone.
sidebar:
  order: 5
---

```
Your computer: kotlingo start                    Phone: Kotlin Go app
─────────────────────────────                    ───────────────────
Gradle describes the project (once)              Compose, AndroidX, CameraX… built in (the SDK)
watch res/ ─► aapt2 (per folder, cached)         ◄── WebSocket: building / ready / errors
watch src/ ─► compile changed files              
          ─► convert to Android code (D8)        
libraries the app lacks ─► convert (once)        
          ─► parts named by SHA-256       ──────► download each part once, cache it,
                                                 load the code, show your first screen
```

## Reading the project

`kotlingo start` runs your project's own Gradle wrapper with an init script. Gradle runs your code
generators (KSP, kapt, BuildConfig) and describes every Android module: source and resource folders,
merged manifest, Kotlin compiler plugins, and every library with its jars and resources. No APK is built
and none of your files change.

## The first screen

The launcher activity comes from your merged manifest. What its `setContent { … }` shows becomes your app's
entry in Kotlin Go; your `Application` class is created too. `by viewModels()` becomes `viewModel()`.

## Libraries

Each library your app uses is sorted, the way Expo Go separates JavaScript from native code:

- **Built in**: the Kotlin Go app carries it ([SDK](/kotlin-go/reference/sdk/)). Your app uses the app's version.
- **Sent**: a plain Kotlin or Java library the app lacks is converted once and downloaded once.
- **Limited**: native code, manifest components and build-time plugins need a
  [development build](/kotlin-go/build/development/). The terminal names each one.

## Every save

Only what changed is compiled. A file whose declarations stay the same is compiled alone; changed
declarations also compile the files that use them. The phone downloads only new parts, named by their
SHA-256, and restarts your app's composition on the new code.

## Finding each other

The dev server announces itself on your Wi-Fi (mDNS, `_kotlingo._tcp`), so the app lists it with its name
and icon. It also prints a QR code and `kotlingo://` links. See [Open on your phone](/kotlin-go/develop/open-on-phone/).
