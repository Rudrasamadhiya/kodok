---
title: Set up your agent
description: Add the kotlingo MCP server to Claude Code, Cursor, VS Code and others.
sidebar:
  order: 2
---

Run `kotlingo start` in your project first and open the project on the phone. Then add the MCP server
to your agent, **started in the project folder**.

## Claude Code

```sh
claude mcp add kotlingo -- kotlingo mcp
```

## Cursor

`.cursor/mcp.json` in your project:

```json
{
  "mcpServers": {
    "kotlingo": { "command": "kotlingo", "args": ["mcp"] }
  }
}
```

## VS Code

`.vscode/mcp.json`:

```json
{
  "servers": {
    "kotlingo": { "type": "stdio", "command": "kotlingo", "args": ["mcp"] }
  }
}
```

## Any other MCP client

Command `kotlingo`, arguments `mcp`, transport stdio, working directory your project. If you run the dev
server on a fixed port, pass it: `kotlingo mcp --port 8083`.

## Check

Ask the agent to call `app_status`. It answers with the project, the phone and the build.
