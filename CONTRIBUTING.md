# Contributing to Kotlin Go

Thanks for helping. Bug reports, docs fixes, new SDK libraries and code are all welcome. This page says
how to get a change merged without surprises.

## Before you start

- **Small fixes** (typos, docs, an obvious bug): open a pull request straight away.
- **Anything bigger** (a new feature, a new library in the shell, a protocol change): open an issue first
  and wait for a maintainer to agree on the approach. A change nobody asked for may be declined, however
  good it is, because the shell and the protocol have to stay small and stable.
- Look for issues labelled **good first issue** if you want somewhere to begin.
- Security problems never go in a public issue: see [SECURITY.md](SECURITY.md).

## Set up

You need JDK 17+, the Android SDK, an Android phone or emulator (Android 8.1, API 27, or newer) and,
for the docs site, Node 22.

```
git clone https://github.com/Rudrasamadhiya/kotlin-go.git
cd kotlin-go
gradlew :shell:installDebug          # the Kotlin Go app, on a connected phone
gradlew :devserver:installDist       # the kotlingo command
gradlew :devserver:run --args="start examples/hello"
```

The docs site lives in `website/`:

```
cd website
npm ci
npm run dev                          # http://localhost:4321/kotlin-go/
```

## What goes where

| Folder | What it is |
|---|---|
| `protocol` | Messages between PC and phone, shared by both sides. |
| `api` | `KotlinGoEntry`, the one interface the shell calls. |
| `shell` | The phone app. |
| `devserver` | The PC side, `kotlingo`. |
| `client`, `devclient` | The development client for apps that need a real build. |
| `installer` | The Windows and macOS installers and the one-line install scripts; built by `.github/workflows/release.yml`. |
| `website` | The docs site. SDK and release pages are generated from `website/src/data/`. |
| `brand` | Icons and the script that makes them. |

## Rules for changes

1. **One change per pull request.** Don't mix a fix with a refactor or a reformat.
2. **Tests pass.** Run `gradlew test` before you push. Add a test for any bug you fix in `protocol`,
   `devserver` or `shell`.
3. **Try it on a phone.** For anything the user sees, run it on a real device or emulator and say in the pull
   request what you tried.
4. **Keep the protocol compatible.** A change to `protocol` must keep working with the previous released
   shell, or come with a new SDK version and a note in the changelog.
5. **Libraries in the shell are a big decision.** Adding or upgrading one changes the shell's runtime and
   every user's SDK. Open an issue first, and update `website/src/data/sdk/` in the same pull request.
6. **No dead code.** Remove what you replace; don't leave commented-out code or unused files behind.
7. **Write plainly.** User-facing text and docs use short sentences and everyday words.
8. **Docs with the change.** If you change how something works, update the page under
   `website/src/content/docs/` in the same pull request.

## Code style

- Kotlin: the official Kotlin style (`kotlin.code.style=official`), four-space indent, no wildcard imports.
- Name things for what they do. Comments say *why*, not *what*.
- Compose UI follows Material 3 and works in light and dark.

## Commits and pull requests

- Write the commit subject in the imperative, under 72 characters: `Fix reconnect after the server restarts`.
- Fill in the pull request template. Link the issue it closes (`Closes #12`).
- Keep your branch up to date with `main`; a maintainer squash-merges it once it is approved and the checks pass.
- `main` is protected: every change goes through a pull request and needs a maintainer's approval.
- Releases are made by maintainers, as described in [RELEASING.md](RELEASING.md).

## License

Kotlin Go is under the [Apache License 2.0](LICENSE). By sending a contribution you agree that it is
licensed under the same terms (section 5 of the license), and that you have the right to submit it.

## Conduct

Everyone taking part follows the [Code of Conduct](CODE_OF_CONDUCT.md).
