---
title: State and ViewModels
description: What survives a save, a reload and a rotation.
sidebar:
  order: 7
---

| Event | `remember` state | ViewModels | Files, DataStore |
|---|---|---|---|
| Save (new build) | Reset | Reset | Kept |
| Reload from the dev menu | Reset | Reset | Kept |
| Rotation | Kept (`rememberSaveable`) | Kept | Kept |

- `viewModel()` works, and `by viewModels()` in your activity is turned into `viewModel()`.
- Each new build starts your app's composition fresh, on the new code. Keeping state across saves is planned.
- `SavedStateHandle` is not offered yet.
- Each project's files and DataStore live in Kotlin Go's storage on the phone, kept between sessions.
