---
title: Build profiles
description: Development, preview and production builds with kodok build, like EAS Build profiles.
sidebar:
  order: 1
---

`kodok build` makes an installable app from your project with **your project's own Gradle build**,
on your computer. There are three profiles:

| Profile | Command | Output | Signed with | For |
|---|---|---|---|---|
| Development | `kodok build development` | Debug APK | Debug key | Working on code that needs your own app: native code, Hilt, Firebase. Live updates with `kodok start --dev-client`. |
| Preview | `kodok build preview` | Release APK | Your release key, or the debug key | Testing the real app; sharing it with testers. |
| Production | `kodok build production` | Release AAB | Your release key | Uploading to Google Play. |

Files are written to `.kodok/dist/` in your project, named `<applicationId>-<profile>.apk` (or `.aab`).
Add `.kodok/` to your `.gitignore`.

Kodok does not change your build files: it adds what it needs through a Gradle init script for that one build.

- [Development builds](/kodok/build/development/)
- [Preview builds](/kodok/build/preview/)
- [Production builds](/kodok/build/production/)
