# LUMI

**LUMI — standalone on-device AI assistant for Android.**

LUMI is designed to run GGUF language models directly inside its own Android process using the native llama.cpp engine. It does not require PocketPal, a separate local server, cloud inference, API keys, or an account.

## Current milestone

**0.2 — Native inference integration**

- Native Android chat interface built with Kotlin and Jetpack Compose.
- llama.cpp is included as a pinned Git submodule and compiled into the app for arm64-v8a.
- Select a GGUF model through Android's document picker.
- The selected model is copied into LUMI's private app storage.
- Inference runs on-device through JNI; no HTTP inference server is used.

## Build

The GitHub Actions workflow checks out the llama.cpp submodule and builds the Android APK with JDK 17, Android SDK 36, NDK 29 and CMake 3.31.6.

## Device requirements

- Android 13 (API 33) or newer.
- ARM64 device for the current build.
- Enough free storage and RAM for the selected GGUF model.

## Privacy and network use

Model inference is local. The first build requires internet access to retrieve source dependencies, but the installed app does not contact a cloud AI service for responses. The model file is stored in the app's private storage.

## Status

Native engine integration is in progress. A successful CI build confirms compilation only; actual model loading and inference must still be verified on a physical device.
