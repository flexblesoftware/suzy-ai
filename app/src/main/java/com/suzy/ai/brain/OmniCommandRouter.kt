package com.suzy.ai.brain

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import com.suzy.ai.data.SuzyCatalog
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.tools.SuzyTools
import java.util.Locale

data class PendingConfirmationRequest(
    val id: String,
    val title: String,
    val description: String,
    val rawCommandToExecute: String,
    val riskLevel: String = "HIGH"
)

data class CommandExecutionOutcome(
    val handled: Boolean,
    val summary: String,
    val navigateToRoute: String? = null,
    val updatedSettings: SuzySettings? = null,
    val addMemoryPair: Pair<String, String>? = null,
    val addTaskTitle: String? = null,
    val addFinanceEntry: Triple<String, String, Double>? = null,
    val addShoppingItem: String? = null,
    val saveParkingText: String? = null,
    val startTimerMinutes: Int? = null,
    val toggleTorch: Boolean? = null,
    val triggerBossBriefing: Boolean = false,
    val triggerStealthLock: Boolean = false,
    val securityBlockedReason: String? = null,
    val installAndOpenAppName: String? = null,
    val pendingConfirmation: PendingConfirmationRequest? = null,
    val toggleScreenVision: Boolean? = null,
    val analyzeScreenNow: Boolean = false
)

object OmniCommandRouter {

    private val rudeKeywords = listOf(
        "pagal", "bewakoof", "idiot", "stupid", "shut up", "bakwas", "chup kar", "useless", "gadha", "hate you"
    )

    private val apologyKeywords = listOf(
        "sorry", "maaf", "galti ho gayi", "maan jao", "please maaf", "forgive"
    )

    private val hindiReplacements = listOf(
        "मीशो" to "meesho",
        "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp",
        "इंस्टाग्राम" to "instagram",
        "फेसबुक" to "facebook",
        "टेलीग्राम" to "telegram",
        "यूट्यूब" to "youtube",
        "फ्लिपकार्ट" to "flipkart",
        "अमेज़न" to "amazon",
        "अमेजन" to "amazon",
        "फोनपे" to "phonepe",
        "पेटीएम" to "paytm",
        "स्पॉटिफाई" to "spotify",
        "क्रोम" to "chrome",
        "कैमरा" to "camera",
        "प्ले स्टोर" to "play store",
        "प्लेस्टोर" to "play store",
        "डाउनलोड होने के बाद" to "after download",
        "इंस्टॉल होने के बाद" to "after install",
        "डाउनलोड" to "download",
        "इंस्टॉल" to "install",
        "अनइंस्टॉल" to "uninstall",
        "डिलीट" to "delete",
        "ओपन करो" to "open karo",
        "ओपन" to "open",
        "खोलो" to "kholo",
        "बंद करो" to "off karo",
        "चालू करो" to "on karo",
        "ऑन करो" to "on karo",
        "ऑफ करो" to "off karo",
        "उसे" to "it",
        "उसको" to "it",
        "फ्लैशलाइट" to "flashlight",
        "टॉर्च" to "torch",
        "वाईफाई" to "wifi",
        "मोबाइल डेटा" to "mobile data",
        "डेटा" to "mobile data",
        "हॉटस्पॉट" to "hotspot",
        "ब्लूटूथ" to "bluetooth",
        "स्क्रीनशॉट" to "screenshot",
        "लॉक स्क्रीन" to "lock screen",
        "ब्राइटनेस" to "brightness",
        "वॉल्यूम" to "volume",
        "आवाज़" to "volume",
        "आवाज" to "volume",
        "साउंड" to "volume",
        "जलाओ" to "on karo",
        "बुझाओ" to "off karo",
        "बढ़ाओ" to "up",
        "कम करो" to "down",
        "घटाओ" to "down",
        "कॉल लगाओ" to "call",
        "मैसेज भेजो" to "whatsapp",
        "व्हाट्सएप पर" to "whatsapp",
        "टाइमर" to "timer",
        "ऐप" to "app",
        "सर्च करो" to "search karo",
        "सर्च कर" to "search karo",
        "सर्च" to "search",
        "खोजो" to "search karo",
        "ढूंढो" to "search karo",
        "सॉन्ग्स" to "songs",
        "सॉन्ग" to "song",
        "गाना" to "song",
        "गाने" to "songs",
        "म्यूजिक" to "music",
        "वीडियो" to "video",
        "बजा दो" to "play karo",
        "बजाओ" to "play karo",
        "चला दो" to "play karo",
        "चलाओ" to "play karo",
        "प्ले करो" to "play karo",
        "प्ले" to "play",
        "लगा दो" to "lagao",
        "लगाओ" to "lagao",
        "दिखाओ" to "dikhao",
        "गूगल मैप्स" to "google maps",
        "मैप्स" to "maps",
        "गूगल" to "google",
        "अलार्म" to "alarm",
        "फ्लोटिंग" to "floating",
        "उसमें" to "usme",
        "उसपर" to "uspar",
        "उस पर" to "us par",
        "वहां" to "wahan",
        "साथ में" to "aur",
        "इसके बाद" to "then",
        "और" to "aur",
        "फिर" to "then",
        "उसके बाद" to "then",
        "कोई" to "koi",
        "अच्छा" to "achha",
        "बढ़िया" to "badhiya",
        "नया" to "new",
        "ट्रेंडिंग" to "trending",
        "पर" to "par",
        "में" to "mein",
        "पे" to "pe"
    )

    fun normalizeHindiAndHinglish(raw: String): String {
        var out = raw.trim()
        for ((hi, en) in hindiReplacements) {
            out = out.replace(hi, " $en ")
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Pre-processes a multi-step command sequence:
     * 1. Normalizes Hindi/Devanagari & Hinglish tokens.
     * 2. Resolves pronouns ("it", "use", "usko", "that app") across consecutive steps.
     * 3. Combines "install <app>" + "after download open it" into a single atomic
     *    "install_and_open:<app>" step so the Agent actually waits for installation before opening!
     */
    fun prepareSmartAgentPipeline(rawSteps: List<String>): List<String> {
        val normalized = rawSteps.map { normalizeHindiAndHinglish(it) }.filter { it.isNotBlank() }
        val resolved = mutableListOf<String>()
        var lastTargetApp: String? = null
        var lastActiveContext: String? = null // "youtube", "maps", "browser", "play_store"

        for (step in normalized) {
            val l = step.lowercase(Locale.US)
            if (l.startsWith("youtube_search_play:") ||
                l.startsWith("browser_search:") ||
                l.startsWith("maps_search:") ||
                l.startsWith("install_and_open:")
            ) {
                resolved.add(step)
                continue
            }

            if (l.contains("youtube") || l.contains("yt ")) lastActiveContext = "youtube"
            else if (l.contains("maps") || l.contains("google maps")) lastActiveContext = "maps"
            else if (l.contains("chrome") || l.contains("google")) lastActiveContext = "browser"
            else if (l.contains("play store") || l.contains("playstore")) lastActiveContext = "play_store"

            val extractedApp = extractAppEntity(step)
            if (extractedApp != null && !isPronounToken(extractedApp) && !extractedApp.equals("play store", true) && !extractedApp.equals("youtube", true)) {
                lastTargetApp = extractedApp
            }

            var currentStep = step
            if (lastTargetApp != null && containsAppPronoun(l)) {
                currentStep = currentStep
                    .replace(Regex("\\b(it|use|usko|that app|woh app|this app)\\b", RegexOption.IGNORE_CASE), lastTargetApp)
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }

            val currLower = currentStep.lowercase(Locale.US)

            // MERGE 1: Previous step opened YouTube, and current step searches/plays a song/video (with or without repeating "youtube"!)
            val currIsSearchOrPlay = currLower.contains("search") || currLower.contains("play") ||
                currLower.contains("chalao") || currLower.contains("bajao") || currLower.contains("song") ||
                currLower.contains("video") || currLower.contains("music") || currLower.contains("dikhao")
            val currWantsAutoPlay = currLower.contains("play") || currLower.contains("chalao") ||
                currLower.contains("bajao") || currLower.contains("sunao")

            if (resolved.isNotEmpty()) {
                val prevLower = resolved.last().lowercase(Locale.US)
                val prevIsPureYouTubeOpen = prevLower.contains("youtube") &&
                    !prevLower.startsWith("youtube_search_play:") &&
                    !prevLower.contains("search") &&
                    extractYouTubeQueryStatic(prevLower).isBlank()

                if (prevIsPureYouTubeOpen && (currLower.contains("youtube") || lastActiveContext == "youtube") && currIsSearchOrPlay) {
                    val q = extractYouTubeQueryStatic(currentStep)
                    if (q.isNotBlank()) {
                        resolved[resolved.lastIndex] = "youtube_search_play:$q|$currWantsAutoPlay"
                        continue
                    }
                }

                // MERGE 2: Previous step opened Google/Chrome, current step searches something
                val prevIsBrowserOpen = (prevLower.contains("chrome") || prevLower.contains("google")) &&
                    !prevLower.contains("maps") && !prevLower.contains("play") && !prevLower.contains("search")
                if (prevIsBrowserOpen && (currLower.contains("search") || currLower.contains("usme") || currLower.contains("uspar"))) {
                    val q = extractGenericSearchQuery(currentStep)
                    if (q.isNotBlank()) {
                        resolved[resolved.lastIndex] = "browser_search:$q"
                        continue
                    }
                }

                // MERGE 3: Previous step opened Maps, current step searches a place
                val prevIsMapsOpen = prevLower.contains("maps") && !prevLower.contains("search")
                if (prevIsMapsOpen && (currLower.contains("search") || currLower.contains("dikhao") || currLower.contains("usme") || currLower.contains("uspar"))) {
                    val q = extractGenericSearchQuery(currentStep)
                    if (q.isNotBlank()) {
                        resolved[resolved.lastIndex] = "maps_search:$q"
                        continue
                    }
                }

                // MERGE 4: Previous step was installing <lastTargetApp>, current step opens <lastTargetApp>
                if (lastTargetApp != null) {
                    val prevIsInstall = (prevLower.contains("download") || prevLower.contains("install")) &&
                        prevLower.contains(lastTargetApp.lowercase(Locale.US))
                    val currIsOpen = (currLower.contains("open") || currLower.contains("kholo") || currLower.contains("chalao")) &&
                        currLower.contains(lastTargetApp.lowercase(Locale.US))
                    if (prevIsInstall && currIsOpen) {
                        resolved[resolved.lastIndex] = "install_and_open:$lastTargetApp"
                        continue
                    }
                }
            }

            // Direct single-segment YouTube search/play normalization
            if (currLower.contains("youtube") && currIsSearchOrPlay) {
                val q = extractYouTubeQueryStatic(currentStep)
                if (q.isNotBlank()) {
                    resolved.add("youtube_search_play:$q|$currWantsAutoPlay")
                    continue
                }
            }

            resolved.add(currentStep)
        }
        return resolved
    }

    private fun extractYouTubeQueryStatic(step: String): String {
        return step
            .replace(Regex("(?i)(?:youtube_search_play|browser_search|maps_search):"), " ")
            .substringBefore("|")
            .replace(Regex("(?i)\\b(suji|suzy|vikram|youtube par|youtube pe|youtube mein|youtube me|youtube|yt|open karo|open|kholo|khol do|search karo|search kar|search|khojo|dhundo|play karo|play|chalao|chala do|bajao|baja do|lagao|laga do|dikhao|sunao|karo|kar do|please|par|pe|mein|me|us par|uspar|usme|us mein|wahan|koi|ek|achha|accha|badhiya|badiya|sa|si)\\b"), " ")
            .replace(Regex("[।,.!?\"':|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractGenericSearchQuery(step: String): String {
        return step
            .replace(Regex("(?i)\\b(suji|suzy|vikram|google maps|maps|chrome|google|open karo|open|kholo|search karo|search kar|search|dikhao|karo|kar do|please|par|pe|mein|me|us par|uspar|usme|us mein|wahan)\\b"), " ")
            .replace(Regex("[।,.!?\"']"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isLikelyActionableVoiceCommand(rawUtterance: String): Boolean {
        val l = normalizeHindiAndHinglish(rawUtterance).lowercase(Locale.US)
        if (l.length < 2) return false
        val triggers = listOf(
            "youtube", "flashlight", "torch", "flash", "dnd", "do not disturb",
            "brightness", "volume", "awaz", "sound", "wifi", "wi-fi",
            "mobile data", "data ", "hotspot", "bluetooth", "screenshot",
            "lock screen", "lock phone", "timer", "alarm", "play store",
            "download", "install", "uninstall", "delete ", "whatsapp", "call ",
            "open ", "kholo", "chalao", "bajao", "play ", "search ", "maps",
            "chrome", "google", "floating orb", "screen dekho", "watch screen",
            "scroll down", "scroll up", "go home", "go back", "recent", "camera",
            "persona", "orb", "theme", "zen mode", "boss briefing", "yaad rakh",
            "udhaar", "rupaye", "kharcha", "silent mode"
        )
        return triggers.any { l.contains(it) }
    }

    private fun isPronounToken(token: String): Boolean {
        val t = token.trim().lowercase(Locale.US)
        return t in setOf("it", "use", "usko", "that", "this", "woh", "app")
    }

    private fun containsAppPronoun(lower: String): Boolean {
        return Regex("\\b(it|use|usko|that app|woh app|this app)\\b").containsMatchIn(lower)
    }

    private fun extractAppEntity(step: String): String? {
        val cleaned = step
            .replace(Regex("(?i)\\b(suji|suzy|vikram|play store se|playstore se|play store|playstore|after download|after install|download hone ke baad|install hone ke baad|app|download karo|download kar|download|install karo|install kar|install|uninstall karo|uninstall kar|uninstall|delete karo|delete kar|delete|open karo|open kar|open|kholo|khol do|chalao|karo|kar do|please|confirm|confirmed)\\b"), " ")
            .replace(Regex("[।,.!?]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.length >= 2) cleaned else null
    }

    fun processCommandChain(
        context: Context,
        rawInput: String,
        currentSettings: SuzySettings,
        isOwnerVerified: Boolean,
        tools: SuzyTools = SuzyTools(context),
        bypassConfirmation: Boolean = false
    ): CommandExecutionOutcome {
        val text = normalizeHindiAndHinglish(rawInput)
        if (text.isBlank()) return CommandExecutionOutcome(false, "")

        val lowerText = text.lowercase(Locale.US)
        val segments = if (lowerText.startsWith("youtube_search_play:") ||
            lowerText.startsWith("browser_search:") ||
            lowerText.startsWith("maps_search:") ||
            lowerText.startsWith("install_and_open:")
        ) {
            listOf(text)
        } else {
            val rawSegments = text.split(Regex("\\s+(?:aur|and|then)\\s+|[,।]", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            prepareSmartAgentPipeline(rawSegments)
        }

        var workingSettings = currentSettings
        var settingsChanged = false
        var navRoute: String? = null
        var memPair: Pair<String, String>? = null
        var taskTitle: String? = null
        var financeTriple: Triple<String, String, Double>? = null
        var shoppingItem: String? = null
        var parkingSpot: String? = null
        var timerMins: Int? = null
        var torchState: Boolean? = null
        var bossBrief = false
        var stealthLock = false
        var blockedReason: String? = null
        var installAndOpenApp: String? = null
        var pendingConfirm: PendingConfirmationRequest? = null
        var visionToggle: Boolean? = null
        var analyzeScreen = false
        val summaries = mutableListOf<String>()

        for (seg in segments) {
            val single = evaluateSingleSegment(
                context = context,
                segment = seg,
                settings = workingSettings,
                isOwnerVerified = isOwnerVerified,
                tools = tools,
                bypassConfirmation = bypassConfirmation
            )
            if (single.handled) {
                summaries.add(single.summary)
                single.updatedSettings?.let {
                    workingSettings = it
                    settingsChanged = true
                }
                single.navigateToRoute?.let { navRoute = it }
                single.addMemoryPair?.let { memPair = it }
                single.addTaskTitle?.let { taskTitle = it }
                single.addFinanceEntry?.let { financeTriple = it }
                single.addShoppingItem?.let { shoppingItem = it }
                single.saveParkingText?.let { parkingSpot = it }
                single.startTimerMinutes?.let { timerMins = it }
                single.toggleTorch?.let { torchState = it }
                single.installAndOpenAppName?.let { installAndOpenApp = it }
                single.pendingConfirmation?.let { pendingConfirm = it }
                single.toggleScreenVision?.let { visionToggle = it }
                if (single.analyzeScreenNow) analyzeScreen = true
                if (single.triggerBossBriefing) bossBrief = true
                if (single.triggerStealthLock) stealthLock = true
                single.securityBlockedReason?.let { blockedReason = it }
            }
        }

        return CommandExecutionOutcome(
            handled = summaries.isNotEmpty(),
            summary = summaries.joinToString(" | "),
            navigateToRoute = navRoute,
            updatedSettings = if (settingsChanged) workingSettings else null,
            addMemoryPair = memPair,
            addTaskTitle = taskTitle,
            addFinanceEntry = financeTriple,
            addShoppingItem = shoppingItem,
            saveParkingText = parkingSpot,
            startTimerMinutes = timerMins,
            toggleTorch = torchState,
            triggerBossBriefing = bossBrief,
            triggerStealthLock = stealthLock,
            securityBlockedReason = blockedReason,
            installAndOpenAppName = installAndOpenApp,
            pendingConfirmation = pendingConfirm,
            toggleScreenVision = visionToggle,
            analyzeScreenNow = analyzeScreen
        )
    }

    private fun evaluateSingleSegment(
        context: Context,
        segment: String,
        settings: SuzySettings,
        isOwnerVerified: Boolean,
        tools: SuzyTools,
        bypassConfirmation: Boolean
    ): CommandExecutionOutcome {
        val norm = normalizeHindiAndHinglish(segment)
        val lower = norm.lowercase(Locale.US)

        // Special atomic combined pipelines
        if (lower.startsWith("install_and_open:")) {
            val targetApp = norm.substringAfter(":").trim()
            return CommandExecutionOutcome(
                handled = true,
                summary = "Agent Install & Auto-Open Pipeline started for $targetApp",
                installAndOpenAppName = targetApp
            )
        }
        if (lower.startsWith("youtube_search_play:")) {
            var payload = norm.substringAfter(":")
            while (payload.lowercase(Locale.US).startsWith("youtube_search_play:")) {
                payload = payload.substringAfter(":")
            }
            val query = payload.substringBefore("|").trim()
            val autoPlay = payload.substringAfterLast("|", "false").equals("true", ignoreCase = true)
            return CommandExecutionOutcome(true, tools.searchAndPlayOnYouTube(query, autoPlay))
        }
        if (lower.startsWith("browser_search:")) {
            val q = norm.substringAfter(":").trim()
            return CommandExecutionOutcome(true, tools.searchInBrowser(q))
        }
        if (lower.startsWith("maps_search:")) {
            val q = norm.substringAfter(":").trim()
            return CommandExecutionOutcome(true, tools.searchOnMaps(q))
        }

        fun checkOwnerPermission(actionName: String): CommandExecutionOutcome? {
            if (!settings.ownerModeStrict) return null
            val hasPassphrase = settings.ownerPassphrase.isNotBlank() &&
                lower.contains(settings.ownerPassphrase.lowercase(Locale.US))
            if (isOwnerVerified || hasPassphrase) return null
            return CommandExecutionOutcome(
                handled = true,
                summary = "Owner Lock: '$actionName' blocked (Passphrase/PIN required)",
                securityBlockedReason = "Strict Owner Mode blocked '$actionName'"
            )
        }

        // 0. Live Screen Vision & Neon Edge Glow Commands
        if (lower.contains("screen vision off") || lower.contains("stop watching screen") || lower.contains("screen dekhna band") || lower.contains("vision off")) {
            return CommandExecutionOutcome(
                handled = true,
                summary = "Screen Vision & Neon Edge Glow OFF",
                toggleScreenVision = false
            )
        }
        if (lower.contains("watch screen") || lower.contains("watch my screen") || lower.contains("screen dekho") ||
            lower.contains("meri screen dekho") || lower.contains("analyze screen") || lower.contains("screen analyze") ||
            lower.contains("screen par kya") || lower.contains("kya likha hai screen") || lower.contains("screen vision on")
        ) {
            return CommandExecutionOutcome(
                handled = true,
                summary = "Screen Vision & 4-Sided Neon Glow Active — Analyzing Screen...",
                toggleScreenVision = true,
                analyzeScreenNow = true
            )
        }

        // 0b. Tap / Click Any Visible Element on Screen
        if (lower.startsWith("click ") || lower.startsWith("tap ") || lower.contains("par click") || lower.contains("par tap")) {
            val target = norm
                .replace(Regex("(?i)\\b(suji|suzy|vikram|par click karo|par click|par tap karo|par tap|click on|tap on|click|tap|karo|please)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (target.isNotBlank()) {
                return CommandExecutionOutcome(true, tools.performAccessibilityAction("click_text", target))
            }
        }

        // 0c. Global OS Navigation (Home, Back, Recents, Quick Settings)
        if (lower == "go home" || lower == "home screen" || lower == "home jao") {
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("home"))
        }
        if (lower == "go back" || lower == "back karo" || lower == "peeche jao") {
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("back"))
        }
        if (lower == "recent apps" || lower == "recents" || lower == "recent kholo") {
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("recent"))
        }

        // 1. Stealth Panic Lockdown
        if (lower.contains(settings.stealthCodeword.lowercase(Locale.US)) ||
            lower.contains("stealth mode") ||
            lower.contains("panic lock")
        ) {
            return CommandExecutionOutcome(
                handled = true,
                summary = "Stealth Panic Lock Activated",
                updatedSettings = settings.copy(uiThemeSkin = "amoled", layoutMode = "zen", captionsEnabled = false),
                triggerStealthLock = true
            )
        }

        // 2. Real Flashlight / Torch Control
        if (lower.contains("flashlight") || lower.contains("torch") || lower.contains("flash light")) {
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("bujha")
            val turnOn = !turnOff
            val msg = tools.toggleFlashlight(turnOn)
            return CommandExecutionOutcome(true, msg, toggleTorch = turnOn)
        }

        // 3. Real Do Not Disturb (DND) Mode Control
        if (lower.contains("dnd") || lower.contains("do not disturb")) {
            checkOwnerPermission("DND Mode")?.let { return it }
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("hatao")
            val msg = tools.setDndMode(!turnOff)
            return CommandExecutionOutcome(true, msg)
        }

        // 4. Real Mobile Data, Hotspot, Wi-Fi, Bluetooth, Airplane, Location
        if (lower.contains("mobile data") || lower.contains("data on") || lower.contains("data off") || lower.contains("data band") || lower.contains("data chalu") || lower.contains("internet on") || lower.contains("internet off")) {
            checkOwnerPermission("Mobile Data")?.let { return it }
            return CommandExecutionOutcome(true, tools.controlConnectivity("data"))
        }
        if (lower.contains("hotspot")) {
            checkOwnerPermission("Personal Hotspot")?.let { return it }
            return CommandExecutionOutcome(true, tools.controlConnectivity("hotspot"))
        }
        if (lower.contains("wifi") || lower.contains("wi-fi")) {
            checkOwnerPermission("Wi-Fi")?.let { return it }
            return CommandExecutionOutcome(true, tools.controlConnectivity("wifi"))
        }
        if (lower.contains("bluetooth")) {
            checkOwnerPermission("Bluetooth")?.let { return it }
            return CommandExecutionOutcome(true, tools.controlConnectivity("bluetooth"))
        }
        if (lower.contains("airplane") || lower.contains("flight mode")) {
            checkOwnerPermission("Airplane Mode")?.let { return it }
            return CommandExecutionOutcome(true, tools.controlConnectivity("airplane"))
        }
        if (lower.contains("location on") || lower.contains("gps on") || lower.contains("location off")) {
            checkOwnerPermission("Location")?.let { return it }
            return CommandExecutionOutcome(true, tools.controlConnectivity("location"))
        }

        // 5. Real Accessibility Hardware & Gesture Actions
        if (lower.contains("lock screen") || lower.contains("phone lock") || lower.contains("screen lock")) {
            checkOwnerPermission("Lock Screen")?.let { return it }
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("lock_screen"))
        }
        if (lower.contains("screenshot")) {
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("screenshot"))
        }
        if (lower.contains("power menu") || lower.contains("restart menu")) {
            checkOwnerPermission("Power Menu")?.let { return it }
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("power_menu"))
        }
        if (lower.contains("scroll down") || lower.contains("neeche scroll")) {
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("scroll_down"))
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll")) {
            return CommandExecutionOutcome(true, tools.performAccessibilityAction("scroll_up"))
        }
        if (lower.startsWith("click ") || lower.contains("par click")) {
            val target = norm.replace(Regex("(?i)suji|suzy|vikram|par click karo|par click|click"), "").trim()
            if (target.isNotBlank()) {
                return CommandExecutionOutcome(true, tools.performAccessibilityAction("click_text", target))
            }
        }

        // 6. Auto-Rotate, Brightness & Volume Control
        if (lower.contains("auto rotate") || lower.contains("rotation")) {
            val enable = !lower.contains("off") && !lower.contains("band")
            return CommandExecutionOutcome(true, tools.setAutoRotate(enable))
        }
        if (lower.contains("brightness")) {
            checkOwnerPermission("Modify System Brightness")?.let { return it }
            val explicit = Regex("\\d+").find(lower)?.value?.toIntOrNull()?.coerceIn(5, 100)
            val num = explicit ?: when {
                lower.contains("full") || lower.contains("max") || lower.contains("100") -> 100
                lower.contains("up") || lower.contains("badhao") || lower.contains("zyada") || lower.contains("high") -> 85
                lower.contains("down") || lower.contains("kam") || lower.contains("low") || lower.contains("dim") -> 25
                else -> 60
            }
            return CommandExecutionOutcome(true, tools.setBrightnessPercent(num))
        }
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("sound")) {
            val explicit = Regex("\\d+").find(lower)?.value?.toIntOrNull()?.coerceIn(0, 100)
            val num = explicit ?: when {
                lower.contains("full") || lower.contains("max") -> 100
                lower.contains("mute") || lower.contains("zero") || lower.contains("band") -> 0
                lower.contains("up") || lower.contains("badhao") || lower.contains("tez") || lower.contains("high") -> 85
                lower.contains("down") || lower.contains("kam") || lower.contains("low") || lower.contains("dheeme") -> 30
                else -> 70
            }
            val stream = when {
                lower.contains("alarm") -> "alarm"
                lower.contains("ring") -> "ring"
                else -> "media"
            }
            return CommandExecutionOutcome(true, tools.setVolumePercent(stream, num))
        }
        if (lower.contains("phone silent") || lower.contains("silent mode")) {
            checkOwnerPermission("Ringer Mode")?.let { return it }
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            } catch (_: Exception) {}
            return CommandExecutionOutcome(true, "Phone Vibrate/Silent mode par set ho gaya")
        }

        // 7. Emotional Attitude / Anger & Apology Engine
        if (apologyKeywords.any { lower.contains(it) } && settings.angerLevel > 0) {
            val nextAnger = (settings.angerLevel - 45).coerceAtLeast(0)
            val nextTrust = (settings.trustScore + 3).coerceAtMost(100)
            return CommandExecutionOutcome(
                handled = true,
                summary = "Narazgi kam hui ($nextAnger%)",
                updatedSettings = settings.copy(
                    angerLevel = nextAnger,
                    trustScore = nextTrust,
                    activeMoodId = if (nextAnger == 0) "romantic" else settings.activeMoodId
                )
            )
        }
        if (rudeKeywords.any { lower.contains(it) }) {
            val boost = (35 * settings.angerSensitivity).toInt().coerceAtLeast(20)
            val nextAnger = (settings.angerLevel + boost).coerceAtMost(100)
            val nextTrust = (settings.trustScore - 5).coerceAtLeast(0)
            return CommandExecutionOutcome(
                handled = true,
                summary = "Narazgi / Gussa Meter: $nextAnger%",
                updatedSettings = settings.copy(
                    angerLevel = nextAnger,
                    trustScore = nextTrust,
                    activeMoodId = "naraz"
                )
            )
        }

        // 8. Persona Switching
        for (p in SuzyCatalog.personas) {
            val pName = p.name.lowercase(Locale.US)
            if ((lower.contains(pName) && (lower.contains("lagao") || lower.contains("switch") || lower.contains("persona") || lower.contains("ban") || lower.contains("hero"))) ||
                (p.id == "vikram" && (lower.contains("south hero") || lower.contains("male persona") || lower.contains("hero mode")))
            ) {
                return CommandExecutionOutcome(
                    handled = true,
                    summary = "Persona switched to ${p.name} (${p.voiceName})",
                    updatedSettings = settings.copy(
                        activePersonaName = p.name,
                        voiceName = p.voiceName,
                        systemPrompt = p.systemPrompt,
                        temperature = p.temperature
                    )
                )
            }
        }

        // 9. 3D ORB Style & Color Morphing
        if (lower.contains("arc reactor")) {
            return CommandExecutionOutcome(true, "ORB morphed to Arc Reactor", updatedSettings = settings.copy(orbStyle = "arc_reactor"))
        }
        if (lower.contains("quantum")) {
            return CommandExecutionOutcome(true, "ORB morphed to Quantum Rings", updatedSettings = settings.copy(orbStyle = "quantum_rings"))
        }
        if (lower.contains("eclipse") || lower.contains("solar")) {
            return CommandExecutionOutcome(true, "ORB morphed to Solar Eclipse", updatedSettings = settings.copy(orbStyle = "solar_eclipse"))
        }
        if (lower.contains("dna") || lower.contains("helix")) {
            return CommandExecutionOutcome(true, "ORB morphed to Cyber Helix", updatedSettings = settings.copy(orbStyle = "cyber_dna"))
        }
        if (lower.contains("halo") || lower.contains("breathing")) {
            return CommandExecutionOutcome(true, "ORB morphed to Breathing Halo", updatedSettings = settings.copy(orbStyle = "breathing_halo"))
        }
        if (lower.contains("plasma")) {
            return CommandExecutionOutcome(true, "ORB morphed to Plasma Sphere", updatedSettings = settings.copy(orbStyle = "plasma"))
        }

        // 10. Live UI Design & Layout Morphing
        if (lower.contains("zen mode")) {
            val enableZen = !lower.contains("band") && !lower.contains("off")
            return CommandExecutionOutcome(
                true,
                if (enableZen) "Zen ORB-Only UI Mode ON" else "Standard 5-Tab UI restored",
                updatedSettings = settings.copy(layoutMode = if (enableZen) "zen" else "standard")
            )
        }
        if (lower.contains("amoled") || lower.contains("pure black")) {
            return CommandExecutionOutcome(true, "Pure AMOLED Black theme applied", updatedSettings = settings.copy(uiThemeSkin = "amoled"))
        }
        if (lower.contains("cyberpunk")) {
            return CommandExecutionOutcome(true, "Cyberpunk Neon UI skin applied", updatedSettings = settings.copy(uiThemeSkin = "cyberpunk"))
        }

        // 11. Boss Briefing, Timer, Memory, Finance, YouTube
        if (lower.contains("boss briefing") || lower.contains("daily briefing") || lower.contains("status report")) {
            return CommandExecutionOutcome(true, "Running Owner Boss Briefing", triggerBossBriefing = true)
        }
        if (lower.contains("timer") || lower.contains("focus")) {
            val mins = Regex("\\d+").find(lower)?.value?.toIntOrNull()?.coerceIn(1, 180) ?: 25
            return CommandExecutionOutcome(true, "Started ${mins}m Focus Timer", startTimerMinutes = mins)
        }
        if (lower.contains("yaad rakh") || lower.contains("remember that") || lower.contains("save memory")) {
            val fact = norm.replace(Regex("(?i)suji|suzy|vikram|yaad rakhna|yaad rakho|remember that|save memory"), "").trim()
            if (fact.isNotBlank()) {
                return CommandExecutionOutcome(true, "Saved to Memory Vault: $fact", addMemoryPair = "Auto-Learned" to fact)
            }
        }
        if (lower.contains("udhaar") || lower.contains("rupaye") || lower.contains("kharcha")) {
            val amt = Regex("\\d+").find(lower)?.value?.toDoubleOrNull() ?: 0.0
            if (amt > 0.0) {
                val kind = if (lower.contains("udhaar")) "UDHAAR_LENA" else "EXPENSE"
                return CommandExecutionOutcome(true, "Logged ₹${amt.toInt()} in $kind", addFinanceEntry = Triple(kind, norm, amt))
            }
        }
        // Direct Phone Dialer Command (e.g. "call 9876543210")
        if ((lower.startsWith("call ") || lower.contains("par call")) && !lower.contains("history") && !lower.contains("announcer")) {
            val digits = norm.filter { it.isDigit() || it == '+' }
            if (digits.length >= 3) {
                try {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    return CommandExecutionOutcome(true, "Opened phone dialer for $digits")
                } catch (_: Exception) {}
            }
        }

        // Direct WhatsApp Message Command (e.g. "whatsapp 9876543210 Hello boss")
        if (lower.startsWith("whatsapp ") && !lower.contains("kholo") && !lower.contains("open") && !lower.contains("install") && !lower.contains("download")) {
            val rest = norm.substringAfter(" ").trim()
            val phoneDigits = rest.substringBefore(" ").filter { it.isDigit() }
            val msgText = rest.substringAfter(" ", "").trim().ifBlank { "Hello!" }
            if (phoneDigits.length >= 10) {
                val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phoneDigits&text=${Uri.encode(msgText)}")
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                    return CommandExecutionOutcome(true, "Opened WhatsApp chat for $phoneDigits")
                } catch (_: Exception) {}
            }
        }

        if (lower.contains("youtube")) {
            val autoPlay = lower.contains("play") || lower.contains("chalao") || lower.contains("bajao") || lower.contains("sunao")
            val q = extractYouTubeQueryStatic(norm)
            return CommandExecutionOutcome(true, tools.searchAndPlayOnYouTube(q, autoPlay))
        }

        if ((lower.contains("google") || lower.contains("chrome")) && lower.contains("search") && !lower.contains("play store") && !lower.contains("maps")) {
            val q = extractGenericSearchQuery(norm)
            if (q.isNotBlank()) return CommandExecutionOutcome(true, tools.searchInBrowser(q))
        }

        if (lower.contains("maps") && (lower.contains("search") || lower.contains("dikhao") || lower.contains("navigate"))) {
            val q = extractGenericSearchQuery(norm)
            if (q.isNotBlank()) return CommandExecutionOutcome(true, tools.searchOnMaps(q))
        }

        if (lower.contains("alarm")) {
            val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE).find(lower)
            if (m != null) {
                var hr = m.groupValues[1].toIntOrNull() ?: 7
                val min = m.groupValues[2].toIntOrNull() ?: 0
                val ampm = m.groupValues[3].lowercase(Locale.US)
                if (ampm == "pm" && hr < 12) hr += 12
                if (ampm == "am" && hr == 12) hr = 0
                return CommandExecutionOutcome(true, tools.setSystemAlarm(hr, min, "Suzy Alarm"))
            }
        }

        // 11b. App Install / Download, Uninstall / Delete (with Command Confirmation Gate), Camera & Open App
        if (lower.contains("uninstall") || (lower.contains("delete") && !lower.contains("memory") && !lower.contains("note"))) {
            checkOwnerPermission("Uninstall App")?.let { return it }
            val appName = extractAppEntity(norm).orEmpty()
            if (appName.isNotBlank()) {
                val explicitConfirmed = bypassConfirmation || lower.contains("confirm") || lower.contains("force")
                if (settings.requireCommandConfirmation && !explicitConfirmed) {
                    return CommandExecutionOutcome(
                        handled = true,
                        summary = "Confirmation required to uninstall '$appName' (Say/tap 'Confirm' or 'Cancel')",
                        pendingConfirmation = PendingConfirmationRequest(
                            id = "uninstall_${appName.lowercase(Locale.US)}",
                            title = "Confirm App Uninstall: $appName",
                            description = "Are you sure you want to uninstall '$appName'? Say 'Confirm' or tap Approve below.",
                            rawCommandToExecute = "confirm uninstall $appName",
                            riskLevel = "HIGH"
                        )
                    )
                }
                return CommandExecutionOutcome(true, tools.uninstallAppByName(appName))
            }
        }

        if (lower.contains("download") || lower.contains("install")) {
            val appName = extractAppEntity(norm).orEmpty()
            if (appName.isNotBlank()) {
                if (lower.contains("after download") || lower.contains("after install") || lower.contains("and open")) {
                    return CommandExecutionOutcome(
                        handled = true,
                        summary = "Agent Install & Auto-Open Pipeline started for $appName",
                        installAndOpenAppName = appName
                    )
                }
                return CommandExecutionOutcome(true, tools.installAppFromPlayStore(appName))
            }
        }

        if (lower.contains("play store") && (lower.contains("kholo") || lower.contains("open"))) {
            return CommandExecutionOutcome(true, tools.openPlayStoreHome())
        }

        if (lower.contains("camera kholo") || lower.contains("open camera") || lower.contains("camera open")) {
            return CommandExecutionOutcome(true, tools.openCamera())
        }

        // 12. Voice Screen Navigator & Installed App Launcher
        val routeMap = listOf(
            "permission" to "settings_permissions",
            "accessibility" to "settings_accessibility",
            "web search" to "mod_web_search",
            "research" to "mod_web_search",
            "location" to "mod_location",
            "nearby" to "mod_location",
            "dice" to "mod_dice_coin",
            "coin" to "mod_dice_coin",
            "template" to "mod_templates",
            "device info" to "mod_device_info",
            "hardware" to "mod_device_info",
            "stopwatch" to "mod_stopwatch",
            "app launcher" to "mod_apps",
            "habit" to "mod_habits",
            "streak" to "mod_habits",
            "upi" to "mod_qr_share",
            "wifi share" to "mod_qr_share",
            "briefing" to "mod_briefing",
            "calculator" to "mod_utilities",
            "emi" to "mod_utilities",
            "password" to "mod_utilities",
            "pomodoro" to "mod_focus",
            "focus timer" to "mod_focus",
            "command" to "mod_commands",
            "call history" to "mod_history",
            "transcript" to "mod_history",
            "sos" to "mod_sos",
            "emergency" to "mod_sos",
            "medical" to "mod_sos",
            "note" to "mod_notes",
            "journal" to "mod_notes",
            "shopping" to "mod_notes",
            "medicine" to "mod_notes",
            "contact" to "mod_contacts",
            "search" to "mod_search",
            "backup" to "mod_backup",
            "diagnostic" to "mod_backup",
            "chat" to "tab_chat",
            "persona" to "tab_personas",
            "memory" to "tab_memory",
            "hub" to "tab_hub",
            "owner" to "mod_owner",
            "voice id" to "mod_owner",
            "orb studio" to "mod_orb_ui",
            "finance" to "mod_finance",
            "udhaar" to "mod_finance",
            "planner" to "mod_planner",
            "vision" to "mod_vision",
            "radar" to "mod_tactical",
            "attitude" to "mod_attitude",
            "sanctuary" to "mod_sanctuary",
            "settings" to "settings_hub"
        )
        if (lower.startsWith("play ") || lower.startsWith("bajao ") || lower.startsWith("chalao ")) {
            val songQuery = extractYouTubeQueryStatic(norm)
            if (songQuery.isNotBlank()) {
                return CommandExecutionOutcome(true, tools.searchAndPlayOnYouTube(songQuery, true))
            }
        }
        if (lower.startsWith("search ") || lower.contains(" search")) {
            val searchQuery = extractGenericSearchQuery(norm)
            if (searchQuery.isNotBlank()) {
                return CommandExecutionOutcome(true, tools.searchAndPlayOnYouTube(searchQuery, false))
            }
        }
        if (lower.contains("kholo") || lower.contains("open") || lower.contains("dikhao") || lower.contains("screen") || lower.contains("chalao") || lower.startsWith("launch ")) {
            for ((key, route) in routeMap) {
                if (lower.contains(key)) {
                    return CommandExecutionOutcome(true, "Navigated to $key", navigateToRoute = route)
                }
            }
            val appTarget = extractAppEntity(norm).orEmpty()
            if (appTarget.isNotBlank() && appTarget.length >= 2) {
                return CommandExecutionOutcome(true, tools.openAppByName(appTarget))
            }
        }

        return CommandExecutionOutcome(false, "")
    }
}
