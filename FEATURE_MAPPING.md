# Suzy AI Feature Mapping Matrix (v5.1 -> v6.0 Phase 1)

| Feature Area | Reference v5.1 Status | v6.0 Decision | Files Affected | Verification |
| :--- | :--- | :--- | :--- | :--- |
| App Identity (`com.suzy.ai`) | Present | **Reuse** | Preserved across all files | Package check |
| Chat AI Engine | Gemini-based (`GeminiChatClient`) | **Replace / Implement** | Removed `GeminiChatClient.kt`; added `OpenAiCompatChatClient.kt` (Groq, OpenRouter, Custom SSE streaming) | Connection test & chat send |
| Gemini Live Voice | Working (`realtimeInput.audio`) | **Improve** | `GeminiLiveClient.kt` (strict no-silent-substitution policy) | Live call connect test |
| API Key Security | Plain DataStore | **Improve** | Added `SecureKeyStore.kt` (Android Keystore AES-256-GCM); wired in `SettingsRepository.kt` | Keystore round-trip |
| App UI Language | Mixed Hinglish/English | **Improve** | `HomeScreen.kt`, `ChatScreen.kt`, `SettingsStudioScreen.kt`, `SuzyViewModel.kt` | Visual screen audit |
| Tool Registry | Implicit in `SuzyTools` | **Improve** | Added `ToolRegistry.kt` with risk levels, permissions & verification | Registry inspection |
| Multi-Step Commands & App Control | Working | **Reuse** | `OmniCommandRouter.kt`, `JarvisMacroEngine.kt`, `SuzyTools.kt` | Voice & Hub test console |
| Accessibility & Permissions | Working | **Reuse** | `SuzyAccessibilityService.kt`, `PermissionManagerScreen.kt` | Live permission audit |
| Personas (No 100-preset catalog) | 9 built-in + custom | **Reuse** | `SuzyCatalog.kt` (no 100-preset bloat added) | Personas tab check |
| GitHub Release Update Config | Hardcoded in repo | **Improve** | Added `githubRepoOwner`, `githubRepoName`, `mandatoryUpdateGateEnabled` in `SettingsRepository.kt` & `SettingsStudioScreen.kt` | Settings persistence check |
