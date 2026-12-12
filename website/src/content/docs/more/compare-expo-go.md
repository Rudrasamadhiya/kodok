---
title: Kotlin Go and Expo Go
description: How Kotlin Go maps to Expo Go and EAS, for React Native developers.
sidebar:
  order: 1
---

Kotlin Go follows Expo's model, for native Kotlin and Compose instead of JavaScript.

| Expo | Kotlin Go |
|---|---|
| Expo Go app | Kotlin Go app |
| `npx expo start` | `kotlingo start` |
| Metro bundler | The dev server: Kotlin compiler, D8, aapt2 |
| Expo SDK versions | [Kotlin Go SDK versions](/kotlin-go/reference/sdk/) |
| JS-only npm packages work in Expo Go | Plain Kotlin/Java libraries are sent to the phone |
| Native modules need a development build | Native code, Hilt, Firebase need a development build |
| `expo-dev-client` | Kotlin Go's dev client |
| EAS Build profiles: development, preview, production | `kotlingo build development | preview | production` |
| `exp://` links and QR | `kotlingo://` links and QR |
| Dev menu on shake | Dev menu on shake |
| Expo MCP | `kotlingo mcp` |

## Differences

- **Builds run on your computer**, with your Gradle. There is no build cloud.
- **No account.** Projects and settings stay on the phone.
- **Updates restart the composition.** Expo's Fast Refresh keeps component state; Kotlin Go resets
  `remember` state on each save for now.
- **Android only.** Kotlin Go runs Android apps.
