#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/4] Patching AndroidManifest.xml (App Query, Delete & Accessibility)..."
python3 patch_manifest_and_push.py
echo "[2/4] Staging Suzy AI v5.0 Jarvis OS: Locked Live Voice, Multi-Step Pipeline, App Install/Open/Delete & Mic Glitch Fix..."
git add -A
git commit -m "Suzy AI v5.0: Lock working Gemini Live audio, add real Play Store install/open/uninstall app commands, multi-step pipeline & mic glitch fix" || true
echo "[3/4] Pushing to GitHub..."
git push
echo "[4/4] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
