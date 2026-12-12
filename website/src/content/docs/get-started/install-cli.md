---
title: Install the CLI
description: Install the kotlingo command on Windows, macOS or Linux.
sidebar:
  order: 3
---

The `kotlingo` command runs on your computer. It needs:

- **JDK 17 or newer.** Android Studio's bundled JDK works; `java -version` should print 17 or higher.
- **The Android SDK.** Kotlin Go finds it from `ANDROID_HOME`, `ANDROID_SDK_ROOT`, or `sdk.dir` in your
  project's `local.properties` (Android Studio writes that file).

## From a release

1. Download `kotlingo-<version>.zip` from [Download](/kotlin-go/download/).
2. Unzip it, for example to `C:\Tools\kotlingo` or `~/tools/kotlingo`.
3. Put its `bin` folder on your PATH:

   **Windows (PowerShell):**
   ```powershell
   [Environment]::SetEnvironmentVariable("Path", $env:Path + ";C:\Tools\kotlingo\bin", "User")
   ```
   **macOS / Linux** (add to `~/.zshrc` or `~/.bashrc`):
   ```sh
   export PATH="$HOME/tools/kotlingo/bin:$PATH"
   ```
4. Open a new terminal and run `kotlingo`. It prints its usage.

## From source

```sh
git clone https://github.com/Rudrasamadhiya/kotlin-go.git
cd kotlin-go
./gradlew :devserver:installDist
```

The command is then in `devserver/build/install/kotlingo/bin`. Put that folder on your PATH.

## Update

Download the new zip and replace the folder. Use the CLI version that matches your Kotlin Go app
([versions](/kotlin-go/download/cli-versions/)).
