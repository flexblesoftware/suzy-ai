#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Removing deprecated GeminiChatClient.kt (if present)..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v6.5 Phase 4: Language Studio [NEW], Favourite Contacts [NEW], Active-Call Floating Bar, Confirm Dialogs & Unit Tests..."
git add -A
git commit -m "Suzy AI v6.5 Phase 4: Conversation Language Studio [NEW], Favourite Contacts [NEW], Minimized Active-Call Bar, Clear Chat Confirm & Unit Tests" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
