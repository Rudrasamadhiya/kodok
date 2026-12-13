---
title: Dev menu
description: Reload, reconnect and leave your app with the developer menu.
sidebar:
  order: 3
---

While your app is open in Kotlin Go, **shake the phone** or **tap the status pill** at the top to open the
developer menu.

| Action | What it does |
|---|---|
| **Reload** | Starts your app over from its current build, with fresh state. |
| **Go home** | Back to Kotlin Go's Projects screen. The dev server keeps running. |
| **Reconnect now** | Skips the wait after the dev server went away. |

Turn shaking off in **Profile → Settings → Shake for developer menu**; the status pill still works.

## The status pill

A small pill at the top says what is happening: **Building…** while a save compiles,
**Reconnecting…** when the dev server cannot be reached. It disappears when all is well.

When the new build is in, it lands like a drop at the camera: a wave runs across your app from the top,
bending it as it passes, and leaves your change behind.

## Errors

A build error shows a panel at the bottom with the compiler's messages; fix the file and save. If your app
crashes, Kotlin Go shows the crash the next time it opens and sends the stack trace to the dev server's terminal.

In a [development build](/kotlin-go/build/development/) the menu offers **Reload**, **Change dev server**
and **Run the installed code**.
