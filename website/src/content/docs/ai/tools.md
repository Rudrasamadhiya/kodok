---
title: Tools reference
description: Every tool of the kotlingo MCP server, with its parameters.
sidebar:
  order: 3
---

Tools that act on an element take a **target**, one of:

| Parameter | Meaning |
|---|---|
| `ref` | Element ref from the latest `app_snapshot`, like `e12`. Most reliable. |
| `tag` | The element's Compose `Modifier.testTag`. |
| `label` | Visible text or content description. |

Actions return the new snapshot, so the agent rarely needs to ask again.

## app_status

Which project, phone and build are connected; build errors if the last build failed. No parameters.

## app_snapshot

Outline of what the app shows: one line per element with its ref, role, text, tag and state. No parameters.

## app_tap

Tap, or long-press, an element; runs its click handler.

| Parameter | Type | |
|---|---|---|
| target | ref / tag / label | The element |
| `long` | boolean | Long-press instead |

## app_type

Put text into an input. Replaces its text unless `append`.

| Parameter | Type | |
|---|---|---|
| target | ref / tag / label | The input (default: the focused one) |
| `text` | string | Required. The text |
| `append` | boolean | Keep the current text |
| `submit` | boolean | Then run the keyboard action (Done, Search, Send) |

## app_scroll

Scroll a list or page; without a target, the largest scrollable area.

| Parameter | Type | |
|---|---|---|
| `direction` | `down` `up` `left` `right` `top` `bottom` | Required. Where to reveal content |
| target | ref / tag / label | The list |

## app_wait

Wait until text appears (or disappears), for loading and network results.

| Parameter | Type | |
|---|---|---|
| `text` | string | Required. Case-insensitive, contains |
| `gone` | boolean | Wait for it to disappear |
| `timeout` | integer | Milliseconds, default 10000 |

## app_screenshot

A JPEG of the app's screen.

| Parameter | Type | |
|---|---|---|
| `maxSide` | integer | Longest side in pixels, default 1280 |
| `saveTo` | string | Also save the file here |

## app_logs

Your app's log lines: `println`, `Log.*`, exceptions.

| Parameter | Type | |
|---|---|---|
| `since` | string | The time the previous call returned: only newer lines |
| `lines` | integer | At most this many, default 200 |
| `errorsOnly` | boolean | Only warnings and errors |

## app_back

Press back: closes a dialog or goes to the previous screen.

## app_reload

Start the app over from its current build, with fresh state.

:::note
Development builds do not answer these tools yet; open the project in the Kotlin Go app for agent work.
:::
