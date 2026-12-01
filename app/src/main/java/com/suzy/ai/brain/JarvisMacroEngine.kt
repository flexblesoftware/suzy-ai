package com.suzy.ai.brain

import com.suzy.ai.data.AutomationRuleItem
import java.util.Locale

data class JarvisProtocolPreset(
    val id: String,
    val title: String,
    val triggerPhrases: List<String>,
    val description: String,
    val commandSteps: List<String>
)

object JarvisMacroEngine {

    val builtInProtocols: List<JarvisProtocolPreset> = listOf(
        JarvisProtocolPreset(
            id = "morning_protocol",
            title = "Morning Jarvis Protocol",
            triggerPhrases = listOf("good morning", "morning mode", "subah ho gayi", "morning protocol"),
            description = "DND Off • Brightness 75% • Volume 80% • Arc Reactor • Boss Briefing",
            commandSteps = listOf(
                "dnd off karo",
                "brightness 75% karo",
                "media volume 80% karo",
                "arc reactor lagao",
                "cyberpunk theme lagao",
                "boss briefing do"
            )
        ),
        JarvisProtocolPreset(
            id = "night_sleep_protocol",
            title = "Night Sleep Sanctuary",
            triggerPhrases = listOf("night mode", "sleep mode", "good night", "sone ja raha", "raat mode"),
            description = "DND On • Brightness 10% • AMOLED • Naina Persona • 30m Sleep Timer",
            commandSteps = listOf(
                "dnd on karo",
                "brightness 10% karo",
                "amoled theme lagao",
                "breathing halo lagao",
                "naina persona lagao",
                "30 min timer lagao"
            )
        ),
        JarvisProtocolPreset(
            id = "focus_study_protocol",
            title = "Deep Focus & Coding Mode",
            triggerPhrases = listOf("focus mode", "study mode", "coding mode", "kaam karna hai", "work mode"),
            description = "DND On • Brightness 55% • Tara Tech Persona • Quantum Rings • 25m Timer",
            commandSteps = listOf(
                "dnd on karo",
                "brightness 55% karo",
                "tara persona lagao",
                "quantum rings lagao",
                "25 min timer lagao"
            )
        ),
        JarvisProtocolPreset(
            id = "hero_entry_protocol",
            title = "South Hero Mass Entry",
            triggerPhrases = listOf("hero entry", "mass mode", "vikram mode", "hero protocol"),
            description = "Vikram Hero Persona • Solar Eclipse ORB • Volume 100% • Brightness 90%",
            commandSteps = listOf(
                "vikram persona lagao",
                "solar eclipse lagao",
                "media volume 100% karo",
                "brightness 90% karo"
            )
        ),
        JarvisProtocolPreset(
            id = "meeting_silent_protocol",
            title = "Meeting & Office Silent",
            triggerPhrases = listOf("meeting mode", "office mode", "class mode", "silent protocol"),
            description = "DND On • Phone Silent • Brightness 40% • Zen Minimal UI",
            commandSteps = listOf(
                "dnd on karo",
                "phone silent karo",
                "brightness 40% karo",
                "zen mode on karo"
            )
        ),
        JarvisProtocolPreset(
            id = "driving_protocol",
            title = "Driving & Ride HUD",
            triggerPhrases = listOf("driving mode", "car mode", "bike mode", "drive protocol"),
            description = "Volume 100% • Brightness 85% • Auto-Rotate On • Arc Reactor",
            commandSteps = listOf(
                "media volume 100% karo",
                "brightness 85% karo",
                "auto rotate on karo",
                "arc reactor lagao"
            )
        ),
        JarvisProtocolPreset(
            id = "battery_saver_protocol",
            title = "Ultra Battery Saver",
            triggerPhrases = listOf("battery saver", "power save", "battery kam hai", "low power mode"),
            description = "Brightness 15% • Pure AMOLED Black • Auto-Rotate Off • Zen Mode",
            commandSteps = listOf(
                "brightness 15% karo",
                "amoled theme lagao",
                "auto rotate off karo",
                "zen mode on karo"
            )
        ),
        JarvisProtocolPreset(
            id = "emergency_torch_protocol",
            title = "Dark Room Emergency",
            triggerPhrases = listOf("dark room", "andhera hai", "emergency light", "panic protocol"),
            description = "Flashlight On • Brightness 100% • Volume 100%",
            commandSteps = listOf(
                "flashlight on karo",
                "brightness 100% karo",
                "media volume 100% karo"
            )
        )
    )

    fun expandToExecutableSteps(
        rawCommand: String,
        customRules: List<AutomationRuleItem>
    ): Pair<String?, List<String>> {
        val clean = OmniCommandRouter.normalizeHindiAndHinglish(rawCommand)
        if (clean.isBlank()) return null to emptyList()
        val lower = clean.lowercase(Locale.US)

        for (rule in customRules) {
            if (!rule.enabled) continue
            val trig = rule.triggerPhrase.trim().lowercase(Locale.US)
            if (trig.isNotBlank() && lower.contains(trig)) {
                val expanded = splitNaturalChain(rule.actionSummary)
                if (expanded.isNotEmpty()) {
                    return rule.triggerPhrase to expanded
                }
            }
        }

        for (preset in builtInProtocols) {
            if (preset.triggerPhrases.any { lower.contains(it) }) {
                return preset.title to preset.commandSteps
            }
        }

        return null to splitNaturalChain(clean)
    }

    fun splitNaturalChain(input: String): List<String> {
        val norm = OmniCommandRouter.normalizeHindiAndHinglish(input)
        // Step 1: Split on explicit Hindi/Hinglish/English conjunctions & punctuation
        val primaryParts = norm
            .split(Regex("\\s+(?:aur|and|then|phir|fir|uske baad|iske baad|saath mein|sath me|uske saath|plus)\\s+|[,;+&।]", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        // Step 2: Smart Clause-Boundary Splitter for comma-less spoken multi-task commands
        // e.g. "flashlight on karo brightness 70% karo youtube kholo kesariya song search karo"
        val verbTerminators = Regex(
            "(?<=\\b(?:karo|kar do|kholo|khol do|lagao|laga do|bajao|chalao|dikhao|bhejo|bhej do|le lo|set karo))\\s+(?=[a-zA-Z0-9])",
            RegexOption.IGNORE_CASE
        )
        val expandedParts = mutableListOf<String>()
        for (part in primaryParts) {
            val subParts = part.split(verbTerminators).map { it.trim() }.filter { it.isNotBlank() }
            expandedParts.addAll(subParts)
        }
        return OmniCommandRouter.prepareSmartAgentPipeline(expandedParts)
    }

    fun requiresAccessibilityCooldown(step: String): Boolean {
        val l = step.lowercase(Locale.US)
        return l.contains("mobile data") ||
            l.contains("data on") || l.contains("data off") || l.contains("data toggle") ||
            l.contains("hotspot") ||
            l.contains("wifi") || l.contains("wi-fi") ||
            l.contains("bluetooth") ||
            l.contains("airplane") || l.contains("flight mode") ||
            l.contains("location") || l.contains("gps") ||
            l.contains("screenshot") || l.contains("scroll") ||
            l.contains("install") || l.contains("download") ||
            l.contains("uninstall") || l.contains("delete") || l.contains("youtube") || l.contains("maps") || l.contains("browser_search")
    }
}
