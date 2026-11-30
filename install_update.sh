#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Removing deprecated GeminiChatClient.kt (if present)..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v10.0 Autonomous Multi-Step Pro AI Agent..."
git add -A
git commit -m "Suzy AI v10.0 Pro Agent: Hindi Multi-Step Install+Auto-Open, Command Confirmation Gate & Full Audit Fixes" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
