---
title: Resources and assets
description: Strings, drawables, fonts, colors and assets in Kotlin Go.
sidebar:
  order: 6
---

Your `res/` folders and `assets/` work in Kotlin Go: `R.string`, `R.drawable`, `R.font`, `R.color`,
`painterResource`, `stringResource`, and library resources too.

- Resources need **Android 11 or newer** on the phone.
- Each resource folder is compiled on its own and cached, so changing one string rebuilds only that folder.
- Adding a **new** resource gives it a new id, so all your code is compiled again for that save.
- Assets are read with `context.assets` as usual.

Changes to `AndroidManifest.xml` (activities, permissions, theme) need a
[development build](/kotlin-go/build/development/) rebuild.
