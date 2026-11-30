# Termux & GitHub Actions Build Guide (Phone-Only)

1. Save `SuzyAI-v6.0-Phase1-Upgrade.zip` to `/sdcard/Download/`.
2. Extract in-place over your existing repository and trigger the cloud APK build:
```bash
cd ~/SuzyORB/SuzyAI-Android && \
unzip -o /sdcard/Download/SuzyAI-v6.0-Phase1-Upgrade.zip -d ~/SuzyORB/SuzyAI-Android && \
chmod +x install_update.sh && \
./install_update.sh
```
3. Download the signed release APK once `gh run watch` finishes:
```bash
gh release download --pattern "*.apk" -D /sdcard/Download --clobber && ls -lh /sdcard/Download/*.apk
```
