---
title: Privacy policy
description: What the Kotlin Go app does with your data. In short, it collects none.
sidebar:
  order: 90
---

Last updated: 13 December 2026

Kotlin Go is a developer tool that runs the Android app you are building, sent from `kotlingo start`
on your own computer. This policy covers the Kotlin Go app for Android, including the version on Google
Play, and the `kotlingo` command line tool.

## What Kotlin Go collects

Nothing. Kotlin Go has no accounts, no analytics, no advertising and no tracking, and it sends nothing
to us or to anyone else.

## What stays on your phone and your computer

- **Your projects.** The app talks only to the dev server you connect it to: `kotlingo start`, running on
  your own computer on your own network. The code, resources and builds it receives come from there.
  It keeps the list of projects you opened, and your settings, on the phone.
- **Crash reports.** When the app you are developing crashes, Kotlin Go sends its error to that same dev
  server on your computer, so you can read it in your terminal. It goes nowhere else.
- **The camera.** Used only to scan the QR code `kotlingo start` prints, and only while the scanner is
  open. Images are read on the phone and never stored or sent.
- **Installing builds.** When you ask for a development or preview build, Kotlin Go downloads it from your
  computer and hands it to Android's installer (or, in the Google Play version, to your browser). Sharing
  a preview build uses Android's share sheet, to the app you choose.

The app you are developing runs inside Kotlin Go and may use the network, the camera or other
permissions for its own purposes. What it does with data is up to that app and its developer.

## Children

Kotlin Go is a tool for software developers and is not directed at children.

## Changes and contact

Changes to this policy are published on this page. Questions: open an issue at
[github.com/Rudrasamadhiya/kotlin-go](https://github.com/Rudrasamadhiya/kotlin-go/issues).
