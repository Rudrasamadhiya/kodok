---
title: Production builds
description: The release App Bundle (AAB) for Google Play.
sidebar:
  order: 4
---

```sh
kotlingo build production
```

Runs your `bundleRelease` and writes `.kotlingo/dist/<applicationId>-production.aab`, ready to upload in
Google Play Console under **Test and release**.

## Signing

Google Play needs the AAB signed with your **upload key**. Set up a release signing config in your app's
`build.gradle.kts`, reading the passwords from environment variables or `~/.gradle/gradle.properties` rather
than the file itself:

```kotlin
android {
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("UPLOAD_KEYSTORE") ?: "upload.jks")
            storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
            keyPassword = System.getenv("UPLOAD_KEY_PASSWORD")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("release") } }
}
```

## Try the AAB on a phone

Phones cannot install an AAB directly. Google's `bundletool` makes the APKs Play would deliver:

```sh
bundletool build-apks --bundle=app-production.aab --output=app.apks --connected-device
bundletool install-apks --apks=app.apks
```
