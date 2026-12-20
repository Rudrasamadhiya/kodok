---
title: Kodok and Expo Go
description: How Kodok maps to Expo Go and EAS, for React Native developers.
sidebar:
  order: 1
---

Kodok follows Expo's model, for native Kotlin, Java and Compose instead of JavaScript.

| Expo | Kodok |
|---|---|
| Expo Go app | Kodok app |
| `npx expo start` | `kodok start` |
| Metro bundler | The dev server: Kotlin compiler, javac, D8, aapt2 |
| Expo SDK versions | [Kodok SDK versions](/kodok/reference/sdk/) |
| JS-only npm packages work in Expo Go | Plain Kotlin/Java libraries are sent to the phone |
| Native modules need a development build | Native code, Hilt, Firebase need a development build |
| `expo-dev-client` | Kodok's dev client |
| EAS Build profiles: development, preview, production | `kodok build development | preview | production` |
| `exp://` links and QR | `kodok://` links and QR |
| Dev menu on shake | Dev menu on shake |
| Expo MCP | `kodok mcp` |

## Differences

- **Builds run on your computer**, with your Gradle. There is no build cloud.
- **No account.** Projects and settings stay on the phone.
- **Updates keep state.** Like Expo's Fast Refresh, a save goes into the running app (newer than 1.1.0), and `remember`
  values and ViewModels stay. [Some edits](/kodok/develop/state/) start the app again.
- **Android only.** Kodok runs Android apps.
