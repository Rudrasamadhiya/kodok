---
title: How it works
description: What happens between saving a file and seeing it on the phone.
sidebar:
  order: 5
---

```
Your computer: kodok start                    Phone: Kodok app
─────────────────────────────                    ───────────────────
Gradle describes the project (once)              Compose, AndroidX, CameraX… built in (the SDK)
watch res/ ─► aapt2 (per folder, cached)         ◄── WebSocket: building / ready / errors
watch src/ ─► compile changed files (Kotlin,      
             then Java with javac)               
          ─► convert to Android code (D8)        
libraries the app lacks ─► convert (once)        
          ─► parts named by SHA-256       ──────► download each part once, cache it,
                                                 load the code, show your first screen
```

## Reading the project

`kodok start` runs your project's own Gradle wrapper with an init script. Gradle runs your code
generators (KSP, kapt, BuildConfig) and describes every Android module: source and resource folders,
merged manifest, Kotlin compiler plugins, and every library with its jars and resources. No APK is built
and none of your files change.

## The first screen

The launcher activity comes from your merged manifest. What its `setContent { … }` shows becomes your app's
entry in Kodok; your `Application` class is created too. `by viewModels()` becomes `viewModel()`.

## Libraries

Each library your app uses is sorted, the way Expo Go separates JavaScript from native code:

- **Built in**: the Kodok app carries it ([SDK](/kodok/reference/sdk/)). Your app uses the app's version.
- **Sent**: a plain Kotlin or Java library the app lacks is converted once and downloaded once.
- **Limited**: native code, manifest components and build-time plugins need a
  [development build](/kodok/build/development/). The terminal names each one.

## Every save

Only what changed is compiled. A file whose declarations stay the same is compiled alone; changed
declarations also compile the files that use them. Java files are compiled again with `javac` whenever
any code changed, since they may use any Kotlin class. The phone downloads only new parts, named by their
SHA-256.

The new code goes into the running app: its objects stay, and their methods change. For that, each method Kodok sends
first looks whether there is a newer version of it. An edit this can't do loads the whole app again. See
[State and ViewModels](/kodok/develop/state/).

## Finding each other

The dev server announces itself on your Wi-Fi (mDNS, `_kodok._tcp`), so the app lists it with its name
and icon. It also prints a QR code and `kodok://` links. See [Open on your phone](/kodok/develop/open-on-phone/).
