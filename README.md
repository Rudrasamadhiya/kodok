# Kotlin Go

Run your Android app on your phone from your PC, and see each saved change there. Two ways in:

- **`kotlingo start`** for any Gradle Android project, as it is: no config file, no code changes.
  Kotlin Go asks the project's own Gradle what it is made of, installs a debug build with the Kotlin Go
  client inside, then compiles only the Kotlin files you save and restarts the app on them.
- **`kotlingo serve`** for a small single-module Compose project: nothing to install, the Kotlin Go app on
  the phone (the shell) downloads and runs it, several projects side by side.

## `kotlingo start`

Install the command once (`gradlew :devserver:installDist`, then put `devserver/build/install/kotlingo/bin`
on your PATH). Connect the phone over USB with USB debugging on, then in your project's folder:

```
kotlingo start [--port 8081]
```

1. Your project's Gradle wrapper runs with Kotlin Go's init script (`kotlingo-model.init.gradle`). It builds the
   debug APK with the client library added and describes every Android module: source and resource folders,
   the exact compile classpath, Kotlin settings, the app id. Your project's files are not touched.
2. The APK is installed (keeping the app's data), the port is forwarded with `adb reverse`, and the app opens.
3. On every save:
   - **Kotlin files** are compiled against what Gradle built, turned into DEX and sent to the app, which restarts
     on them. Each patch holds every edit since the install.
   - **Anything else** (resources, Java, manifests, build files, deleted files, and Kotlin files with annotations
     that KSP or kapt read, like `@Inject` or `@Entity`) is built and installed with Gradle again. When unsure,
     Kotlin Go picks Gradle: slower, never wrong.

Edits are loaded through `android:appComponentFactory`, so they need Android 9 or newer; older phones get a
Gradle install on every save. Apps with their own component factory (other than AndroidX's) are not supported yet.

## `kotlingo serve`

```
PC: dev server                                   Phone: Kotlin Go app (the shell)
──────────────                                   ────────────────────────────────
watch res/ ─► aapt2 (skipped when unchanged)    Compose, AndroidX, coroutines built in
watch src/ ─► compile (Kotlin + Compose, warm)   ◄── WebSocket: building / ready / errors
          ─► dex (D8, your classes + R)
          ─► parts named by SHA-256       ──────► HTTP (gzip): download each part once, cache by hash
                                                 load code in a fresh class loader,
                                                 add resources to the screen's Resources, show it
```

### Try it

1. Build and install the shell app on your phone (once):
   ```
   gradlew :shell:installDebug
   ```
2. Start the dev server on the sample project:
   ```
   gradlew :devserver:run --args="serve examples/hello"
   ```
3. Open **Kotlin Go** on the phone and enter the address the server prints.
   The phone and PC need to be on the same Wi-Fi. Over USB, run `adb reverse tcp:8081 tcp:8081` and use `localhost:8081`.
4. Edit `examples/hello/src/com/example/hello/App.kt` and save.

Inside an app, **shake the phone** (or tap the status pill, or press the menu key with
`adb shell input keyevent 82`) for the dev menu: **Reload** starts the app over from its current build,
**Go home** returns to the address screen, **Reconnect now** skips the wait after the server went away.

### Several projects at once

Start one dev server per project, each on its own port, and open each one from the home screen:

```
gradlew :devserver:run --args="serve path/to/app-one"
gradlew :devserver:run --args="serve path/to/app-two --port 8083"
```

Every server opens as its own task in Android's Recents, named after the project, with its own
connection and state, like tabs. Switch between them with the app switcher.

### Your own project

Add a `kotlingo.json` next to your sources:

```json
{
  "name": "My App",
  "entry": "com.example.myapp.App",
  "sources": ["app/src/main/java"],
  "res": ["app/src/main/res"],
  "namespace": "com.example.myapp"
}
```

`res` and `namespace` (your Gradle `namespace`, the package of `R`) are only needed when the app uses Android resources.

`entry` is a `@Composable` function with no parameters that draws the whole app, the one your `MainActivity`
calls in `setContent { App() }`. Your code needs no Kotlin Go dependency: the release build stays plain Gradle.

### Rules of the shell (same deal as Expo Go)

- Only the libraries built into the shell can be used: see the runtime block in `shell/build.gradle.kts`.
  Adding one there gives the shell a new runtime id, and the dev server asks for the new shell to be installed.
- UI in Compose. Android resources (`R.drawable`, `R.string`, `R.font`, ...) work on Android 11 and newer.
- `viewModel()` works; each build gets its own ViewModels, which survive rotation. `SavedStateHandle` is not offered yet.
- Manifest, permission and native library changes need a real Gradle build.
- Each new build starts the app's composition fresh: state in `remember` resets when code or resources change.
- If the app crashes while drawing, the shell closes, with every open project. Its next start shows the crash,
  and sends the stack trace to the dev server terminal.

## Layout

| Module | What it is |
|---|---|
| `protocol` | Messages between PC and phone, shared by both sides (plain JVM). |
| `api` | `KotlinGoEntry`: the one interface the shell calls. The dev server generates its implementation around your entry function. |
| `shell` | The phone app: home screen, one task per dev server, download, verify, cache, load, dev menu, report errors. |
| `client` | Plain Java library `kotlingo start` puts into a project's debug build: loads edits ahead of the APK's own classes and restarts the app on new ones. |
| `devserver` | The PC side (`kotlingo start` / `kotlingo serve`): watch, compile with the embedded Kotlin compiler, dex with D8, serve. |
| `examples/hello` | A small app to try it on. |

## Roadmap

- **v0 (this)**: the whole project rebuilt on save and pushed as code and resource parts; several projects open at once.
- **v1**: incremental compilation (only changed files and their dependents); Java sources;
  routes (`@Screen`) split into per-screen bundles, compiled when first opened.
- **v2**: prefetching neighbour screens, state kept across reloads, QR pairing, several phones at once, logs streamed to the PC.
- **v3**: custom shells with extra libraries, multi-module projects, shared build cache.
