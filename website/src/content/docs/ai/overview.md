---
title: AI agents
description: Let Claude Code, Cursor and other AI agents see and drive your app on the phone through MCP.
sidebar:
  order: 1
---

`kotlingo mcp` is an [MCP](https://modelcontextprotocol.io) server. An AI coding agent that edits your
project can also **look at the running app and use it**: read the screen, tap, type, scroll, wait for
results, take screenshots and read logs. It tests its own changes on your real phone.

## Text first

The agent reads the screen as **text**: one line per element with a ref, its role, text, test tag and state.

```
Jetchat · build 2bc53383
[e161] input (Text input) (scrollable) @529,1982
[e167] button "Show Emoji selector" (clickable) @126,2180
[e144] button "Search" (clickable) @871,163
```

That is far cheaper than screenshots and exact: the agent taps `e144` rather than guessing pixels.
Screenshots are there when it needs to see layout or images.

The phone needs nothing extra: no USB debugging, no accessibility service. The Kotlin Go app reads your
app's Compose semantics directly.

## How it connects

```
AI agent ─stdio─► kotlingo mcp ─HTTP─► kotlingo start ─WebSocket─► Kotlin Go app ─► your app
```

`kotlingo mcp` finds the dev server serving the folder it runs in (ports 8081–8100), and that dev server
passes each command to the phone that opened the project.

Next: [Set up your agent](/kotlin-go/ai/setup/), then the [tools reference](/kotlin-go/ai/tools/).
