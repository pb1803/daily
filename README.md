# DayMind 0.1.0 — private Android planner

A source implementation for an ARM64 Android phone with 6 GB physical RAM. This is a first MVP, not a verified APK. No personal data or model binaries are included in this repository.

## What's implemented
- Native Compose UI, cream/green light theme and optional session dark mode.
- Today/tomorrow/date navigation, manual add/edit/delete, completion tracking, and review before save.
- Whisper Base multilingual Q8 voice capture (16 kHz mono PCM, max two minutes, no audio file); auto/English/Hindi/Marathi language selectors. Transcription editable before processing.
- Gemma 3 1B IT INT4 through LiteRT-LM 0.16.1, CPU with four threads, 4096-token context, one request at a time. Model is closed after each request. Whisper's native context is freed after each transcription.
- Gemma receives the selected date, existing tasks, planning hours and user text. JSON is parsed and validated by Kotlin. The resulting proposed entire day is displayed before saving; removed tasks and fixed conflicts are flagged. A small model can make mistakes; review is essential.
- Greedy priority-based placement around fixed appointments, with conflict and overflow warnings. Flexible tasks that cannot fit remain unscheduled. Not a globally optimal schedule solver.
- Persistent wake/bedtime preferences and day records encrypted using AES-256-GCM, Android Keystore, authenticated filenames and AtomicFile. This replaces the originally proposed Room database for the initial single-user MVP.

## Build (one-time internet required for build dependencies only)

Option A — Android Studio (recommended):
1. Extract this directory and open it in Android Studio (JDK 17, compatible with AGP 8.13.2).
2. Install SDK Platform 36, Build Tools 36.0.0, NDK 28.2.13676358, CMake 3.22.1. Let Gradle sync. The native build fetches whisper.cpp v1.7.6 from GitHub. No system-wide Gradle wrapper binary is supplied; install Gradle 8.13 or configure Android Studio to use a local Gradle 8.13 distribution.
3. Run `gradle :app:assembleDebug` from the root (or use Build > Build APK(s) in Android Studio). Output: `app/build/outputs/apk/debug/app-debug.apk`.
4. Transfer APK to phone, allow installation from that source and install. Alternatively `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

Option B — GitHub Actions (only source/build dependencies leave your computer; no planner data):
1. Create your own private repository and push this directory (including hidden `.github` files). Do not upload any private information or model binaries.
2. Under Actions > Build DayMind debug APK > Run workflow (or use the push-triggered run).
3. If build succeeds, download `DayMind-debug-APK` artifact. It includes APK and permission dump. Install the APK as above. The workflow is provided but has not been executed here.

## Import models once

Download the following from your browser or PC, not from DayMind:

- Gemma: https://huggingface.co/litert-community/Gemma3-1B-IT/tree/main — choose `gemma3-1b-it-int4.litertlm`; accept the Gemma license if requested. Do not select a `.task` or GGUF file.
- Whisper: https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q8_0.bin — multilingual, approximately 78 MiB. Do not use the `.en` variant.

The application copies files into its own no-backup storage. Keep enough free space for the original files plus imported copies and runtime overhead (3 GB free is a conservative starting point, not a measured minimum). The current import checks minimum size; it does not yet cryptographically authenticate model files. Only import from the official sources. Once imported successfully, you may delete the original downloaded copies.

1. Open DayMind > Settings and import both model files.
2. Turn on airplane mode. Select tomorrow in Assistant, record a voice note, stop, correct the transcript if needed, then Generate plan.
3. Review all tasks and warnings, then Approve & save entire day. Reopen DayMind and verify persistence. Manual add/edit also works without models.

## Privacy and acceptance test
- App manifest removes INTERNET and ACCESS_NETWORK_STATE even if a library declares them; verify the final merged APK with `aapt dump permissions <apk>`. The CI workflow rejects INTERNET permission. No analytics SDK is intentionally included. Android backups are disabled and explicit exclusions supplied.
- FLAG_SECURE blocks ordinary screenshots/recent-app previews. Audio is held in RAM and buffers are cleared where practical. This is not secure memory erasure. The LLM disk cache is disabled. No raw transcript is persisted by the app.
- Third-party keyboards, the system file picker, operating system, root access, or compromised dependencies are outside the app's control. Use a trusted offline keyboard or voice input, local files, and a secured phone. The debug APK is debuggable; use a non-debuggable signed release for real sensitive data.
- Test in airplane mode, inspect APK permissions, check network traffic independently, and verify local persistence, mic stopping on background, model latency and RAM. Never enter actual sensitive data until these checks pass.
- No reminders, biometric gate, automatic habit learning, automatic carry-forward, encrypted export, or spoken replies yet. These are future features. The first MVP is deliberately a planner, not an autonomous system. Dates are selected explicitly; it does not automatically switch dates based on the utterance.

## Tests performed
Run `bash tests/run.sh` with kotlinc and JDK on your machine. The pure Kotlin scheduler passed 14 tests (see TEST_RESULTS.txt). Android SDK/NDK, Gradle and an Android device were unavailable in the authoring environment, so no Android compilation, JNI execution, model inference, encrypted storage on Android, actual network audit, or real-device performance test was performed. The provided workflow is intended to establish buildability; source changes may be needed.

## Upstream references
- https://github.com/google-ai-edge/LiteRT-LM/tree/v0.16.1
- https://github.com/google-ai-edge/litert-samples/tree/main/samples/litert/qualcomm/gemma3/cpu_gpu
- https://github.com/ggml-org/whisper.cpp/tree/v1.7.6
- https://huggingface.co/litert-community/Gemma3-1B-IT
- https://huggingface.co/ggerganov/whisper.cpp
