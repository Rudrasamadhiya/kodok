---
title: Build profiles
description: Development, preview and production builds with kotlingo build, like EAS Build profiles.
sidebar:
  order: 1
---

`kotlingo build` makes an installable app from your project with **your project's own Gradle build**,
on your computer. There are three profiles:

| Profile | Command | Output | Signed with | For |
|---|---|---|---|---|
| Development | `kotlingo build development` | Debug APK | Debug key | Working on code that needs your own app: native code, Hilt, Firebase. Live updates with `kotlingo start --dev-client`. |
| Preview | `kotlingo build preview` | Release APK | Your release key, or the debug key | Testing the real app; sharing it with testers. |
| Production | `kotlingo build production` | Release AAB | Your release key | Uploading to Google Play. |

Files are written to `.kotlingo/dist/` in your project, named `<applicationId>-<profile>.apk` (or `.aab`).
Add `.kotlingo/` to your `.gitignore`.

Kotlin Go does not change your build files: it adds what it needs through a Gradle init script for that one build.

- [Development builds](/kotlin-go/build/development/)
- [Preview builds](/kotlin-go/build/preview/)
- [Production builds](/kotlin-go/build/production/)
