---
title: Preview builds
description: A release APK to install on any phone and share with testers over Wi-Fi.
sidebar:
  order: 3
---

```sh
kotlingo build preview
```

Runs your `assembleRelease` and writes `.kotlingo/dist/<applicationId>-preview.apk`. Then it shares the APK
on your Wi-Fi: it prints a link and a QR code, and anyone on the same network can open it on their phone
and install. Press <kbd>Ctrl</kbd>+<kbd>C</kbd> to stop sharing. Skip sharing with `--no-share`. It is shared from port 8101 up, so `kotlingo start` keeps 8081
while you share.

## Signing

If your release build type has a signing config, it is used. If not, the preview APK is signed with the
debug key so it still installs, and the terminal says so. A debug-signed APK cannot update one signed with
your release key: uninstall first.
