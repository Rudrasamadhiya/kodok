---
title: Dev menu
description: Reload, reconnect and leave your app with the developer menu.
sidebar:
  order: 3
---

While your app is open in Kotlin Go, **shake the phone** to open the developer menu. While an update is on
its way, tapping its card opens the menu too.

| Action | What it does |
|---|---|
| **Reload** | Starts your app over from its current build, with fresh state. |
| **Go home** | Back to Kotlin Go's Projects screen. The dev server keeps running. |
| **Reconnect now** | Skips the wait after the dev server went away. |

Turn shaking off in **Profile → Settings → Shake for developer menu**; tapping the update card still works.

## Updates

When you save, your app goes out of focus behind a glass card with its icon and three steps:
**Reconnect** (when the dev server could not be reached for a few seconds), **Build** while the save compiles,
and **Update** when the new build is in. Then the card opens from the middle onto your updated app. On
Android 12 and newer the app behind it is blurred; on older phones the glass is frosted instead.

If the dev server turns the phone away (another Kotlin Go version, for example), a pill at the top says why.

## Errors

A build error shows a panel at the bottom with the compiler's messages; fix the file and save. If your app
crashes, Kotlin Go shows the crash the next time it opens and sends the stack trace to the dev server's terminal.

In a [development build](/kotlin-go/build/development/) the menu offers **Reload**, **Change dev server**
and **Run the installed code**.
