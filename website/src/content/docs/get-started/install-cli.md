---
title: Install the CLI
description: Install the kotlingo command on Windows, macOS or Linux. No Java, Android Studio or PATH setup needed.
sidebar:
  order: 3
---

The `kotlingo` command runs on your computer. Every download brings its own Java, and the first time you
run it `kotlingo` sets up the Android SDK parts it needs. You don't need to install Java or Android Studio,
or set `PATH`, `JAVA_HOME` or `ANDROID_HOME` yourself.

## Installer

Get the installer for your computer from **[Get Kotlin Go](/kotlin-go/go/)**, or from
[Download](/kotlin-go/download/):

| Computer | File | What it does |
|---|---|---|
| Windows | `kotlingo-<version>-windows-x64-setup.exe` | Installs for your user only (no administrator rights) and adds `kotlingo` to your PATH. |
| Mac with Apple silicon | `kotlingo-<version>-macos-arm64.pkg` | Installs into `/usr/local/lib/kotlingo` and links `/usr/local/bin/kotlingo`. |
| Intel Mac | `kotlingo-<version>-macos-x64.pkg` | The same, for Intel processors. |
| Linux | `kotlingo-<version>-linux-x64.tar.gz` | Unpack anywhere; the command is `bin/kotlingo`. Or use the one-line install below. |

Then open a **new** terminal and run `kotlingo`. It prints its usage.

## One-line install

If you prefer a terminal, these install the latest release and check its SHA-256 checksum. No
administrator rights or `sudo` are needed.

**Windows, PowerShell** (installs into `%LOCALAPPDATA%\Programs\kotlingo` and adds its `bin` to your PATH):
```powershell
irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 | iex
```

**Windows, Command Prompt** (the same installer, run through PowerShell):
```bat
powershell -c "irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 | iex"
```

**macOS and Linux** (installs into `~/.kotlingo/cli`, links `~/.local/bin/kotlingo` and adds that to
your shell's profile: `~/.zshrc`, `~/.bashrc` or `~/.profile`):
```sh
curl -fsSL https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.sh | sh
```

### Options

| Variable | Effect |
|---|---|
| `KOTLINGO_VERSION` | Installs that version instead of the latest, such as `0.2.0`. |
| `KOTLINGO_NO_MODIFY_PATH` | Leaves your PATH and shell profile alone. |

```sh
curl -fsSL https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.sh | KOTLINGO_VERSION=0.2.0 sh
```
```powershell
$env:KOTLINGO_VERSION = '0.2.0'; irm https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download/install.ps1 | iex
```

### Where it runs

Every release is installed this way on each of these before it is published:

| System | Tested on |
|---|---|
| Windows 10 and 11, x64 | Windows PowerShell 5.1, PowerShell 7, Command Prompt |
| macOS | Apple silicon and Intel, in Terminal |
| Debian family, x64 | Ubuntu 22.04 and 24.04, Debian, Kali, Linux Mint |
| Red Hat family, x64 | Fedora, Rocky Linux 9, Amazon Linux 2023 |
| Arch family, x64 | Arch Linux, Manjaro |
| SUSE, x64 | openSUSE Tumbleweed and Leap |
| Linux on ARM 64-bit | Ubuntu 24.04, Debian, Fedora |

Linux needs the GNU C library (glibc), which all of these have; Alpine and other musl-based systems are
not supported, and the installer says so. Minimal images may lack `curl` or `tar`: install them with
your package manager first.

In Windows Terminal, kitty, Ghostty, WezTerm, iTerm2, macOS Terminal, GNOME Terminal and VS Code the
installer shows an animated card with a progress bar. Elsewhere, and when its output goes to a file or
a log, it prints plain lines. Set `NO_COLOR=1` for plain lines too.

## The Android SDK

`kotlingo start` and `kotlingo build` need a few Android SDK parts (a platform, build tools and platform
tools). Kotlin Go uses the SDK you already have, found in this order:

1. `sdk.dir` in the project's `local.properties` (Android Studio writes it),
2. `ANDROID_HOME` or `ANDROID_SDK_ROOT`,
3. Android Studio's usual folder (`%LOCALAPPDATA%\Android\Sdk`, `~/Library/Android/sdk`, `~/Android/Sdk`),
4. `~/.kotlingo/android-sdk`.

With no SDK, or one that lacks a part, the first `kotlingo start` runs **`kotlingo setup`**: it shows
Google's Android SDK terms and installs only after you type `y`. With no SDK it installs into
`~/.kotlingo/android-sdk` (about 300 MB, once). You can run `kotlingo setup` yourself at any time.

## From source

```sh
git clone https://github.com/Rudrasamadhiya/kotlin-go.git
cd kotlin-go
./gradlew :devserver:installDist
```

The command is then in `devserver/build/install/kotlingo/bin`; it uses the JDK you built it with. Add
`-Pkotlingo.bundleJava=true` to bundle a Java runtime the way releases do.

## Update

Run the new installer, or the one-line install again; it replaces the old version. Use the CLI version that
matches your Kotlin Go app ([versions](/kotlin-go/download/cli-versions/)).

## Uninstall

- **Windows:** Settings → Apps → Installed apps → **kotlingo** → Uninstall (it also removes the PATH entry).
  After a one-line install, delete `%LOCALAPPDATA%\Programs\kotlingo` and its PATH entry.
- **macOS (installer):** `sudo rm -rf /usr/local/lib/kotlingo /usr/local/bin/kotlingo`
- **One-line install on macOS or Linux:** `rm -rf ~/.kotlingo/cli ~/.local/bin/kotlingo`

`~/.kotlingo` also holds the Android SDK Kotlin Go installed, if it did; delete it to remove that too.
