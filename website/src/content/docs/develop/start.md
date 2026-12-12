---
title: Run your project
description: kotlingo start, the first build, ports, and what the terminal tells you.
sidebar:
  order: 1
---

In your project's root folder (the one with `settings.gradle.kts` or `settings.gradle`):

```sh
kotlingo start
```

Or name the folder: `kotlingo start path/to/project`.

## What you see

1. **Reading the project with Gradle.** Once per start: 10 seconds on a small app, a minute on a big one.
2. **The banner**: project name, SDK, a QR code, and a `kotlingo://` link for each network of your computer.
3. **Building…** then **Built in …**, with how many files were compiled and why.
4. A line for each phone that connects or leaves.

Warnings name libraries that need a [development build](/kotlin-go/build/development/), and libraries
whose version differs from the Kotlin Go app's.

## Ports

The dev server uses port **8081**. If it is taken, it tries the next ones up to 8100. To choose one:

```sh
kotlingo start --port 8083
```

A port given with `--port` must be free.

## Projects without Gradle

A folder with a [`kotlingo.json`](/kotlin-go/reference/kotlingo-json/) is served as that file describes.
Useful for small experiments.

## Stop

Press <kbd>Ctrl</kbd>+<kbd>C</kbd>. The phone shows **Reconnecting…** and picks up again when the server comes back.

## When to restart

Restart `kotlingo start` after you change a build file (`build.gradle.kts`, `libs.versions.toml`,
`settings.gradle.kts`): the project is read again with the new libraries and settings.
