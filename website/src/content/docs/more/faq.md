---
title: FAQ
description: Common questions about Kodok.
sidebar:
  order: 3
---

## Is Kodok on Google Play?

Not yet. Kodok downloads and runs code from your computer, which Google Play's policies restrict for
store apps. It is distributed as an APK on [GitHub Releases](https://github.com/Rudrasamadhiya/kodok/releases).
Your **own** apps, built with `kodok build production`, go to Google Play as usual.

## Does it work with XML layouts?

Kodok shows what your launcher activity's `setContent { }` shows, so Compose. Views inside Compose
(`AndroidView`) work.

## Do I need USB or wireless debugging?

No. Kodok works over your Wi-Fi without developer options. USB is optional.

## Is my code sent anywhere else?

No. Code goes from your computer to your phone on your own network. There is no cloud and no account.

## iOS?

Kodok runs Android apps.

## How do I report a bug?

Open an issue on [GitHub](https://github.com/Rudrasamadhiya/kodok/issues) with the terminal output.
