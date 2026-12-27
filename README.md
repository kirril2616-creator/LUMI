# LUMI

**LUMI — Local AI Assistant for Android**

An Android-first local AI assistant designed to run on-device, keep conversation data on the device, and connect to a local OpenAI-compatible inference server.

## Current milestone

**0.1 — Android app foundation**

- Native Android app using Kotlin and Jetpack Compose.
- Dark chat interface.
- Configurable local inference server URL.
- OpenAI-compatible `/v1/chat/completions` client.
- No cloud account or remote AI provider is required by the app.

## Architecture

- `app/` — Android application.
- `core/` — inference API client and chat models.
- `memory/` — planned local conversation memory.
- `voice/` — planned speech input/output.

## Development

Open this repository in Android Studio (or another Android Gradle environment), allow Gradle sync, then run the `app` configuration on an Android device.

Requirements:
- Android Studio with JDK 17.
- Android SDK 35.
- Android Gradle Plugin 8.7.3 / Gradle 8.9.
- Kotlin 2.0.21.

## Local server

The initial client expects an OpenAI-compatible endpoint:

`http://127.0.0.1:11434/v1/chat/completions`

The URL can be changed in the app. If the inference server runs on another device, use that device's LAN address instead and only enable LAN access on a trusted network.

## Privacy

The app is intended for local use. Keep the inference server bound to localhost when possible. Do not expose an unauthenticated inference API to the public internet.

## Status

Early development. The project has not yet been built or tested on a physical device.
