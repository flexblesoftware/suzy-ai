#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Cleaning deprecated files..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v12.0 Ultra-Pro Agent + 4-Sided Neon Screen Vision..."
git add -A
git commit -m "Suzy AI v12.0 Ultra-Pro Agent: 4-Sided Neon Screen Vision, Real-Time Screen Analysis, Full CRUD & Action Dock" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
