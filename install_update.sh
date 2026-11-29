#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/4] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[2/4] Staging Suzy AI v4.6 Permanent Gemini Live Model Fix..."
git add -A
git commit -m "Suzy AI v4.6: Remove broken gemini-3.8-live preset and add permanent auto-fallback for Gemini Live models" || true
echo "[3/4] Pushing to GitHub..."
git push
echo "[4/4] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
