---
title: Several projects at once
description: Run more than one project, each in its own task, like tabs.
sidebar:
  order: 4
---

Start one dev server per project, each on its own port:

```sh
# terminal 1, in project A
kotlingo start
# terminal 2, in project B
kotlingo start --port 8083
```

Without `--port`, the second server takes the next free port by itself.

Both appear under **On this network**. Each project opens as its own task in Android's Recents, named after
the project, so you can switch between them like tabs.
