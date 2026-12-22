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
4. The installable debug APK is `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions uploads it as the `jarvis-pocket-debug-apk` artifact on pushes and pull requests.

## Signed release APK

Release builds compile native libraries using CMake `Release` and `-O3`. GitHub Actions uploads the separately named `jarvis-pocket-release-apk` after verifying its signature. When release signing secrets are unavailable, CI signs the optimized release build with its temporary runner debug key for testing; that APK is not suitable for upgrades or Play Store distribution.

Create the signing key once on a trusted Windows development computer. Keep the `.jks` file backed up in a secure offline location: every future update must use this same key to install as an update to the signed app.

1. Open PowerShell on Windows. If `keytool` is not already on `PATH`, point `$keytool` at the `jbr\bin\keytool.exe` inside your Android Studio installation. Then run:

   ```powershell
   $keytool = "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe"
   & $keytool -genkeypair -v -keystore "$env:USERPROFILE\jarvis-pocket-release.jks" -storetype JKS -alias jarvis-pocket-release -keyalg RSA -keysize 3072 -validity 10000
   ```

   Enter and securely save a strong keystore password. When prompted for the key password, press Enter to use the same password. Keep the alias exactly `jarvis-pocket-release`. Do not put passwords or the keystore in the repository.

2. Copy a single-line Base64 representation of the keystore to the clipboard:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\jarvis-pocket-release.jks")) | Set-Clipboard
   ```

3. In GitHub, open **Jarvis-pocket → Settings → Secrets and variables → Actions → New repository secret**. Create these four repository secrets:

   | Secret name | Value |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | Paste the clipboard contents from step 2 |
   | `ANDROID_KEYSTORE_PASSWORD` | The keystore password from step 1 |
   | `ANDROID_KEY_ALIAS` | `jarvis-pocket-release` |
   | `ANDROID_KEY_PASSWORD` | The key password; same as the keystore password when Enter was pressed |

4. After all four secrets are saved, run **Actions → Android APKs → Run workflow** on `main`, or push a commit. Download `jarvis-pocket-release-apk` for the signed release and `jarvis-pocket-debug-apk` for the debug build.

The signing key and passwords are read only from GitHub Actions Secrets and are never checked into this repository. Do not regenerate the key for later releases; losing it prevents upgrades signed with the same application identity.

## Local model files

Use a mobile-sized GGUF instruction model (around 1B parameters, Q4 quantization) from a source whose license permits your use. On first run, choose the model file from Settings. The app copies it into private app storage; it is not embedded in or uploaded from the APK. The configured prompt asks for short, warm, lightly witty responses and consistent use of “Sir”.

For Vosk, download a small English model from the [Vosk model catalogue](https://alphacephei.com/vosk/models), extract it, then choose its directory in Settings. The model is copied into private app storage.
The importer accepts either the model directory itself or a parent folder containing the extracted model. It recursively copies and validates required files, accepting either `graph/HCLG.fst` or both `graph/HCLr.fst` and `graph/Gr.fst`; validation errors name missing or empty files. If recognition fails, reselect the extracted directory rather than its ZIP archive.

The GGUF picker copies the selected file directly into private app storage (without making a second full-size cache copy), verifies the `GGUF` header, and reports load progress and llama.cpp errors on the home screen. On a 4 GB phone, close other apps before the first model load; the model and 1,024-token context are held in memory while the app is active.

For Piper, obtain a compatible English voice and its ONNX model/configuration from the [Piper voice catalogue](https://github.com/rhasspy/piper/blob/master/VOICES.md). Voice file selection is available in Settings; this build currently uses Android TextToSpeech because Piper phonemization and audio playback are not yet wired.

## Privacy and permissions

The app does not bundle model weights. Network access is used only for the optional weather lookup and online notification replies; offline mode blocks both. Microphone and notification listener access are opt-in. The current vision settings and model picker do not activate the camera.

## Device notes

The project targets API 35 and supports API 29+. On devices with 4 GB RAM, select a small quantized model. llama.cpp is configured for CPU inference, a 1024-token context, and four threads; vision inference is not active in this build.
