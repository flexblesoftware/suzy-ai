#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Removing deprecated GeminiChatClient.kt (if present)..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v8.0 Master Upgrade (Live Web Search, Location & Full PRD Docs)..."
git add -A
git commit -m "Suzy AI v8.0 Master Upgrade: Live Web Search [NEW], Location & Nearby [NEW], Icon Fix & PRD Docs" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
