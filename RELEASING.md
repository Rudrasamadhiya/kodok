# Releasing Kotlin Go

A release ships the Kotlin Go app (`kotlin-go-<version>.apk`) and the `kotlingo` CLI for every computer,
with one version number. `.github/workflows/release.yml` builds everything from a `v<version>` tag into a
**draft** release; a maintainer checks the draft against [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) and
publishes it.

## The release key (once)

Every APK is signed with the same release key, so a new version installs over the old one and keeps the
user's projects and settings. Losing the key means users must uninstall to update, so keep the keystore
file and both passwords in a password manager, with a backup.

1. Make the keystore on your own computer (keytool asks for the passwords; type them yourself):
   ```sh
   keytool -genkeypair -v -keystore kotlin-go-release.jks -alias kotlin-go -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Add four repository secrets (Settings → Secrets and variables → Actions):

   | Secret | Value |
   |---|---|
   | `RELEASE_KEYSTORE_BASE64` | The keystore, base64-encoded: `base64 -w0 kotlin-go-release.jks` (macOS: `base64 -i kotlin-go-release.jks`; Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("kotlin-go-release.jks"))`) |
   | `RELEASE_KEYSTORE_PASSWORD` | The keystore password |
   | `RELEASE_KEY_ALIAS` | `kotlin-go` |
   | `RELEASE_KEY_PASSWORD` | The key password |

On Windows, `scripts\set-release-secrets.ps1` does both steps: it asks for the password once, makes the
keystore in your home folder if there is none and sets the four secrets with `gh`.

The release build of `shell` is unsigned; the workflow signs it with `apksigner`. A tag build fails
rather than ship an unsigned app when these secrets are missing.

## Making a release

1. Set the version in `gradle/libs.versions.toml` (`kotlingo = "x.y.z"`) and add the release, with its
   notes, to `website/src/data/releases.json` (`"published": false`). Merge that through a pull request.
2. Tag the merge commit and push the tag:
   ```sh
   git tag v<version>
   git push origin v<version>
   ```
3. The **Release** workflow checks the tag matches the version, then builds:
   - the signed APK,
   - `kotlingo` with its own Java for Windows x64, macOS arm64 and x64, Linux x64 and arm64,
   - the Windows installer (Inno Setup) and macOS installers (pkg),
   - `install.sh`, `install.ps1` and `SHA256SUMS.txt`,

   and makes a draft release with the notes from `releases.json`.
4. Go through [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) on the draft, then publish it.
5. Set `"published": true` for the release in `website/src/data/releases.json` and merge it. The website
   then links the new downloads, and the Get page shows the APK's QR code.

Pull requests that change the installers or the release workflow run the same builds as a dry run, without
a release, so installer problems show up before a tag.

## Installers are not code-signed yet

The Windows installer is not Authenticode-signed and the macOS packages are not notarized, so Windows
SmartScreen and macOS Gatekeeper warn on first open (macOS: right-click the package → Open). The one-line
installs are not affected. Signing them needs paid certificates (a Windows code-signing certificate, an
Apple Developer ID); when there are some, add the signing steps to the `cli` job.
