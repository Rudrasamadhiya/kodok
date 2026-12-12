# Kotlin Go

Run your Android Compose app on your phone from your PC, and see each saved change there, the way
Expo Go runs a React Native app. The Kotlin Go app on the phone (the shell) downloads your compiled code
and resources from the dev server and runs them. Nothing is installed per project, and no USB or wireless
debugging is needed: the phone and PC only have to be on the same Wi-Fi.

**Docs:** https://rudrasamadhiya.github.io/kotlin-go/ · **Latest:** 0.2.0 (SDK 1) ·
[Get Kotlin Go](https://rudrasamadhiya.github.io/kotlin-go/go/)

## What's in 0.2.0

- `kotlingo start` runs any Gradle Compose app in the Kotlin Go app over Wi-Fi; only changed files are compiled.
- **Projects home screen**: dev servers on your Wi-Fi appear by themselves, with their own app icons.
- **QR pairing**: scan the code `kotlingo start` prints, from the app or the phone's camera. Every dev
  server also has a `kotlingo://` link.
- **Build profiles**: `kotlingo build development | preview | production` (below).
- **Development builds**: your own app plus Kotlin Go's dev client, updated live by `kotlingo start --dev-client`.
- **`kotlingo mcp`**: an MCP server so AI agents can read and drive the app on the phone (below).
- **One-step install**: installers for Windows, macOS and Linux with their own Java; `kotlingo setup`
  installs the Android SDK parts it needs.
- **Fast restarts**: Gradle is skipped while build files are unchanged, and compiled code is kept.
- **SDK 1**: Kotlin 2.5.0, Compose BOM 2026.12.00, Material 3, Navigation, Lifecycle, CameraX, Coil,
  DataStore, Media3, ZXing and more built in.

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

## Install

Everything is on **[Get Kotlin Go](https://rudrasamadhiya.github.io/kotlin-go/go/)**:

1. **The app**: download `kotlin-go-<version>.apk` on the phone (or scan the QR code on that page) and open it.
2. **The CLI**: run the installer for your computer. It brings its own Java and adds `kotlingo` to your PATH;
   there is no JDK, Android Studio, `PATH` or `ANDROID_HOME` to set up.

   | Computer | Installer |
   |---|---|
   | Windows | `kotlingo-<version>-windows-x64-setup.exe` (per user, no admin rights) |
   | macOS | `kotlingo-<version>-macos-arm64.pkg` (Apple silicon) or `-macos-x64.pkg` (Intel) |
   | Linux | `kotlingo-<version>-linux-x64.tar.gz` (or `-linux-arm64`) |

   Every file of the newest version: **[latest release](https://github.com/Rudrasamadhiya/kotlin-go/releases/latest)**
   · direct links on the **[Download](https://rudrasamadhiya.github.io/kotlin-go/download/)** page.

   Or from a terminal, in one line:
   ```powershell
   irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 | iex        # Windows PowerShell
   ```
   ```bat
   powershell -c "irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 | iex"
   ```
   ```sh
   curl -fsSL https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.sh | sh   # macOS, Linux
   ```
   The second is for Command Prompt. Linux means any glibc distribution: Ubuntu, Debian, Kali, Mint,
   Fedora, RHEL, Arch, openSUSE and others (not Alpine).
3. **The Android SDK**: nothing to do if Android Studio is installed. Otherwise the first `kotlingo start`
   runs `kotlingo setup`, which shows Google's SDK terms and, once you type `y`, installs only the parts
   Kotlin Go needs into `~/.kotlingo/android-sdk`.

## Try it

1. In your Android project's folder:
   ```
   kotlingo start
   ```
2. Open **Kotlin Go** on the phone: tap your project under **On this network**, or scan the QR code the
   server prints. Without Wi-Fi, plug in USB, run `adb reverse tcp:8081 tcp:8081` and use `localhost:8081`.
3. Edit a Kotlin file or a resource and save. The terminal shows one live line while it builds, then
   `Built in 1.2 s · 1 file: MainScreen.kt`.

The first start asks the project's Gradle what it is made of, which takes as long as a Gradle sync. After
that, while no build file changes, `kotlingo start` skips Gradle and reuses the compiled code: on one app
the start went from 86 s to 9 s, and a restart with no code changes builds in 0.2 s. `--refresh` asks Gradle
again. When a build fails, the terminal shows the first 5 errors grouped by cause, each with a hint, and the
full list is in `.kotlingo/last-build.log`.

### From source

```
gradlew :shell:installDebug          # the app, on a phone plugged in over USB
gradlew :devserver:installDist       # the CLI, in devserver/build/install/kotlingo/bin
```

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

## Build profiles

`kotlingo build` makes an installable app with your project's own Gradle build, into `.kotlingo/dist/`:

| Profile | Output | For |
|---|---|---|
| `kotlingo build development` | Debug APK with the dev client | Apps that need native code, Hilt or Firebase; live updates with `kotlingo start --dev-client`. |
| `kotlingo build preview` | Release APK, shared on your Wi-Fi with a QR code | Testing the real app, sharing it with testers. |
| `kotlingo build production` | Release AAB | Uploading to Google Play. |

Your build files are not changed: Kotlin Go adds what it needs through a Gradle init script for that one build.

## AI agents (MCP)

`kotlingo mcp` is an [MCP](https://modelcontextprotocol.io) server on stdio. An agent such as Claude Code or
Cursor can read the running app's screen as text (one line per element, with a ref), tap, type, scroll,
wait, take screenshots and read logs, so it can check its own changes on your phone:

```
AI agent ─stdio─► kotlingo mcp ─HTTP─► kotlingo start ─WebSocket─► Kotlin Go app ─► your app
```

The phone needs nothing extra: no USB debugging, no accessibility service.
See [AI agents](https://rudrasamadhiya.github.io/kotlin-go/ai/overview/).

## Layout

| Module | What it is |
|---|---|
| `protocol` | Messages between PC and phone, shared by both sides (plain JVM). |
| `api` | `KotlinGoEntry`: the one interface the shell calls. The dev server generates its implementation around your entry function. |
| `shell` | The phone app: home screen, one task per dev server, download, verify, cache, load, dev menu, report errors. |
| `client` | Connecting to a dev server, shared by the shell and the dev client. |
| `devclient` | The dev client built into development builds of your own app. |
| `devserver` | The PC side (`kotlingo start`, `build`, `mcp`): read the project with Gradle, watch, compile with the embedded Kotlin compiler, dex with D8, serve. |
| `installer` | Windows (Inno Setup) and macOS (pkg) installers, and the `install.sh` / `install.ps1` one-line installs. |
| `website` | The docs site. |
| `examples/hello` | A small app to try it on. |

## Roadmap

- **Done in 0.2.0**: Gradle projects as they are; only changed files compiled; libraries the shell lacks sent to
  the phone; QR pairing and network discovery; build profiles and development builds; MCP for AI agents;
  installers with their own Java and `kotlingo setup`; fast restarts.
- **Next**: Java sources; per-class DEX so an edit converts only its own classes; rereading the project
  while running when a build file changes; state kept across reloads; logs streamed to the PC.

## Contributing

Issues and pull requests are welcome: read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md) first. Report security problems as described in [SECURITY.md](SECURITY.md).

## License

[Apache License 2.0](LICENSE).
