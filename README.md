# Maya AI Voice Assistant (starter build)

This repository contains a first Android app scaffold with:
- Mandatory first-launch name onboarding (saved in SharedPreferences)
- Boy/Girl persona selection
- Android Phone TTS using installed Hindi voices, preferring offline voices
- Advanced TTS file picker for ONNX + JSON model files
- GitHub Actions debug APK build

## Build
GitHub Actions runs `:app:assembleDebug` on every push to `main` and uploads the APK as an artifact.

## TTS status
Phone TTS is the working engine in this starter build. Android's TextToSpeech API enumerates installed voices and exposes whether a voice requires network access. Voice quality and gender availability depend on the phone's installed TTS engine and downloaded voice data.

Advanced TTS currently lets the user select ONNX and JSON files, but does not yet execute them. A compatible Sherpa-ONNX Android runtime and its model-specific configuration are required before Advanced TTS can synthesize audio. The app clearly falls back to Phone TTS rather than claiming Advanced playback works.

## Not implemented in this starter
Wake-word background service, floating overlay, accessibility automation, notification listener, calling/SMS automation, and habit monitoring are not included. These require separate, carefully scoped Android services, permissions, user consent flows, and device testing.
