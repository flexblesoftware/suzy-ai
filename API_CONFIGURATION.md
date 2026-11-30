# API Configuration & Provider Separation

## Chat AI Providers (Groq / OpenRouter / Custom OpenAI-Compatible)
- **Gemini is strictly excluded from Chat.**
- Configure your active Chat provider in **Settings > 1. Chat Providers & Gemini Live Studio**.
- Supported providers:
  - **Groq:** `https://api.groq.com/openai/v1` (default model: `llama-3.3-70b-versatile`)
  - **OpenRouter:** `https://openrouter.ai/api/v1` (default model: `meta-llama/llama-3.3-70b-instruct:free`)
  - **Custom OpenAI-Compatible:** Any `/chat/completions` endpoint with Bearer auth.

## Gemini Live Voice (Separate Subsystem)
- Used exclusively for real-time two-way audio calls (`BidiGenerateContent` WebSocket).
- Default requested model: `models/gemini-3.8-live`.
- **Strict Policy:** If Google's API rejects the selected model ID, Suzy will report the exact error instead of silently switching models. You can explicitly select `models/gemini-2.5-flash-native-audio-preview-12-2025` or `models/gemini-2.0-flash-live-001` in Settings.

## Credential Security
- All API keys are encrypted locally using **Android Keystore (`AES/GCM/NoPadding`, 256-bit)** via `SecureKeyStore.kt`.
- Never commit API keys or signing keystores to GitHub.
