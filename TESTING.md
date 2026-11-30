# Testing & Verification Plan

- **Automated Static Audit:** Every `.kt` file in this upgrade bundle passed bracket, parenthesis, quote, hidden-API, and regex-escape verification (`0 errors`).
- **Manual On-Device QA Checklist:**
  1. Configure Groq/OpenRouter in **Settings > 1. Chat AI Providers Studio**, tap **TEST CONNECTION** and **FETCH MODELS**, and send a chat message.
  2. Configure Gemini Live key in **Settings > 2. Gemini Live Voice Studio** and verify live two-way voice call.
  3. Enable **App Privacy PIN Lock** in **Settings > 10. Owner Mode & System Permissions** and relaunch app.
  4. Test **Hub > Universal Local Search** and **Hub > Backup & Diagnostics** secret-free JSON export.
