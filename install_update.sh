#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[1/5] Cleaning deprecated & unused files..."
rm -f app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt
rm -f app/src/main/java/com/suzy/ai/ui/screens/DiceAndCoinScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/QuickTemplatesScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/StopwatchScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/QuickShareScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/HabitTrackerScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/EmergencySosScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/CallHistoryScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/QuickNotesScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/FavouriteContactsScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/UniversalSearchScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/DailyBriefingScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/SmartUtilitiesScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/CommandCheatSheetScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/DeviceInfoScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/AppLauncherScreen.kt \
      app/src/main/java/com/suzy/ai/ui/screens/FocusTimerScreen.kt
echo "[2/5] Patching AndroidManifest.xml..."
python3 patch_manifest_and_push.py
echo "[3/5] Staging Suzy AI v16.0 Gemini-Grade Pro Mic Suite (BT SCO + DSP + Self-Heal + Live Voice Sheet)..."
git add -A
git commit -m "Suzy AI v16.0: Gemini-grade Pro Mic Engine (BT SCO/BLE hot-plug routing, shared-session AEC, DSP high-pass + soft-voice booster, dead-mic self-healing, Gemini Chat Voice Equalizer Sheet & Go-Live bar)" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
