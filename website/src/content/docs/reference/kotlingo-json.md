---
title: kotlingo.json
description: Serve a folder without Gradle.
---

A folder with a `kotlingo.json` is served by `kotlingo start` without reading Gradle. Useful for small
experiments; Gradle projects need no file.

```json
{
  "name": "Hello Kotlin Go",
  "entry": "com.example.hello.App",
  "sources": ["src"]
}
```

| Field | |
|---|---|
| `name` | Shown in the app and the terminal. |
| `entry` | A `@Composable` function, `package.FunctionName`, shown as the first screen. |
| `sources` | Folders with Kotlin sources, relative to the file. |

Only the [SDK](/kotlin-go/reference/sdk/)'s libraries are available, and these projects cannot make
development builds.
