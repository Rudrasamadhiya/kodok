---
title: FAQ
description: Common questions about Kotlin Go.
sidebar:
  order: 3
---

## Is Kotlin Go on Google Play?

Not yet. Kotlin Go downloads and runs code from your computer, which Google Play's policies restrict for
store apps. It is distributed as an APK on [GitHub Releases](https://github.com/Rudrasamadhiya/kotlin-go/releases).
Your **own** apps, built with `kotlingo build production`, go to Google Play as usual.

## Does it work with XML layouts?

Kotlin Go shows what your launcher activity's `setContent { }` shows, so Compose. Views inside Compose
(`AndroidView`) work.

## Do I need USB or wireless debugging?

No. Kotlin Go works over your Wi-Fi without developer options. USB is optional.

## Is my code sent anywhere else?

No. Code goes from your computer to your phone on your own network. There is no cloud and no account.

## iOS?

Kotlin Go runs Android apps.

## How do I report a bug?

Open an issue on [GitHub](https://github.com/Rudrasamadhiya/kotlin-go/issues) with the terminal output.
