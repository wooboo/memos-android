# Memos Android

Native Android client for self-hosted [Memos](https://usememos.com/) (`26.10+` REST `/api/...`), built with **Kotlin + Jetpack Compose + Jetpack Glance**.

## Features

- **Google Keep-style card grid** with search, `#tag` filters, pinned notes, and inline checklist toggling.
- **Interactive single-note home screen widgets (Jetpack Glance):**
  - Pin any specific Memos note to your home screen (supports multiple independent widgets).
  - Check off Markdown `- [ ]` / `- [x]` items **directly on the home screen** without opening the app.
  - Optimistic instant UI updates with conflict-safe remote merge (`GET` → reconcile → `PATCH`) and automatic `WorkManager` offline retry.
  - Optional per-widget toggle to hide completed items.
  - One-tap **"Pin as widget"** straight from the note editor (`AppWidgetManager.requestPinAppWidget`).
- **Voice notes with OpenAI-compatible STT (Parakeet Ultra / Whisper):**
  - Records compact AAC (`.m4a`) audio and transcribes via `/v1/audio/transcriptions`.
  - Switch between plain note or auto-split checklist (`- [ ]`) before saving.
  - Optionally attaches the original `.m4a` audio file to the memo.
  - Includes a compact 1×1 **Voice Note** home screen widget and app launcher shortcut, plus in-editor dictation.

## Setup

1. Generate a Personal Access Token in your Memos instance: **Settings → My Account → Access Tokens**.
2. Open the app → **Settings** and configure:
   - **Memos URL** (e.g. `https://memos.example.com`) + **Personal Access Token**
   - **STT URL** (optional, e.g. your Parakeet Ultra / Whisper server supporting `/v1/audio/transcriptions`) + optional API key
3. Use **Testuj Memos** and **Testuj STT** to verify connectivity.

## Build locally

Requires JDK 17 and Android SDK (`compileSdk = 37`).

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
