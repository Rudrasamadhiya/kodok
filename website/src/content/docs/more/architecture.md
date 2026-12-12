---
title: Architecture
description: The modules of the Kotlin Go repository and how they talk.
sidebar:
  order: 2
---

| Module | What it is |
|---|---|
| `protocol` | Messages between computer and phone, shared by both sides (plain JVM). |
| `api` | `KotlinGoEntry`, the interface the app calls; the dev server generates it around your first screen. |
| `client` | The phone side of the connection: dev server link, discovery, downloads, shake detection. Shared by the Kotlin Go app and the dev client. |
| `shell` | The Kotlin Go app. |
| `devclient` | The dev client added to development builds. |
| `devserver` | The `kotlingo` CLI: reads projects with Gradle, compiles, serves, builds, MCP. |
| `brand` | The icon system and its generator. |
| `website` | This site. |

## Protocol

- **WebSocket** `/ws`: the phone says hello (protocol version, runtime id, device); the server sends
  *building*, *bundle ready* (with parts), *build failed*, and agent requests.
- **HTTP**: parts by SHA-256 (gzip), `/info`, `/icon`, `/agent`.
- **mDNS** service `_kotlingo._tcp` for discovery.

## Runtime id

The Kotlin Go app's runtime id is a hash of its built-in libraries. The dev server compiles against exactly
those, and refuses a phone whose app carries different ones, with a message to update.
