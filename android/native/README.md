# OpenMAIC Native Android

This is the native Android client track. It is intentionally separate from the experimental Capacitor/WebView port.

## Product direction

- Kotlin + Jetpack Compose for navigation, settings, course library, generation controls and chat.
- No WebView-based application shell.
- Connect to the OpenMAIC Runtime through its documented `/v1` HTTP/SSE contract.
- Keep model provider credentials in the Runtime's model-settings store; never embed API keys in the APK.
- Preserve the standalone target: the eventual Android package must start its own local Runtime and database. The current first milestone is the native UI scaffold; local Runtime embedding and API integration are subsequent gates.

## Current implementation

- Native Compose application module.
- Native bottom navigation for Learning Space, Course Library and Settings.
- Initial visual states only. API-backed data, generation, course playback and settings are not yet wired.
- The legacy Capacitor experiment remains on `android/experimental-port`; this branch is the native implementation track.

## Milestones

1. Compile and install the native Compose shell.
2. Add an Android Runtime host and prove local `/v1/capabilities` connectivity.
3. Wire model settings, course list, session creation and generation event streaming.
4. Implement course reader and interactive classroom surfaces.
5. Verify persistence, process restart, Android permissions, signing and real-device installation.

A successful Compose build alone is not evidence that the embedded OpenMAIC backend works.
