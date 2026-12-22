# Jarvis Pocket

Jarvis Pocket is an Android-first, offline-oriented voice assistant for Android 10+ (API 29), targeting Android 15 (API 35). It uses Kotlin, Jetpack Compose, Room, Vosk, ONNX Runtime for Android, and llama.cpp through a C++ JNI/CMake bridge. Model files are user-selected and are not shipped in the APK.

## What is currently implemented

- Compose chat UI with dark/light themes, animated status orb, offline badge, first-run model picker, and British-English Android TextToSpeech fallback.
- llama.cpp CPU inference through JNI, with a 1024-token context, four threads, token callbacks for streaming, and a visible 60-second generation timeout.
- Vosk-backed foreground wake-word service, using an imported small English model and the “Hey Jarvis” phrase.
- Room persistence for notes/reminders, natural-language reminder scheduling, local notification delivery, and notes/reminders screen.
- Offline commands for app launch, websites, flashlight, Wi-Fi/Bluetooth/brightness settings, alarms/timers, notification reading, time/date, battery, and storage.
- City-based Open-Meteo fetch/cache, offline network blocking, safe notification auto-reply allow-list/rate limit, and debug-APK CI.

Some features are still incomplete and are explicitly surfaced rather than simulated: Piper ONNX voice synthesis (the picker is present; system TTS is the fallback), camera capture and multimodal inference, the optional voice-confirmation step for auto-replies, and triggering a daily briefing automatically when a morning alarm is dismissed. The “daily briefing” command provides an on-demand briefing from cached weather and today's reminders. Auto-reply is off by default, requires a non-empty allow-list and a network connection, and is rate-limited per notification title.

## Development setup

1. Install Android Studio (current stable), Android SDK Platform 35, Android SDK Build Tools 35, NDK 27.2.12479018, and CMake 3.22.1.
2. Open this directory in Android Studio and allow Gradle sync.
3. On Windows, run `gradlew.bat assembleDebug`; on macOS/Linux, run `./gradlew assembleDebug`.
4. The installable debug APK is `app/build/outputs/apk/debug/app-debug.apk`. The GitHub Actions workflow builds and uploads the same APK for pushes and pull requests.

## Local model files

Use a mobile-sized GGUF instruction model (around 1B parameters, Q4 quantization) from a source whose license permits your use. On first run, choose the model file from Settings. The app copies it into private app storage; it is not embedded in or uploaded from the APK. The configured prompt asks for short, warm, lightly witty responses and consistent use of “Sir”.

For Vosk, download a small English model from the [Vosk model catalogue](https://alphacephei.com/vosk/models), extract it, then choose its directory in Settings. The model is copied recursively into private app storage and validated; either `graph/HCLG.fst` or both `graph/HCLr.fst` and `graph/Gr.fst` are accepted.

For Piper, obtain a compatible English voice and its ONNX model/configuration from the [Piper voice catalogue](https://github.com/rhasspy/piper/blob/master/VOICES.md). Voice file selection is available in Settings; this build currently uses Android TextToSpeech because Piper phonemization and audio playback are not yet wired.

## Privacy and permissions

The app does not bundle model weights. Network access is used only for the optional weather lookup and online notification replies; offline mode blocks both. Microphone and notification listener access are opt-in. The current vision settings and model picker do not activate the camera.

## Device notes

The project targets API 35 and supports API 29+. On devices with 4 GB RAM, select a small quantized model. llama.cpp is configured for CPU inference, a 1024-token context, and four threads; vision inference is not active in this build.
