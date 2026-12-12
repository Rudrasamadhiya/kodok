# Release checklist

Go through this before publishing a release and before telling anyone about it. Every box is checked by
looking at the real thing (the draft release, the live site, a phone), not by reading code. Delete this file
once the release process is routine; [RELEASING.md](RELEASING.md) explains each step.

Version: `______`  Date: `______`

## 1. Before tagging

- [ ] `gradle/libs.versions.toml` has the new `kotlingo` version.
- [ ] `website/src/data/releases.json` has the release, its notes, and `"published": false`.
- [ ] README "What's in" and the roadmap match the release.
- [ ] CI is green on `main` (**Test and build**).
- [ ] The release key secrets are set (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
      `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`).

## 2. The draft release

The **Release** workflow ran for the tag and all its jobs are green. The draft has every file:

- [ ] `kotlin-go-<version>.apk`
- [ ] `kotlingo-<version>-windows-x64-setup.exe` and `kotlingo-<version>-windows-x64.zip`
- [ ] `kotlingo-<version>-macos-arm64.pkg` and `kotlingo-<version>-macos-arm64.tar.gz`
- [ ] `kotlingo-<version>-macos-x64.pkg` and `kotlingo-<version>-macos-x64.tar.gz`
- [ ] `kotlingo-<version>-linux-x64.tar.gz` and `kotlingo-<version>-linux-arm64.tar.gz`
- [ ] `install.sh`, `install.ps1`
- [ ] `SHA256SUMS.txt`, listing every file above
- [ ] The notes read well and name nothing private.

## 3. The app

- [ ] The APK is signed with the release key: `apksigner verify --print-certs kotlin-go-<version>.apk`
      shows the same certificate as the last release.
- [ ] It installs on a phone (Android 8.1 or newer) over an older Kotlin Go, keeping its projects.
- [ ] Its Profile screen shows the new version.

## 4. The CLI, on a computer that never had Kotlin Go

Best on a fresh user account or virtual machine, with no Java, no Android Studio, no `ANDROID_HOME`.

- [ ] **Windows:** the setup `.exe` installs; a new terminal finds `kotlingo`; Uninstall removes it and its PATH entry.
- [ ] **macOS:** the `.pkg` for the Mac's processor installs; `kotlingo` runs in a new terminal.
- [ ] **Linux or macOS:** `curl -fsSL …/install.sh | sh` installs and `kotlingo` runs.
- [ ] **Windows:** `irm …/install.ps1 | iex` installs and `kotlingo` runs.
- [ ] `kotlingo start` in a Compose project with no SDK on the computer shows the Android SDK terms,
      installs after typing `y`, and serves the app. (You accept the terms yourself.)
- [ ] The phone opens the project from **On this network** and from the QR code, and a saved edit shows up.
- [ ] A second `kotlingo start` in the same project says "build files unchanged, Gradle not needed".

## 5. Publish

- [ ] Publish the draft release. "Latest" now points at it.
- [ ] Set `"published": true` in `releases.json`, merge, and wait for the **Website** workflow.
- [ ] On https://rudrasamadhiya.github.io/kotlin-go/go/ every download button and the APK link work, and
      scanning the QR code with a phone downloads the APK.
- [ ] The Download, app versions and CLI versions pages list the release with working links.
- [ ] The one-line installs now fetch this version without `KOTLINGO_VERSION`.
