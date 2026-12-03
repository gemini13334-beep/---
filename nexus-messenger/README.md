# NEXUS Messenger 0.1

Android 12+ Telegram client. Kotlin, Jetpack Compose, TDLib. Russian UI. Liquid Glass blue graphite design: welcome, phone login, chats, conversation, profile, settings. No bottom navigation. Android 13+ AGSL effects with Android 12 fallback. Target high refresh rates where supported.

## Status
A Kotlin/Compose debug APK is available for offline UI testing. Telegram integration and real authentication are not implemented; demo conversations are local only.

Verified build (2026-12-02): [run #64](https://github.com/gemini13334-beep/---/actions/runs/46993458530), [debug APK archive](https://github.com/gemini13334-beep/---/actions/runs/46993458530/artifacts/15666032070) (expires 2027-03-02). CI confirmed minSdk 31, targetSdk 35 and APK Signature Scheme v2. This is a debug build, not a production release. Device testing and high-refresh-rate verification remain pending.

[Latest build workflow](https://github.com/gemini13334-beep/---/actions/workflows/nexus-messenger-build.yml).

## Implementation milestones
1. Compose project and six navigable preview screens.
2. TDLib native integration and authentication with user-provided Telegram API credentials.
3. Real chat synchronization and messaging.
4. Isolated Android CI build and device testing.

Do not modify other projects. Never commit API credentials or session databases. Clearly identify the app as an unofficial Telegram client.
