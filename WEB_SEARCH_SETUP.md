# Web Search & Research Setup

Suzy AI includes a real, provider-abstracted Live Web Search module (`WebSearchClient.kt` + `WebSearchScreen.kt`).

## Supported Providers
1. **DuckDuckGo (Default — Free, No API Key):** Works immediately for instant answers and topic research with zero cost.
2. **Tavily Search API (BYOK):** Requires a user-supplied Tavily API key (free tier available).
3. **Serper.dev Google API (BYOK):** Requires a user-supplied Serper.dev API key.

## Configuration & Testing
1. Open **Settings > Live Web Search & Research Studio**.
2. Enable **Live Web Search**, choose your provider, and enter your API key if using Tavily or Serper (encrypted in Android Keystore AES-256-GCM).
3. Tap **TEST WEB SEARCH CONNECTION** to verify live connectivity.
4. Open **Hub > Live Web Search** or say *"Web search kholo"*.

## Security & Privacy
- Web results are treated strictly as untrusted external data (no prompt-injection execution).
- Results are cached locally for 10 minutes (`CACHED` indicator shown) and validated for `http://` / `https://` URLs.
