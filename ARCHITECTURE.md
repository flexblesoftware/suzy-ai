# Suzy AI Architecture

- **Presentation:** Jetpack Compose Material 3 screens (`HomeScreen`, `ChatScreen`, `HubAndModulesScreen`, `SettingsStudioScreen`, `PermissionManagerScreen`, `OwnerVoiceIdScreen`, `UniversalSearchScreen`, `AppLockScreen`).
- **ViewModel:** `SuzyViewModel` (single authoritative state owner with `StateFlow`).
- **Network:** `OpenAiCompatChatClient` (Groq/OpenRouter/Custom SSE streaming) & `GeminiLiveClient` (Gemini-only WebSocket Live Voice).
- **Security:** `SecureKeyStore` (Android Keystore AES-256-GCM) & `AppLockScreen`.
- **Data:** `SettingsRepository`, `OmniVaultRepository`, `DataBackupManager` (secret-free JSON export).
- **Automation & Tools:** `ToolRegistry`, `SuzyTools`, `OmniCommandRouter`, `JarvisMacroEngine`, `SuzyAccessibilityService`.
