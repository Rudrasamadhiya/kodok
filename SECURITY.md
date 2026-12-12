# Security

## Supported versions

Security fixes go into the latest release of the Kotlin Go app and the `kotlingo` CLI. Please update
before reporting.

## Reporting a vulnerability

**Don't open a public issue.** Report it privately through
[GitHub's private vulnerability reporting](https://github.com/Rudrasamadhiya/kotlin-go/security/advisories/new).

Include what is affected (app, CLI or protocol, and the version), how to reproduce it, and what an
attacker could do. You'll get a reply within a week. Once a fix is out, we credit you in the release
notes unless you'd rather not be named.

## Scope

Kotlin Go is a development tool. The dev server serves your compiled code to any device on your local
network that knows its address, and the app runs code it downloads from the server you open. Run
`kotlingo start` only on networks you trust. Reports that a device on the same network can reach a dev
server are expected behaviour, unless they show a way around that model, for example running code on a
phone that never opened the server.
