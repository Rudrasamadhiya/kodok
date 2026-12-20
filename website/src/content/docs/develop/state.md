---
title: State and ViewModels
description: What survives a save, a reload and a rotation.
sidebar:
  order: 7
---

| Event | `rememberSaveable` | `remember` | ViewModels | Files, DataStore |
|---|---|---|---|---|
| Save (new build) | Kept | Reset | Reset | Kept |
| Reload from the dev menu | Reset | Reset | Reset | Kept |
| Rotation | Kept | Reset | Kept | Kept |

This is the Kodok app. A [development build](/kodok/build/development/) restarts on each save, so there only
files and DataStore are kept. Keeping `rememberSaveable` state on a save needs a Kodok version newer than 1.1.0.

- `rememberSaveable` state includes what Compose and Navigation keep with it: scroll positions and the open screen.
- If the changed code can't use the old state (you changed a saved value's type, for example), that part starts fresh.
  If your app crashes within seconds of taking it over, Kodok starts it once more with fresh state.
- `viewModel()` works, and `by viewModels()` in your activity is turned into `viewModel()`.
- `SavedStateHandle` is not offered yet.
- Each project's files and DataStore live in Kodok's storage on the phone, kept between sessions.
