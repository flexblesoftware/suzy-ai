#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/4] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[2/4] Staging Suzy AI v4.8 Permanent Live Reply & onClosing Auto-Fallback Fix..."
git add -A
git commit -m "Suzy AI v4.8: Fix silent hang on 3.8-live via onClosing handler, 7s watchdog, and 4-tier safe Live fallback" || true
echo "[3/4] Pushing to GitHub..."
git push
echo "[4/4] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
