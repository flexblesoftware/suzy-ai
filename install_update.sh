#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Removing deprecated GeminiChatClient.kt (if present)..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v6.3 Phase 3: Live Streaming Chat (Stop/Regenerate), JSON Backup Restore, APK SHA-256 Verifier & Low-Effects Mode..."
git add -A
git commit -m "Suzy AI v6.3 Phase 3: Live streaming chat tokens + Stop/Regenerate, JSON restore, APK SHA-256 integrity verifier & 4GB RAM Low-Effects Mode" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
