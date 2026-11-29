#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/4] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[2/4] Staging Suzy AI v5.1: BackHandler Exit Confirmation & Voice Command Buffer Fix..."
git add -A
git commit -m "Suzy AI v5.1: Add OnBackPressed navigation + Exit App confirmation dialog and fix voice command 4-char buffer wipe bug" || true
echo "[3/4] Pushing to GitHub..."
git push
echo "[4/4] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
