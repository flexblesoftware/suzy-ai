package com.suzy.ai.tools

data class RegisteredToolSpec(
    val name: String,
    val description: String,
    val requiredPermissions: List<String>,
    val riskLevel: String, // LOW, MEDIUM, HIGH
    val requiresConfirmation: Boolean,
    val verificationMethod: String
)

object ToolRegistry {
    val allTools: List<RegisteredToolSpec> = listOf(
        RegisteredToolSpec(
            name = "control_flashlight",
            description = "Toggle rear camera flashlight ON or OFF",
            requiredPermissions = listOf("CAMERA"),
            riskLevel = "LOW",
            requiresConfirmation = false,
            verificationMethod = "CameraManager.setTorchMode + torch state flag"
        ),
        RegisteredToolSpec(
            name = "control_dnd_mode",
            description = "Enable or disable Android Do Not Disturb mode",
            requiredPermissions = listOf("ACCESS_NOTIFICATION_POLICY"),
            riskLevel = "MEDIUM",
            requiresConfirmation = false,
            verificationMethod = "NotificationManager.currentInterruptionFilter"
        ),
        RegisteredToolSpec(
            name = "control_connectivity",
            description = "Toggle or open Wi-Fi, Mobile Data, Hotspot, Bluetooth, Airplane, Location",
            requiredPermissions = listOf("ACCESSIBILITY_SERVICE (optional for Quick Settings)"),
            riskLevel = "MEDIUM",
            requiresConfirmation = false,
            verificationMethod = "Settings panel launch or Accessibility Quick Settings tile action"
        ),
        RegisteredToolSpec(
            name = "control_volume_brightness",
            description = "Adjust system screen brightness, auto-rotate, or audio stream volume",
            requiredPermissions = listOf("WRITE_SETTINGS (for brightness/rotate)"),
            riskLevel = "LOW",
            requiresConfirmation = false,
            verificationMethod = "Settings.System / AudioManager stream readback"
        ),
        RegisteredToolSpec(
            name = "accessibility_action",
            description = "Perform user-authorized global gestures (lock screen, screenshot, scroll, back, home)",
            requiredPermissions = listOf("BIND_ACCESSIBILITY_SERVICE"),
            riskLevel = "HIGH",
            requiresConfirmation = false,
            verificationMethod = "AccessibilityService.performGlobalAction boolean result"
        ),
        RegisteredToolSpec(
            name = "control_app",
            description = "Open installed app, search Play Store for install, or launch official uninstall prompt",
            requiredPermissions = listOf("QUERY_ALL_PACKAGES", "REQUEST_DELETE_PACKAGES"),
            riskLevel = "HIGH",
            requiresConfirmation = true,
            verificationMethod = "PackageManager launch intent / Play Store URI / ACTION_DELETE"
        ),
        RegisteredToolSpec(
            name = "execute_jarvis_macro_chain",
            description = "Execute multi-step workflow pipeline sequentially with safe cooldowns",
            requiredPermissions = listOf("Depends on step tools"),
            riskLevel = "MEDIUM",
            requiresConfirmation = false,
            verificationMethod = "Step-by-step outcome aggregation"
        ),
        RegisteredToolSpec(
            name = "web_search",
            description = "Search live web via DuckDuckGo (free), Tavily, or Serper with source URLs",
            requiredPermissions = listOf("INTERNET"),
            riskLevel = "LOW",
            requiresConfirmation = false,
            verificationMethod = "HTTP status + non-empty URL-validated results + cache TTL"
        ),
        RegisteredToolSpec(
            name = "get_current_location",
            description = "Foreground on-demand GPS/Network location & reverse geocoding",
            requiredPermissions = listOf("ACCESS_FINE_LOCATION or ACCESS_COARSE_LOCATION"),
            riskLevel = "MEDIUM",
            requiresConfirmation = false,
            verificationMethod = "LocationManager provider check + accuracy & timestamp readback"
        ),
        RegisteredToolSpec(
            name = "get_battery_status",
            description = "Read battery level, charging state, and temperature",
            requiredPermissions = emptyList(),
            riskLevel = "LOW",
            requiresConfirmation = false,
            verificationMethod = "ACTION_BATTERY_CHANGED sticky broadcast"
        )
    )
}
