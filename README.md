# Kotlin Go

Run your Android Compose app on your phone from your PC, and see each saved change there, the way
Expo Go runs a React Native app. The Kotlin Go app on the phone (the shell) downloads your compiled code
and resources from the dev server and runs them. Nothing is installed per project, and no USB or wireless
debugging is needed: the phone and PC only have to be on the same Wi-Fi.

```
PC: kotlingo start                               Phone: Kotlin Go app (the shell)
──────────────────                               ────────────────────────────────
Gradle describes the project (once)              Compose, AndroidX, coroutines built in
watch res/ ─► aapt2 (per folder, cached)         ◄── WebSocket: building / ready / errors
watch src/ ─► compile changed files + users      
          ─► dex (D8)                            
libraries the shell lacks ─► dex (once)          
          ─► parts named by SHA-256       ──────► HTTP (gzip): download each part once, cache by hash,
                                                 load code in a fresh class loader, show it
```

## Try it

1. Build and install the shell app on your phone (once):
   ```
   gradlew :shell:installDebug
   ```
2. Install the command (once): `gradlew :devserver:installDist`, then put `devserver/build/install/kotlingo/bin`
   on your PATH.
3. In your Android project's folder:
   ```
   kotlingo start [--port 8081]
   ```
4. Open **Kotlin Go** on the phone and enter an address the server prints. Without Wi-Fi, plug in USB,
   run `adb reverse tcp:8081 tcp:8081` and use `localhost:8081`.
5. Edit a Kotlin file or a resource and save.

## What `kotlingo start` does

1. **Reads the project from its own Gradle.** The project's wrapper runs with Kotlin Go's init script
   (`kotlingo-model.init.gradle`), which runs the code generators (KSP, kapt, BuildConfig) and describes every
   Android module: source and resource folders, merged manifest, Kotlin compiler plugins, and every library
   with its jars, resources, manifest and native code. No APK is built and your files are not changed.
2. **Finds the first screen.** The launcher activity comes from the merged manifest; what its `setContent { ... }`
   shows becomes a generated composable. `this` becomes the Kotlin Go activity, and `by viewModels()`
   properties become `viewModel()` calls.
3. **Sorts the libraries**, like Expo Go splits JavaScript from native code:
   - **built in**: the shell carries it, and the app runs with the shell's version (a warning says when the project wants a newer one);
   - **sent**: a plain Kotlin/Java library the shell lacks is converted to DEX once and downloaded once;
   - **limited**: sent too, but native code, manifest components (services, receivers...) and Gradle plugins
     that change code at build time (Hilt, Firebase) need a real build of the app. Each is named in the terminal.
4. **Builds on every save**, compiling only what changed: a file whose declarations stay the same is compiled
   alone; changed declarations also compile the files that use them; deleted files, inline functions and new
   resource ids compile everything. The record survives restarts (`.kotlingo/` in the project).

On Reply (compose-samples): reading the project 13–70 s, first build about 40 s, an edit inside a function about 5 s.

A folder with a `kotlingo.json` is served as that file describes instead (see `examples/hello`):
`gradlew :devserver:run --args="start examples/hello"`.

Inside an app, **shake the phone** (or tap the status pill, or press the menu key with
`adb shell input keyevent 82`) for the dev menu: **Reload** starts the app over from its current build,
**Go home** returns to the address screen, **Reconnect now** skips the wait after the server went away.

### Several projects at once

Start one dev server per project, each on its own port (`kotlingo start --port 8083`), and open each one from
the home screen. Every server opens as its own task in Android's Recents, named after the project, like tabs.

### Rules of the shell (same deal as Expo Go)

- Libraries built into the shell are used at the shell's version: see the runtime block in `shell/build.gradle.kts`.
  Adding one there gives the shell a new runtime id, and the dev server asks for the new shell to be installed.
  Other pure Kotlin/Java libraries are sent to the phone.
- UI in Compose. Android resources (`R.drawable`, `R.string`, `R.font`, ...) work on Android 11 and newer.
- `viewModel()` works; each build gets its own ViewModels, which survive rotation. `SavedStateHandle` is not offered yet.
- Manifest, permission and native library changes need a real Gradle build. So do build file changes:
  restart `kotlingo start` after editing a `build.gradle.kts`.
- Each new build starts the app's composition fresh: state in `remember` resets when code or resources change.
- If the app crashes while drawing, the shell closes, with every open project. Its next start shows the crash,
  and sends the stack trace to the dev server terminal.

## Layout

| Module | What it is |
|---|---|
| `protocol` | Messages between PC and phone, shared by both sides (plain JVM). |
| `api` | `KotlinGoEntry`: the one interface the shell calls. The dev server generates its implementation around your entry function. |
| `shell` | The phone app: home screen, one task per dev server, download, verify, cache, load, dev menu, report errors. |
| `devserver` | The PC side (`kotlingo start`): read the project with Gradle, watch, compile with the embedded Kotlin compiler, dex with D8, serve. |
| `examples/hello` | A small app to try it on. |

## Roadmap

- **Now**: Gradle projects as they are; libraries the shell lacks sent to the phone; only changed files compiled.
- **Next**: Java sources; per-class DEX so an edit converts only its own classes; rereading the project when a
  build file changes; state kept across reloads; logs streamed to the PC; QR pairing.
