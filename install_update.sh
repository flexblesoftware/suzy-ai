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
echo "[3/5] Staging Suzy AI v17.0 Always-Alive Background + Floating Mini-ORB + Native YouTube Search + Multi-Task Engine..."
git add -A
git commit -m "Suzy AI v17.1 (Build Fix): Always-Alive Background Foreground Service + Floating Mini-ORB Overlay (SYSTEM_ALERT_WINDOW) + Real Native YouTube Search & Auto-Play + Comma-Less Multi-Task Command Pipeline" || true
echo "[4/5] Pushing to GitHub..."
git push
echo "[5/5] Watching GitHub Actions Cloud Build..."
sleep 6 && gh run watch
