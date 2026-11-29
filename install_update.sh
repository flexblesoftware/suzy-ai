#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/4] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[2/4] Staging Suzy AI v4.4 Mic & Gemini Live Response Fix..."
git add -A
git commit -m "Suzy AI v4.4: Fix mic self-conflict, wake-word mic release delay, and Gemini Live setup/response errors" || true
echo "[3/4] Pushing to GitHub..."
git push
echo "[4/4] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
