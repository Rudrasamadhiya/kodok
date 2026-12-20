---
title: State and ViewModels
description: What survives a save, a reload and a rotation.
sidebar:
  order: 7
---

| Event | `rememberSaveable` | `remember` | ViewModels | Files, DataStore |
|---|---|---|---|---|
| Save, into the running app | Kept | Kept | Kept | Kept |
| Save that starts the app again | Kept | Reset | Reset | Kept |
| Reload from the dev menu | Reset | Reset | Reset | Kept |
| Rotation | Kept | Reset | Kept | Kept |

This is the Kodok app. A [development build](/kodok/build/development/) restarts on each save, so there only
files and DataStore are kept. All of this needs a Kodok app and CLI newer than 1.1.0.

## A save goes into the running app

Your objects stay as they are and their methods get the new code: ViewModels, `remember` values, an open dialog
and the screen you are on are all still there. The terminal says `into the running app`.

- You can change method bodies and composables, and add or remove methods, classes, composables and properties. A new
  property of an object that already exists starts with its first value.
- Code that is running finishes in its old version: a coroutine that is waiting, for example.
- A top-level or `object` value keeps what it has when you only edit its first value. **Reload** gives it the new one.

Some edits start the app again, and the terminal says why: a class that extends or implements something else, other
enum entries, a property the old objects can't have a value for, and changed resources or libraries. Opening the project
on a second phone does too. If the app crashes within seconds of an edit, Kodok starts it again by itself.

To start the app again on every save, run `kodok start --full-reload`.

## When the app starts again

- `rememberSaveable` state includes what Compose and Navigation keep with it: scroll positions and the open screen.
- A value the changed code can't read (you added a field to its class, for example) starts fresh; the others are kept.
  If your app crashes within seconds of taking over old state, Kodok starts it once more with fresh state. If it crashes
  later than that, press **Reload**.
- Compose finds state by its place in the code. Moving a field into another layout or an `if` resets it, and a new field
  put where another was can start with that one's value. **Reload** clears both.
- State inside a dialog resets on a save. Whether the dialog is open is kept.
- `viewModel()` works, and `by viewModels()` in your activity is turned into `viewModel()`.
- `SavedStateHandle` is not offered yet.
- Each project's files and DataStore live in Kodok's storage on the phone, kept between sessions.
