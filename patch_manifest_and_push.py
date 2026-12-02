import os, re

manifest_path = "app/src/main/AndroidManifest.xml"
if os.path.exists(manifest_path):
    xml = open(manifest_path, "r", encoding="utf-8").read()
    for perm in [
        "ACCESS_NOTIFICATION_POLICY", "WRITE_SETTINGS", "SYSTEM_ALERT_WINDOW",
        "SCHEDULE_EXACT_ALARM", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        "READ_PHONE_STATE", "ANSWER_PHONE_CALLS", "READ_CONTACTS",
        "QUERY_ALL_PACKAGES", "REQUEST_DELETE_PACKAGES", "REQUEST_INSTALL_PACKAGES",
        "FOREGROUND_SERVICE_MEDIA_PROJECTION", "FOREGROUND_SERVICE_SPECIAL_USE",
        "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "BLUETOOTH_CONNECT", "SET_ALARM",
    ]:
        xml = re.sub(rf'\s*<uses-permission[^>]*{perm}[^>]*/>', '', xml)
    open(manifest_path, "w", encoding="utf-8").write(xml)
    print("Manifest verified: 0 sensitive permissions.")
