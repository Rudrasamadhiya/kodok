---
title: Open on your phone
description: Every way to open your project in Kodok — network list, QR code, links, USB.
sidebar:
  order: 2
---

The phone and the computer must be on the **same Wi-Fi**.

## On this network

Kodok's **Projects** tab lists every dev server it finds on your Wi-Fi, with the project's name, its
app icon, and whether it is building or ready. Tap one to open it. Nothing to type.

When a dev server starts while Kodok is open, you see it arrive: a drop lands at the camera and a wave
of colour runs across the screen, then the project is in the list.

Projects without an icon get a rocket from Kodok's [icon series](/kodok/more/brand/).

## Scan the QR code

`kodok start` prints a QR code in the terminal. Tap **Scan QR code** in Kodok, or point the phone's
camera app at it: the code is a `kodok://` link, which opens Kodok.

## Enter a link

Tap **Enter link** and type the address the terminal printed, like `kodok://192.168.1.20:8081`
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

Then open `kodok://localhost:8081`.

## It does not show up

- Check both devices are on the same Wi-Fi, not a guest network that isolates devices.
- Allow Java through your computer's firewall when Windows asks (private networks).
- Try the link or the QR code: some routers block discovery but allow connections.
- See [Troubleshooting](/kodok/develop/troubleshooting/).
