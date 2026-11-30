# Permissions & Privacy Architecture

- **Central Permission Manager:** Live 15-permission auditor in **Settings > All-In-One Permission Manager**.
- **Hardware-Backed Keystore:** All API keys (Chat, Gemini Live, Web Search) are encrypted with Android Keystore `AES/GCM/NoPadding` (256-bit) via `SecureKeyStore.kt`.
- **App Privacy PIN Lock:** Optional Master PIN screen (`AppLockScreen.kt`) on launch.
- **Accessibility Safety Guard:** Automatically pauses gesture automation inside UPI/banking apps (GPay, PhonePe, Paytm, YONO SBI, etc.).
- **Secret-Free Backups:** `DataBackupManager.kt` strictly excludes API keys, PINs, passphrases, and stealth codewords from JSON exports.
