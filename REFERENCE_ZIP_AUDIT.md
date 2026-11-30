# Reference ZIP Audit — `SuzyAI-v5.1-BackExitAndCommandFix.zip`

## 1. Archive Structure & Baseline Identity
- **Package / Application ID:** `com.suzy.ai` (preserved in-place)
- **App Name:** Suzy AI (preserved in-place)
- **Archive Type:** 26-file Kotlin/Compose source & manifest patch bundle designed to overlay the existing Termux GitHub repository (`~/SuzyORB/SuzyAI-Android`).
- **Missing Project-Level Files in Source Bundle:** `build.gradle.kts`, `settings.gradle.kts`, `gradle/wrapper`, `AudioEngine.kt`, `UpdateManager.kt`, `CallAnnouncerService.kt`, and `.github/workflows/` reside in the user's existing repository and are intentionally preserved untouched during in-place upgrade.

## 2. Verified Working Features in v5.1
- **Gemini Live Voice (`GeminiLiveClient.kt`):** WebSocket `BidiGenerateContent`, `realtimeInput.audio` PCM 16kHz input, 24kHz audio output, tool declarations, input/output transcriptions.
- **Voice Command & Multi-Step Pipeline (`OmniCommandRouter.kt`, `JarvisMacroEngine.kt`):** 8 built-in protocols, natural-language chaining, Play Store install/open/uninstall, flashlight, DND, brightness, volume, connectivity toggles.
- **Accessibility Commander (`SuzyAccessibilityService.kt`):** Quick Settings tile toggling, lock screen, screenshot, scroll, autoClickSequence, UPI/banking app safety guard.
- **Permission Manager (`PermissionManagerScreen.kt`, `PermissionCatalogHelper.kt`):** 15-permission live auditor, one-tap runtime requests, special permission deep links.
- **Owner Voiceprint & Mic Guard (`VoiceprintEngine.kt`, `ExternalMicCoexistenceGuard.kt`, `OwnerVoiceIdScreen.kt`):** 3-sample WAV acoustic enrollment, live verification, background mic yield for external AI apps.
- **Navigation & Exit Confirmation (`HomeScreen.kt`, `SettingsStudioScreen.kt`, `MainActivity.kt`):** 5-tab navigation, `BackHandler` stack, Exit App confirmation dialog.

## 3. Gaps Identified Against Master Upgrade Specification
1. **Chat AI Provider Separation:** v5.1 used `GeminiChatClient.kt` for Chat. Master spec strictly requires Groq, OpenRouter, and Custom OpenAI-compatible APIs for Chat, reserving Gemini exclusively for Live Voice.
2. **Credential Storage:** v5.1 stored API keys in plain DataStore preferences. Master spec requires Android Keystore-backed encryption (`SecureKeyStore.kt`).
3. **Strict Live Model Policy:** v5.1 silently fell back from `models/gemini-3.8-live` to 2.5/2.0. Master spec requires no silent substitution—explicit mismatch reporting and user selection.
4. **English App UI:** v5.1 contained Hinglish labels in UI status pills, dialogs, and settings subtitles. Master spec requires 100% English UI with Hinglish (`hi-en`) default conversation.
5. **Documented Tool Registry & Update Gate Config:** Tool metadata schema and configurable GitHub `owner/repo` + mandatory update gate settings were missing.
