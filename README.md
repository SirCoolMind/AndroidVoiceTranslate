# AndroidVoiceTranslate

On-device Android floating subtitle overlay built for Snapdragon 8 Gen 3 (Samsung Galaxy S24 Ultra) to capture live app audio (Weverse, YouTube, etc.) or Microphone audio, run swappable STT & Translation engines locally, and compare accuracy and latency.

## Features
- **Audio Capture:** `AudioPlaybackCapture` (`MediaProjection`) for internal app audio + 1-tap **Microphone fallback** if an app blocks internal capture.
- **Speech Segmentation:** **Silero VAD** (~0.6 MB) with configurable max-chunk & pause-silence sliders (plus automatic energy-VAD fallback).
- **Swappable STT Engines (`SttEngine`):**
  - **SenseVoice Small (int8)** via Sherpa-ONNX (recommended for Korean / Japanese / Chinese / English)
  - **Whisper Tiny / Base / Small** via Sherpa-ONNX
  - **Android `SpeechRecognizer`** (zero-download Mic baseline)
- **Swappable Translation Engines (`TranslationEngine`):**
  - **ML Kit On-Device** (~30 MB per language, <50ms baseline)
  - **Whisper Direct → English** (single-pass speech-to-English)
  - **On-Device LLM** via MediaPipe `tasks-genai` (import Gemma / Qwen `.task` file for casual/idol speech)
- **Floating Overlay & Benchmark Log:** Draggable translucent subtitle box with live `STT ms | TR ms` latency badge, collapsible engine switcher, and saved transcript history.

## Quick Start (Build & Install)
1. **Build APK (no local Android SDK needed):** Push this repo to GitHub — `.github/workflows/android-build.yml` builds `app-debug.apk` automatically in Actions Artifacts (or open the folder in Android Studio and run directly on your S24 Ultra).
2. **Download Models:** Open the **Models** tab in the app and download **Silero VAD** (~0.6 MB) + **SenseVoice Small (int8)** (~165 MB).
3. **Start Overlay:** Go to **Control**, tap **Start Subtitle Overlay**, grant permissions, then open Weverse or YouTube.
