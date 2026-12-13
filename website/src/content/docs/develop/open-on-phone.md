---
title: Open on your phone
description: Every way to open your project in Kotlin Go — network list, QR code, links, USB.
sidebar:
  order: 2
---

The phone and the computer must be on the **same Wi-Fi**.

## On this network

Kotlin Go's **Projects** tab lists every dev server it finds on your Wi-Fi, with the project's name, its
app icon, and whether it is building or ready. Tap one to open it. Nothing to type.

When a dev server starts while Kotlin Go is open, it comes to you: a glass card drops from the top, like
AirDrop's, with the project's icon, its name and whether it is ready. Tap **Open**, or **Not now** to leave it
in the list. Each dev server is offered once.

Projects without an icon get a rocket from Kotlin Go's [icon series](/kotlin-go/more/brand/).

## Scan the QR code

`kotlingo start` prints a QR code in the terminal. Tap **Scan QR code** in Kotlin Go, or point the phone's
camera app at it: the code is a `kotlingo://` link, which opens Kotlin Go.

## Enter a link

Tap **Enter link** and type the address the terminal printed, like `kotlingo://192.168.1.20:8081`
(`192.168.1.20:8081` works too).

Your computer may print several links, one per network adapter. Use the one on the same network as the
phone, usually your Wi-Fi adapter (listed first).

## Recently opened

Projects you opened before are listed under **Recently opened**, also in **Profile → Your projects**.
They are stored on the phone only.

## Over USB (optional)

Without a shared Wi-Fi, you can connect over a USB cable. This needs USB debugging, so it is off by
default: turn on **Profile → Settings → USB connections**, plug in the phone, and run:

```sh
adb reverse tcp:8081 tcp:8081
```

Then open `kotlingo://localhost:8081`.

## It does not show up

- Check both devices are on the same Wi-Fi, not a guest network that isolates devices.
- Allow Java through your computer's firewall when Windows asks (private networks).
- Try the link or the QR code: some routers block discovery but allow connections.
- See [Troubleshooting](/kotlin-go/develop/troubleshooting/).
