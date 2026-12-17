---
title: Set up your agent
description: Add the kodok MCP server to Claude Code, Cursor, VS Code and others.
sidebar:
  order: 2
---

Run `kodok start` in your project first and open the project on the phone. Then add the MCP server
to your agent, **started in the project folder**.

## Claude Code

```sh
claude mcp add kodok -- kodok mcp
```

## Cursor

`.cursor/mcp.json` in your project:

```json
{
  "mcpServers": {
    "kodok": { "command": "kodok", "args": ["mcp"] }
  }
}
```

## VS Code

`.vscode/mcp.json`:

```json
{
  "servers": {
    "kodok": { "type": "stdio", "command": "kodok", "args": ["mcp"] }
  }
}
```

## Any other MCP client

Command `kodok`, arguments `mcp`, transport stdio, working directory your project. If you run the dev
server on a fixed port, pass it: `kodok mcp --port 8083`.

## Check

Ask the agent to call `app_status`. It answers with the project, the phone and the build.
