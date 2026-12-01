package com.suzy.ai.tools

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.app.SearchManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.suzy.ai.service.SuzyAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

data class BatteryTelemetry(
    val percent: Int,
    val isCharging: Boolean,
    val tempCelsius: Float
)

class SuzyTools(private val context: Context) {

    @Volatile
    var isTorchOn: Boolean = false
        private set

    private val knownAppPackages = mapOf(
        "meesho" to "com.meesho.supply",
        "whatsapp" to "com.whatsapp",
        "whatsapp business" to "com.whatsapp.w4b",
        "instagram" to "com.instagram.android",
        "facebook" to "com.facebook.katana",
        "telegram" to "org.telegram.messenger",
        "snapchat" to "com.snapchat.android",
        "youtube" to "com.google.android.youtube",
        "flipkart" to "com.flipkart.android",
        "amazon" to "in.amazon.mShop.android.shopping",
        "phonepe" to "com.phonepe.app",
        "paytm" to "net.one97.paytm",
        "google pay" to "com.google.android.apps.nbu.paisa.user",
        "gpay" to "com.google.android.apps.nbu.paisa.user",
        "spotify" to "com.spotify.music",
        "chrome" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "zomato" to "com.application.zomato",
        "swiggy" to "in.swiggy.android",
        "truecaller" to "com.truecaller",
        "jiohotstar" to "in.startv.hotstar",
        "hotstar" to "in.startv.hotstar",
        "netflix" to "com.netflix.mediaclient",
        "play store" to "com.android.vending",
        "google play store" to "com.android.vending"
    )

    fun toggleFlashlight(enable: Boolean): String {
        return try {
            val camManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return "CameraManager unavailable"
            var targetCamId: String? = null
            for (id in camManager.cameraIdList) {
                val chars = camManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    targetCamId = id
                    break
                }
                if (hasFlash && targetCamId == null) {
                    targetCamId = id
                }
            }
            val camId = targetCamId ?: return "Flashlight hardware not found"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                camManager.setTorchMode(camId, enable)
                isTorchOn = enable
                if (enable) "Flashlight ON kar di gayi hai" else "Flashlight OFF kar di gayi hai"
            } else {
                "Android 6+ required for Torch"
            }
        } catch (e: Exception) {
            "Flashlight error: ${e.message}"
        }
    }

    fun setDndMode(enable: Boolean, level: String = "PRIORITY"): String {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return "NotificationManager unavailable"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (!nm.isNotificationPolicyAccessGranted) {
                    val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    return "DND permission missing — DND Access settings khol diya hai, please allow karein"
                }
                val filter = if (!enable) {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                } else if (level.equals("TOTAL", ignoreCase = true) || level.equals("SILENT", ignoreCase = true)) {
                    NotificationManager.INTERRUPTION_FILTER_NONE
                } else {
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                }
                nm.setInterruptionFilter(filter)
                if (enable) "Do Not Disturb (DND) ON kar diya gaya hai" else "Do Not Disturb (DND) OFF kar diya gaya hai"
            } else {
                "Android 6+ required for DND"
            }
        } catch (e: Exception) {
            "DND error: ${e.message}"
        }
    }

    fun setBrightnessPercent(percent: Int): String {
        val clamped = percent.coerceIn(5, 100)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return "Modify System Settings permission khol diya hai — allow karke phir bolein"
            }
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val rawVal = ((clamped / 100f) * 255f).toInt().coerceIn(8, 255)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, rawVal)
            "Screen Brightness $clamped% set kar di gayi hai"
        } catch (e: Exception) {
            "Brightness error: ${e.message}"
        }
    }

    fun setAutoRotate(enable: Boolean): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return "Write Settings permission required for Auto-Rotate"
            }
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enable) 1 else 0
            )
            if (enable) "Auto-Rotate ON kar diya gaya hai" else "Auto-Rotate OFF kar diya gaya hai"
        } catch (e: Exception) {
            "Auto-Rotate error: ${e.message}"
        }
    }

    fun setVolumePercent(streamName: String, percent: Int): String {
        val clamped = percent.coerceIn(0, 100)
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val stream = when (streamName.lowercase()) {
                "alarm" -> AudioManager.STREAM_ALARM
                "ring", "ringer" -> AudioManager.STREAM_RING
                "call", "voice" -> AudioManager.STREAM_VOICE_CALL
                else -> AudioManager.STREAM_MUSIC
            }
            val max = am.getStreamMaxVolume(stream)
            val target = ((clamped / 100f) * max).toInt().coerceIn(0, max)
            am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
            "${streamName.uppercase()} volume $clamped% set ho gaya"
        } catch (e: Exception) {
            "Volume error: ${e.message}"
        }
    }

    fun controlConnectivity(target: String, desiredState: String = "toggle"): String {
        val key = target.lowercase().trim()
        val hasAcc = SuzyAccessibilityService.isConnected()

        return when {
            key.contains("data") || key.contains("internet") -> {
                if (hasAcc) {
                    SuzyAccessibilityService.toggleQuickSettingsTile(
                        listOf("Mobile data", "Cellular data", "Data", "Internet"),
                        "Mobile Data"
                    )
                    "Accessibility Commander se Mobile Data toggle kar diya gaya hai"
                } else {
                    openConnectivityPanel("data")
                    "Mobile Data panel khol diya hai (Direct auto-toggle ke liye Settings > Permission Manager mein Accessibility ON karein)"
                }
            }

            key.contains("hotspot") || key.contains("tether") -> {
                if (hasAcc) {
                    SuzyAccessibilityService.toggleQuickSettingsTile(
                        listOf("Hotspot", "Personal hotspot", "Mobile Hotspot", "Wi-Fi hotspot"),
                        "Personal Hotspot"
                    )
                    "Accessibility Commander se Hotspot toggle kar diya gaya hai"
                } else {
                    openConnectivityPanel("hotspot")
                    "Hotspot settings khol diya hai (Direct auto-toggle ke liye Accessibility Service ON karein)"
                }
            }

            key.contains("wifi") || key.contains("wi-fi") -> {
                if (hasAcc) {
                    SuzyAccessibilityService.toggleQuickSettingsTile(
                        listOf("Wi-Fi", "WLAN", "Internet"),
                        "Wi-Fi"
                    )
                    "Accessibility Commander se Wi-Fi toggle kar diya gaya hai"
                } else {
                    openConnectivityPanel("wifi")
                    "Wi-Fi quick panel khol diya hai (Direct auto-toggle ke liye Accessibility Service ON karein)"
                }
            }

            key.contains("bluetooth") -> {
                if (hasAcc) {
                    SuzyAccessibilityService.toggleQuickSettingsTile(
                        listOf("Bluetooth"),
                        "Bluetooth"
                    )
                    "Accessibility Commander se Bluetooth toggle kar diya gaya hai"
                } else {
                    openConnectivityPanel("bluetooth")
                    "Bluetooth settings khol diya hai"
                }
            }

            key.contains("airplane") || key.contains("flight") -> {
                if (hasAcc) {
                    SuzyAccessibilityService.toggleQuickSettingsTile(
                        listOf("Airplane", "Flight mode", "Aeroplane"),
                        "Airplane Mode"
                    )
                    "Accessibility Commander se Airplane Mode toggle kar diya hai"
                } else {
                    openConnectivityPanel("airplane")
                    "Airplane Mode settings khol diya hai"
                }
            }

            key.contains("location") || key.contains("gps") -> {
                if (hasAcc) {
                    SuzyAccessibilityService.toggleQuickSettingsTile(
                        listOf("Location", "GPS"),
                        "Location"
                    )
                    "Accessibility Commander se Location toggle kar diya hai"
                } else {
                    openConnectivityPanel("location")
                    "Location settings khol diya hai"
                }
            }

            else -> {
                openConnectivityPanel("wifi")
                "Connectivity settings opened"
            }
        }
    }

    private fun openConnectivityPanel(kind: String) {
        try {
            val intent = when (kind) {
                "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_WIFI)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }
                "data" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
                }
                "hotspot" -> Intent().apply {
                    component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
                }
                "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                "airplane" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                else -> Intent(Settings.ACTION_SETTINGS)
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {
            }
        }
    }

    fun performAccessibilityAction(action: String, textTarget: String = ""): String {
        if (!SuzyAccessibilityService.isConnected()) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try { context.startActivity(intent) } catch (_: Exception) {}
            return "Suzy Accessibility Service OFF hai — Accessibility Settings khol diya hai, please ON karein"
        }

        val key = action.lowercase().trim()
        return when {
            key.contains("lock") -> {
                if (SuzyAccessibilityService.performLockScreen()) "Phone screen lock kar di gayi hai"
                else "Lock screen failed (Android 9+ required)"
            }
            key.contains("screenshot") -> {
                if (SuzyAccessibilityService.performTakeScreenshot()) "Screenshot le liya gaya hai"
                else "Screenshot failed"
            }
            key.contains("power") -> {
                SuzyAccessibilityService.performPowerDialog()
                "Power menu khol diya hai"
            }
            key.contains("scroll_down") || key.contains("down") -> {
                SuzyAccessibilityService.performScroll(down = true)
                "Screen neeche scroll kar di hai"
            }
            key.contains("scroll_up") || key.contains("up") -> {
                SuzyAccessibilityService.performScroll(down = false)
                "Screen upar scroll kar di hai"
            }
            key.contains("home") -> {
                SuzyAccessibilityService.performHome()
                "Home screen par aa gaye hain"
            }
            key.contains("back") -> {
                SuzyAccessibilityService.performBack()
                "Back button press kar diya hai"
            }
            key.contains("recent") -> {
                SuzyAccessibilityService.performRecents()
                "Recent apps khol diye hain"
            }
            key.contains("quick") -> {
                SuzyAccessibilityService.performOpenQuickSettings()
                "Quick Settings panel khol diya hai"
            }
            key.contains("click") && textTarget.isNotBlank() -> {
                val ok = SuzyAccessibilityService.clickNodeByText(textTarget)
                if (ok) "'$textTarget' par click kar diya hai" else "'$textTarget' button screen par nahi mila"
            }
            else -> "Accessibility action '$action' executed"
        }
    }

    fun getBatteryTelemetry(): BatteryTelemetry {
        return try {
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val status = context.registerReceiver(null, ifilter)
            val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 75
            val chargePlug = status?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = chargePlug == BatteryManager.BATTERY_STATUS_CHARGING ||
                chargePlug == BatteryManager.BATTERY_STATUS_FULL
            val tempTenths = status?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320) ?: 320
            BatteryTelemetry(pct, charging, tempTenths / 10f)
        } catch (_: Exception) {
            BatteryTelemetry(75, false, 32.0f)
        }
    }

    suspend fun measureGeminiPingMs(): Int = withContext(Dispatchers.IO) {
        try {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress("generativelanguage.googleapis.com", 443), 3000)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        } catch (_: Exception) {
            -1
        }
    }

    fun resolveKnownPackage(appQuery: String): String? {
        val clean = appQuery.trim().lowercase(Locale.US)
        knownAppPackages[clean]?.let { return it }
        for ((k, pkg) in knownAppPackages) {
            if (clean.contains(k)) return pkg
        }
        return null
    }

    fun findInstalledPackageByName(appQuery: String): Pair<String, String>? {
        val clean = appQuery.trim().lowercase(Locale.US)
        if (clean.isBlank()) return null
        val knownPkg = resolveKnownPackage(clean)
        return try {
            val pm = context.packageManager
            if (knownPkg != null) {
                try {
                    val info = pm.getApplicationInfo(knownPkg, 0)
                    val label = pm.getApplicationLabel(info)?.toString().orEmpty().ifBlank { appQuery }
                    return knownPkg to label
                } catch (_: Exception) {
                }
            }
            val apps = pm.getInstalledApplications(0)
            var bestMatch: Pair<String, String>? = null
            for (info in apps) {
                val label = pm.getApplicationLabel(info)?.toString().orEmpty()
                val labelLower = label.lowercase(Locale.US)
                val pkgLower = info.packageName.lowercase(Locale.US)
                if (labelLower == clean || pkgLower == clean) {
                    return info.packageName to label
                }
                if (bestMatch == null && (labelLower.contains(clean) || pkgLower.contains(clean))) {
                    bestMatch = info.packageName to label
                }
            }
            bestMatch
        } catch (_: Exception) {
            null
        }
    }

    fun openPlayStoreHome(): String {
        return try {
            val launch = context.packageManager.getLaunchIntentForPackage("com.android.vending")
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                "Google Play Store open kar diya gaya hai"
            } else {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                "Play Store web open kar diya gaya hai"
            }
        } catch (e: Exception) {
            "Play Store open error: ${e.message}"
        }
    }

    fun openAppByName(appName: String): String {
        val clean = appName.trim()
        if (clean.equals("play store", true) || clean.equals("google play store", true) || clean.equals("playstore", true)) {
            return openPlayStoreHome()
        }
        val found = findInstalledPackageByName(clean)
            ?: return "'$clean' phone mein installed nahi mila"
        val (pkg, label) = found
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                ?: return "'$label' ko launch nahi kiya ja sakta"
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            "$label open kar diya gaya hai"
        } catch (e: Exception) {
            "App open error: ${e.message}"
        }
    }

    fun installAppFromPlayStore(appName: String): String {
        val clean = appName.trim()
        if (clean.isBlank()) return "App ka naam batayein"
        val knownPkg = resolveKnownPackage(clean)
        return try {
            val marketUri = if (knownPkg != null) {
                Uri.parse("market://details?id=$knownPkg")
            } else {
                Uri.parse("market://search?q=${Uri.encode(clean)}&c=apps")
            }
            val intent = Intent(Intent.ACTION_VIEW, marketUri).apply {
                setPackage("com.android.vending")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                val fallbackUri = Uri.parse("market://search?q=${Uri.encode(clean)}&c=apps")
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                } catch (_: Exception) {
                    val webUri = Uri.parse("https://play.google.com/store/search?q=${Uri.encode(clean)}&c=apps")
                    context.startActivity(Intent(Intent.ACTION_VIEW, webUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }
            if (SuzyAccessibilityService.isConnected()) {
                SuzyAccessibilityService.autoClickSequence(
                    keywords = listOf("Install", "Update"),
                    labelForLog = "Play Store Install $clean",
                    maxAttempts = 5,
                    intervalMs = 950L,
                    expectedPackageKeyword = "vending"
                )
                "Play Store par '$clean' khol kar Install trigger kar diya gaya hai"
            } else {
                "Play Store par '$clean' khol diya hai (Auto-Install tap ke liye Accessibility Service ON karein)"
            }
        } catch (e: Exception) {
            "Play Store error: ${e.message}"
        }
    }

    /**
     * Autonomous Install + Wait + Auto-Open Workflow:
     * Opens Play Store, triggers Install click, watches PackageManager up to 90s,
     * and launches the app automatically the moment installation finishes.
     */
    suspend fun installWaitAndOpenApp(
        appName: String,
        onProgress: (String) -> Unit
    ): String {
        val clean = appName.trim()
        if (clean.isBlank()) return "App ka naam batayein"

        // If already installed, open immediately!
        val already = findInstalledPackageByName(clean)
        if (already != null) {
            onProgress("$clean pehle se installed hai — open kar raha hoon...")
            return openAppByName(clean)
        }

        val launchMsg = installAppFromPlayStore(clean)
        onProgress("$launchMsg — download & install complete hone ka wait kar raha hoon...")

        val maxSeconds = 90
        for (sec in 1..maxSeconds) {
            delay(1000L)
            val installedNow = findInstalledPackageByName(clean)
            if (installedNow != null) {
                delay(700L)
                val openRes = openAppByName(clean)
                return "$clean download & install complete (${sec}s) -> $openRes"
            }
            if (sec % 5 == 0) {
                onProgress("Agent: Waiting for '$clean' to finish installing (${sec}s/${maxSeconds}s)...")
                if (SuzyAccessibilityService.isConnected()) {
                    SuzyAccessibilityService.clickNodeByText("Install")
                }
            }
        }
        return "Play Store par '$clean' install start ho gaya hai (90s timeout — download complete hone par aap 'Open $clean' bol sakte hain)"
    }

    fun uninstallAppByName(appName: String): String {
        val found = findInstalledPackageByName(appName)
            ?: return "'$appName' phone mein installed nahi mila"
        val (pkg, label) = found
        if (pkg == context.packageName) return "Suzy AI ko khud uninstall nahi kar sakte"
        return try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            if (SuzyAccessibilityService.isConnected()) {
                SuzyAccessibilityService.autoClickSequence(
                    keywords = listOf("OK", "Uninstall"),
                    labelForLog = "Uninstall $label",
                    maxAttempts = 4,
                    intervalMs = 750L,
                    expectedPackageKeyword = "packageinstaller"
                )
                "'$label' uninstall karne ka command & confirmation trigger kar diya gaya hai"
            } else {
                "'$label' ka official Android uninstall prompt khol diya hai"
            }
        } catch (e: Exception) {
            "Uninstall error: ${e.message}"
        }
    }

    fun cleanYouTubeQuery(raw: String): String {
        val cleaned = raw
            .replace(Regex("(?i)(?:youtube_search_play|browser_search|maps_search):"), " ")
            .substringBefore("|")
            .replace(Regex("(यूट्यूब|सर्च करो|सर्च कर|सर्च|प्ले करो|प्ले|खोलो|चलाओ|चला दो|बजाओ|बजा दो|लगाओ|लगा दो|करो|कर दो|कोई|एक|पर|में|पे|उसमें|उसपर|सुजी|सूजी)"), " ")
            .replace(Regex("(?i)\\b(suji|suzy|vikram|youtube par|youtube pe|youtube mein|youtube me|youtube|yt|open karo|open|kholo|khol do|search karo|search kar|search|khojo|dhundo|play karo|play|chalao|chala do|bajao|baja do|lagao|laga do|dikhao|sunao|karo|kar do|please|par|pe|mein|me|us par|uspar|usme|us mein|wahan|koi|ek|achha|accha|badhiya|badiya|sa|si)\\b"), " ")
            .replace(Regex("[।,.!?\"':|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return when (cleaned.lowercase(Locale.US)) {
            "song", "songs", "gaana", "gana", "ganna", "music", "सॉन्ग", "सॉन्ग्स", "गाना", "गाने", "म्यूजिक" -> "trending hindi songs"
            "video", "videos", "वीडियो" -> "trending videos"
            else -> cleaned
        }
    }

    fun searchAndPlayOnYouTube(rawQuery: String, autoPlay: Boolean = false): String {
        val cleanQuery = cleanYouTubeQuery(rawQuery)
        val ytPackage = "com.google.android.youtube"
        val hasYouTubeApp = try {
            context.packageManager.getPackageInfo(ytPackage, 0)
            true
        } catch (_: Exception) {
            false
        }

        if (cleanQuery.isBlank()) {
            return if (hasYouTubeApp) {
                try {
                    val launch = context.packageManager.getLaunchIntentForPackage(ytPackage)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                        "YouTube app open kar diya gaya hai"
                    } else {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                        "YouTube open kar diya gaya hai"
                    }
                } catch (e: Exception) {
                    "YouTube open error: ${e.message}"
                }
            } else {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                    "YouTube web open kar diya gaya hai"
                } catch (e: Exception) {
                    "YouTube open error: ${e.message}"
                }
            }
        }

        // 1. If user asked to PLAY a song directly on YouTube, try official Android Media Play From Search first!
        if (autoPlay && hasYouTubeApp) {
            try {
                val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(ytPackage)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    putExtra(SearchManager.QUERY, cleanQuery)
                    putExtra("query", cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                context.startActivity(playIntent)
                if (SuzyAccessibilityService.isConnected()) {
                    SuzyAccessibilityService.clickFirstYouTubeVideo(delayMs = 2400L)
                }
                return "YouTube par '$cleanQuery' search aur play kar diya gaya hai"
            } catch (_: Exception) {
            }
        }

        // 2. Official Android YouTube Native App Search Intent (Opens YouTube App DIRECTLY on Search Results!)
        if (hasYouTubeApp) {
            try {
                val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                    setPackage(ytPackage)
                    putExtra(SearchManager.QUERY, cleanQuery)
                    putExtra("query", cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                context.startActivity(searchIntent)
                if (autoPlay && SuzyAccessibilityService.isConnected()) {
                    SuzyAccessibilityService.clickFirstYouTubeVideo(delayMs = 2300L)
                }
                return if (autoPlay) "YouTube par '$cleanQuery' search karke play trigger kar diya gaya hai"
                else "YouTube par '$cleanQuery' search kar diya gaya hai"
            } catch (_: Exception) {
            }

            // 3. Direct YouTube Deep Link targeted at YouTube package
            try {
                val deepUri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}")
                val ytView = Intent(Intent.ACTION_VIEW, deepUri).apply {
                    setPackage(ytPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(ytView)
                if (autoPlay && SuzyAccessibilityService.isConnected()) {
                    SuzyAccessibilityService.clickFirstYouTubeVideo(delayMs = 2400L)
                }
                return "YouTube app par '$cleanQuery' search results khol diye gaye hain"
            } catch (_: Exception) {
            }
        }

        // 4. Universal Browser Fallback
        return try {
            val webUri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}")
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            "YouTube par '$cleanQuery' search khol diya gaya hai"
        } catch (e: Exception) {
            "YouTube search error: ${e.message}"
        }
    }

    fun searchInBrowser(query: String): String {
        val clean = query.trim()
        if (clean.isBlank()) return "Search query batayein"
        return try {
            val uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(clean)}")
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            "Google par '$clean' search kar diya gaya hai"
        } catch (e: Exception) {
            "Browser search error: ${e.message}"
        }
    }

    fun searchOnMaps(query: String): String {
        val clean = query.trim()
        if (clean.isBlank()) return openAppByName("Google Maps")
        return try {
            val uri = Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            }
            "Google Maps par '$clean' search kar diya gaya hai"
        } catch (e: Exception) {
            "Maps search error: ${e.message}"
        }
    }

    fun setSystemAlarm(hour24: Int, minute: Int, label: String = "Suzy Alarm"): String {
        val h = hour24.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, h)
                putExtra(AlarmClock.EXTRA_MINUTES, m)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Suzy Alarm" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            String.format(Locale.US, "Alarm %02d:%02d (%s) set kar diya gaya hai", h, m, label)
        } catch (e: Exception) {
            "Alarm set error: ${e.message}"
        }
    }

    fun openCamera(): String {
        return try {
            val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Camera open kar diya gaya hai"
        } catch (e: Exception) {
            "Camera open error: ${e.message}"
        }
    }

    fun executeTool(name: String, args: JSONObject): String {
        val toolName = name.lowercase().trim()
        return when (toolName) {
            "control_flashlight", "toggle_flashlight" -> {
                val enable = if (args.has("enable")) args.optBoolean("enable", true) else !isTorchOn
                toggleFlashlight(enable)
            }
            "control_dnd_mode", "toggle_dnd" -> {
                val enable = args.optBoolean("enable", true)
                val level = args.optString("level", "PRIORITY")
                setDndMode(enable, level)
            }
            "control_connectivity" -> {
                val target = args.optString("target", "wifi")
                val state = args.optString("state", "toggle")
                controlConnectivity(target, state)
            }
            "control_volume_brightness" -> {
                val setting = args.optString("setting", "brightness").lowercase()
                val percent = args.optInt("percent", 60)
                if (setting.contains("bright")) {
                    setBrightnessPercent(percent)
                } else if (setting.contains("rotate")) {
                    setAutoRotate(percent > 0)
                } else {
                    setVolumePercent(setting, percent)
                }
            }
            "accessibility_action" -> {
                val action = args.optString("action", "lock_screen")
                val targetText = args.optString("target_text", "")
                performAccessibilityAction(action, targetText)
            }
            "get_battery_status" -> {
                val bat = getBatteryTelemetry()
                "Battery ${bat.percent}%, ${if (bat.isCharging) "Charging" else "Discharging"}, Temp ${bat.tempCelsius}°C"
            }
            "youtube_search_and_play", "open_youtube_or_url" -> {
                val query = args.optString("query", "")
                val autoPlay = args.optBoolean("auto_play", false)
                if (query.startsWith("http", ignoreCase = true)) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(query)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                        "Opened $query"
                    } catch (e: Exception) {
                        "Failed to open URL: ${e.message}"
                    }
                } else {
                    searchAndPlayOnYouTube(query, autoPlay)
                }
            }
            "search_web_browser" -> {
                searchInBrowser(args.optString("query", ""))
            }
            "search_maps" -> {
                searchOnMaps(args.optString("query", ""))
            }
            "set_alarm" -> {
                setSystemAlarm(
                    args.optInt("hour", 7),
                    args.optInt("minute", 0),
                    args.optString("label", "Suzy Alarm")
                )
            }
            "control_app" -> {
                val action = args.optString("action", "open").lowercase().trim()
                val appName = args.optString("app_name", "").trim()
                when {
                    action.contains("install") || action.contains("download") -> installAppFromPlayStore(appName)
                    action.contains("uninstall") || action.contains("delete") || action.contains("remove") -> uninstallAppByName(appName)
                    else -> openAppByName(appName)
                }
            }
            "open_camera" -> openCamera()
            else -> "Executed $name"
        }
    }
}
