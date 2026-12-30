# LUMI

**LUMI — standalone on-device AI assistant for Android.**

LUMI runs GGUF language models locally inside its own Android process using the llama.cpp Android binding. It does not depend on PocketPal or a separate local inference server.

## Current milestone: 0.3.0 — local assistant foundation

- Native Android chat interface with AMOLED-black styling.
- Import a `.gguf` model into private app storage.
- Local inference through the embedded llama.cpp engine (ARM64).
- Persistent chat history: create, reopen, continue, delete and export conversations.
- Local long-term memory: add/remove facts in Settings; explicit messages beginning with “запомни” or “сохрани в память” add a fact.
- Separate persona settings: assistant name, personality and additional instructions.
- Attach files from Android's document picker or share them from other apps.
- Text extraction for plain-text, Markdown, CSV and JSON files.
- Android Sharesheet target for receiving shared text/files.
- The selected model is restored on the next app launch.

## Known limitations in this milestone

- Image files can be attached and stored, but the current Android inference binding accepts text prompts only. Image understanding needs a separate multimodal/vision integration and compatible model/projector files.
- PDF and office-document text extraction is not implemented yet.
- Android integrations use the system Sharesheet and user-selected files. LUMI cannot silently control arbitrary third-party apps.
- Model inference and app data are local. Downloading source dependencies for the build requires internet access.

## Build

GitHub Actions builds the ARM64 debug APK with JDK 17, Android SDK 36, NDK 29 and CMake 3.31.6. Before compilation, `scripts/prepare_android_build.py` applies the Android-specific llama.cpp fixes: disables unsupported NDK OpenMP, makes native cleanup safe after partial initialization, and corrects generation token accounting. A successful CI build confirms compilation; actual GGUF loading and inference still need testing on a physical device.

## Device requirements

- Android 13 (API 33) or newer.
- ARM64 device for the current build.
- Enough free storage and RAM for the selected GGUF model.
