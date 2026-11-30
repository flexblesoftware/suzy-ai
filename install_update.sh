#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Removing deprecated GeminiChatClient.kt (Gemini excluded from Chat)..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v6.0 Phase 1 Upgrade..."
git add -A
git commit -m "Suzy AI v6.0 Phase 1: Multi-provider Chat (Groq/OpenRouter/Custom), Keystore encryption, Strict Gemini Live, English UI & Audit Docs" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
