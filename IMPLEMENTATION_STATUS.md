# Implementation Status — Suzy AI v11.0 (Mic Stability & True LLM Function-Calling Agent)

- **Mic ON/OFF Oscillation Fix (`ExternalMicCoexistenceGuard.kt` + `SuzyViewModel.kt`):**
  - Eliminated the self-tripping mic loop where `ExternalMicCoexistenceGuard` mistook Suzy's own `SpeechRecognizer` wake-word session (`count == 1`) for an external app and killed/restarted the mic every few seconds.
  - Switched foreground package detection to `UsageEvents.Event.MOVE_TO_FOREGROUND` (only when Suzy is in background).
  - Prevented mid-call WebSocket/mic restarts when non-voice settings (theme, ORB style, brightness, volume, DND) change during a Live Voice call.
  - Defaulted Live Voice model to `models/gemini-2.5-flash-native-audio-preview-12-2025` so Live Voice connects reliably without immediate model mismatch failures.
- **Voiceprint Mismatch Calibration (`VoiceprintEngine.kt`):**
  - Calibrated mobile microphone VAD threshold (`rms > 210`) and pitch tolerance (`40 Hz`) to eliminate false `"Voice Mismatch"` errors.
- **True LLM Function/Tool Calling (`OpenAiCompatChatClient.kt` + `SuzyAgentEngine.kt`):**
  - Added OpenAI-compatible `tools` + `tool_choice: "auto"` multi-round execution loop so Groq/OpenRouter/Custom models can autonomously call `execute_device_or_app_command`, `web_search`, `get_current_location`, and `get_battery_and_device_status`, verify results, and respond intelligently.
