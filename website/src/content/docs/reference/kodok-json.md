---
title: kodok.json
description: Serve a folder without Gradle.
---

A folder with a `kodok.json` is served by `kodok start` without reading Gradle. Useful for small
experiments; Gradle projects need no file.

```json
{
  "name": "Hello Kodok",
  "entry": "com.example.hello.App",
  "sources": ["src"]
}
```

| Field | |
|---|---|
| `name` | Shown in the app and the terminal. |
| `entry` | A `@Composable` function, `package.FunctionName`, shown as the first screen. |
| `sources` | Folders with Kotlin sources, relative to the file. |

Only the [SDK](/kodok/reference/sdk/)'s libraries are available, and these projects cannot make
development builds.
