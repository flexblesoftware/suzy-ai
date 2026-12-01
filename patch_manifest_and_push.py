import os
import re

manifest_path = "app/src/main/AndroidManifest.xml"
if os.path.exists(manifest_path):
    xml = open(manifest_path, "r", encoding="utf-8").read()

    if 'xmlns:tools=' not in xml:
        xml = xml.replace('<manifest ', '<manifest xmlns:tools="http://schemas.android.com/tools" ', 1)

    perms_to_add = [
        '<uses-permission android:name="android.permission.ACCESS_NOTIFICATION_POLICY" />',
        '<uses-permission android:name="android.permission.WRITE_SETTINGS" tools:ignore="ProtectedPermissions" />',
        '<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />',
        '<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />',
        '<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />',
        '<uses-permission android:name="android.permission.CAMERA" />',
        '<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />',
        '<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />',
        '<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />',
        '<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />',
        '<uses-permission android:name="android.permission.ANSWER_PHONE_CALLS" />',
        '<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" tools:ignore="QueryAllPackagesPermission" />',
        '<uses-permission android:name="android.permission.REQUEST_DELETE_PACKAGES" />',
        '<uses-permission android:name="android.permission.WAKE_LOCK" />',
        '<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />',
        '<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />',
        '<uses-permission android:name="com.android.alarm.permission.SET_ALARM" />',
    ]

    for perm in perms_to_add:
        perm_name = re.search(r'android:name="([^"]+)"', perm).group(1)
        if perm_name not in xml:
            xml = xml.replace('<application', f'    {perm}\n\n    <application', 1)

    acc_service_block = '''
        <service
            android:name=".service.SuzyAccessibilityService"
            android:exported="true"
            android:label="Suzy AI Accessibility Commander"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/suzy_accessibility_config" />
        </service>
'''
    if "SuzyAccessibilityService" not in xml:
        xml = xml.replace('</application>', f'{acc_service_block}    </application>', 1)

    vision_service_block = '''
        <service
            android:name=".service.ScreenVisionOverlayService"
            android:exported="false" />
'''
    if "ScreenVisionOverlayService" not in xml:
        xml = xml.replace('</application>', f'{vision_service_block}    </application>', 1)

    screen_capture_block = '''
        <service
            android:name=".service.ScreenCaptureService"
            android:exported="false"
            android:foregroundServiceType="mediaProjection" />
'''
    if "ScreenCaptureService" not in xml:
        xml = xml.replace('</application>', f'{screen_capture_block}    </application>', 1)

    floating_orb_block = '''
        <service
            android:name=".service.FloatingOrbOverlayService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Always-Alive Floating AI Assistant Overlay" />
        </service>
'''
    if "FloatingOrbOverlayService" not in xml:
        xml = xml.replace('</application>', f'{floating_orb_block}    </application>', 1)

    queries_block = '''
    <queries>
        <intent>
            <action android:name="android.speech.RecognitionService" />
        </intent>
        <intent>
            <action android:name="android.speech.action.RECOGNIZE_SPEECH" />
        </intent>
        <intent>
            <action android:name="android.intent.action.TTS_SERVICE" />
        </intent>
    </queries>
'''
    if "android.speech.RecognitionService" not in xml:
        if "<queries>" in xml:
            xml = xml.replace("<queries>", "<queries>\n        <intent><action android:name=\"android.speech.RecognitionService\" /></intent>\n        <intent><action android:name=\"android.speech.action.RECOGNIZE_SPEECH\" /></intent>", 1)
        else:
            xml = xml.replace("<application", f"{queries_block}\n    <application", 1)

    open(manifest_path, "w", encoding="utf-8").write(xml)
    print("AndroidManifest.xml patched with ScreenCaptureService (mediaProjection), Accessibility, Overlay & Permissions!")

for stale in [
    "app/src/main/java/com/suzy/ai/data/SuzyPersonas.kt",
    "app/src/main/java/com/suzy/ai/ui/screens/SettingsScreen.kt",
    "app/src/main/java/com/suzy/ai/network/GeminiChatClient.kt",
]:
    if os.path.exists(stale):
        os.remove(stale)
        print("Removed stale file:", stale)
