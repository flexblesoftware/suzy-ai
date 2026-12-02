package com.suzy.ai.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

class SuzyAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SuzyAccessibilityService? = null
            private set

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        @Volatile
        var bankingSafetyGuardEnabled: Boolean = true

        @Volatile
        var lastExecutedAccessibilityAction: String = "Idle"

        private val protectedFinancialPackages = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",                        // PhonePe
            "net.one97.paytm",                        // Paytm
            "in.org.npci.upiapp",                     // BHIM UPI
            "com.sbi.lotusintouch",                   // YONO SBI
            "com.csam.icici.bank.imobile",            // iMobile Pay
            "com.snapwork.hdfc",                      // HDFC MobileBanking
            "com.axis.mobile"                         // Axis Mobile
        )

        fun isConnected(): Boolean = instance != null

        fun performLockScreen(): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lastExecutedAccessibilityAction = "Lock Screen"
                return svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
            return false
        }

        fun performTakeScreenshot(): Boolean {
            val svc = instance ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lastExecutedAccessibilityAction = "Take Screenshot"
                return svc.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            }
            return false
        }

        fun performPowerDialog(): Boolean {
            val svc = instance ?: return false
            lastExecutedAccessibilityAction = "Open Power Menu"
            return svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
        }

        fun performHome(): Boolean {
            val svc = instance ?: return false
            lastExecutedAccessibilityAction = "Go Home"
            return svc.performGlobalAction(GLOBAL_ACTION_HOME)
        }

        fun performBack(): Boolean {
            val svc = instance ?: return false
            lastExecutedAccessibilityAction = "Go Back"
            return svc.performGlobalAction(GLOBAL_ACTION_BACK)
        }

        fun performRecents(): Boolean {
            val svc = instance ?: return false
            lastExecutedAccessibilityAction = "Open Recents"
            return svc.performGlobalAction(GLOBAL_ACTION_RECENTS)
        }

        fun performOpenQuickSettings(): Boolean {
            val svc = instance ?: return false
            lastExecutedAccessibilityAction = "Open Quick Settings"
            return svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        }

        fun performScroll(down: Boolean): Boolean {
            val svc = instance ?: return false
            if (svc.isProtectedBankingAppActive()) return false
            val dm = svc.resources.displayMetrics
            val cx = dm.widthPixels / 2f
            val startY = if (down) dm.heightPixels * 0.72f else dm.heightPixels * 0.30f
            val endY = if (down) dm.heightPixels * 0.28f else dm.heightPixels * 0.75f
            val path = Path().apply {
                moveTo(cx, startY)
                lineTo(cx, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            lastExecutedAccessibilityAction = if (down) "Scroll Down" else "Scroll Up"
            return svc.dispatchGesture(gesture, null, null)
        }

        fun clickNodeByText(target: String): Boolean {
            val svc = instance ?: return false
            if (svc.isProtectedBankingAppActive()) return false
            val root = svc.rootInActiveWindow ?: return false
            val clicked = svc.findAndClickRecursive(root, target.trim())
            if (clicked) {
                lastExecutedAccessibilityAction = "Clicked '$target'"
            }
            return clicked
        }

        /**
         * Reads the complete live on-screen UI hierarchy (active package, visible labels, buttons, inputs)
         * so the AI Agent can analyze any screen immediately without needing MediaProjection dialogs.
         */
        fun dumpVisibleScreenContext(): String {
            val svc = instance
                ?: return "Accessibility Service is OFF. Enable 'Suzy AI Accessibility Commander' in Settings > 15. All-In-One Permission Manager so Suzy can read and watch any app screen."
            if (svc.isProtectedBankingAppActive()) {
                return "[BANKING SAFETY GUARD ACTIVE]: Screen reading paused while a UPI/Banking app is open."
            }
            val root = svc.rootInActiveWindow ?: return "Active screen window is currently empty or transitioning."
            val pkg = root.packageName?.toString().orEmpty().ifBlank { "unknown" }
            val visibleTexts = LinkedHashSet<String>()
            val clickableItems = LinkedHashSet<String>()

            fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 18 || visibleTexts.size >= 85) return
                val t = node.text?.toString()?.trim().orEmpty()
                val d = node.contentDescription?.toString()?.trim().orEmpty()
                if (t.isNotBlank()) {
                    visibleTexts.add(t.take(120))
                    if (node.isClickable) clickableItems.add(t.take(60))
                } else if (d.isNotBlank()) {
                    visibleTexts.add(d.take(120))
                    if (node.isClickable) clickableItems.add(d.take(60))
                }
                for (i in 0 until node.childCount) {
                    traverse(node.getChild(i), depth + 1)
                }
            }

            traverse(root, 0)
            val summary = buildString {
                appendLine("Active App Package: $pkg")
                if (clickableItems.isNotEmpty()) {
                    appendLine("Clickable Buttons/Controls: ${clickableItems.take(20).joinToString(" | ")}")
                }
                if (visibleTexts.isNotEmpty()) {
                    appendLine("Visible Screen Text:")
                    visibleTexts.forEach { appendLine("- $it") }
                } else {
                    appendLine("No text nodes detected on current canvas.")
                }
            }.trim()
            ScreenVisionBridge.updateScreenSummary(summary)
            return summary
        }

        /**
         * Captures a live compressed JPEG screenshot (Base64) via Android 11+ AccessibilityService.takeScreenshot
         * so Gemini Live Voice & Multimodal Chat can visually inspect the exact screen pixels in real time.
         */
        suspend fun captureScreenJpegBase64(): String? {
            val svc = instance ?: return null
            if (svc.isProtectedBankingAppActive()) return null
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

            return suspendCancellableCoroutine { cont ->
                try {
                    svc.takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        svc.mainExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(screenshot: ScreenshotResult) {
                                try {
                                    val hwBuffer = screenshot.hardwareBuffer
                                    val colorSpace = screenshot.colorSpace
                                    val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                                    hwBuffer.close()
                                    if (hwBitmap == null) {
                                        if (cont.isActive) cont.resume(null)
                                        return
                                    }
                                    val softBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    hwBitmap.recycle()

                                    val maxDim = 768
                                    val scale = minOf(
                                        maxDim.toFloat() / softBitmap.width.coerceAtLeast(1),
                                        maxDim.toFloat() / softBitmap.height.coerceAtLeast(1),
                                        1.0f
                                    )
                                    val finalBmp = if (scale < 0.99f) {
                                        Bitmap.createScaledBitmap(
                                            softBitmap,
                                            (softBitmap.width * scale).toInt().coerceAtLeast(1),
                                            (softBitmap.height * scale).toInt().coerceAtLeast(1),
                                            true
                                        ).also { softBitmap.recycle() }
                                    } else {
                                        softBitmap
                                    }

                                    val baos = ByteArrayOutputStream()
                                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 68, baos)
                                    finalBmp.recycle()
                                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                    if (cont.isActive) cont.resume(b64)
                                } catch (_: Exception) {
                                    if (cont.isActive) cont.resume(null)
                                }
                            }

                            override fun onFailure(errorCode: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

        fun clickFirstYouTubeVideo(delayMs: Long = 2200L): Boolean {
            val svc = instance ?: return false
            val handler = Handler(Looper.getMainLooper())
            fun tryTap(attempt: Int) {
                if (attempt >= 4) return
                val root = svc.rootInActiveWindow
                if (root != null) {
                    val pkg = root.packageName?.toString().orEmpty()
                    if (pkg.contains("youtube", ignoreCase = true)) {
                        val tapped = svc.findAndClickFirstYouTubeResult(root, 0)
                        if (tapped) {
                            lastExecutedAccessibilityAction = "Auto-played first YouTube video"
                            return
                        }
                    }
                }
                handler.postDelayed({ tryTap(attempt + 1) }, 950L)
            }
            handler.postDelayed({ tryTap(0) }, delayMs)
            return true
        }

        private val sharedHandler = Handler(Looper.getMainLooper())

        fun cancelPendingAutoClicks() {
            sharedHandler.removeCallbacksAndMessages(null)
        }

        fun autoClickSequence(
            keywords: List<String>,
            labelForLog: String,
            maxAttempts: Int = 4,
            intervalMs: Long = 650L,
            expectedPackageKeyword: String? = null
        ): Boolean {
            val svc = instance ?: return false
            cancelPendingAutoClicks()

            fun attempt(step: Int) {
                if (step >= maxAttempts) return
                if (svc.isProtectedBankingAppActive()) return
                val root = svc.rootInActiveWindow
                if (root != null) {
                    val pkg = root.packageName?.toString().orEmpty()
                    if (!expectedPackageKeyword.isNullOrBlank() && !pkg.contains(expectedPackageKeyword, ignoreCase = true)) {
                        // User left the target app (e.g. Play Store / Installer) — stop immediately so we NEVER click random screens!
                        return
                    }
                    for (kw in keywords) {
                        if (svc.findAndClickRecursive(root, kw, exactOnly = true)) {
                            lastExecutedAccessibilityAction = "$labelForLog ($kw)"
                            return
                        }
                    }
                }
                sharedHandler.postDelayed({ attempt(step + 1) }, intervalMs)
            }

            sharedHandler.postDelayed({ attempt(0) }, 1100L)
            return true
        }

        fun toggleQuickSettingsTile(keywords: List<String>, labelForLog: String): Boolean {
            val svc = instance ?: return false
            val handler = Handler(Looper.getMainLooper())
            svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

            handler.postDelayed({
                val root = svc.rootInActiveWindow
                var tapped = false
                if (root != null) {
                    for (kw in keywords) {
                        if (svc.findAndClickRecursive(root, kw)) {
                            tapped = true
                            break
                        }
                    }
                }
                if (tapped) {
                    lastExecutedAccessibilityAction = "Toggled $labelForLog"
                    handler.postDelayed({
                        svc.performGlobalAction(GLOBAL_ACTION_BACK)
                        handler.postDelayed({ svc.performGlobalAction(GLOBAL_ACTION_BACK) }, 220L)
                    }, 350L)
                } else {
                    val dm = svc.resources.displayMetrics
                    val p = Path().apply {
                        moveTo(dm.widthPixels * 0.85f, dm.heightPixels * 0.30f)
                        lineTo(dm.widthPixels * 0.15f, dm.heightPixels * 0.30f)
                    }
                    val g = GestureDescription.Builder()
                        .addStroke(GestureDescription.StrokeDescription(p, 0L, 220L))
                        .build()
                    svc.dispatchGesture(g, null, null)

                    handler.postDelayed({
                        val root2 = svc.rootInActiveWindow
                        if (root2 != null) {
                            for (kw in keywords) {
                                if (svc.findAndClickRecursive(root2, kw)) {
                                    lastExecutedAccessibilityAction = "Toggled $labelForLog (Page 2)"
                                    break
                                }
                            }
                        }
                        handler.postDelayed({
                            svc.performGlobalAction(GLOBAL_ACTION_BACK)
                            handler.postDelayed({ svc.performGlobalAction(GLOBAL_ACTION_BACK) }, 220L)
                        }, 350L)
                    }, 420L)
                }
            }, 460L)

            return true
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        instance = null
        _isServiceConnected.value = false
        super.onDestroy()
    }

    private fun isProtectedBankingAppActive(): Boolean {
        if (!bankingSafetyGuardEnabled) return false
        val pkg = rootInActiveWindow?.packageName?.toString().orEmpty()
        return protectedFinancialPackages.contains(pkg)
    }

    private fun findAndClickFirstYouTubeResult(node: AccessibilityNodeInfo?, depth: Int): Boolean {
        if (node == null || depth > 16) return false
        val desc = node.contentDescription?.toString().orEmpty()
        val text = node.text?.toString().orEmpty()
        val combined = "$text $desc".lowercase()
        // YouTube video cards include duration/views/channel info in contentDescription (e.g. "views", "minutes", "seconds", "ago")
        val looksLikeVideoCard = desc.length > 22 &&
            !combined.contains("sponsored") &&
            !combined.contains("search youtube") &&
            !combined.contains("navigate up") &&
            !combined.contains("voice search") &&
            (combined.contains("view") || combined.contains("minute") || combined.contains("second") || combined.contains("ago") || combined.contains("play video"))
        if (looksLikeVideoCard) {
            if (node.isClickable) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            var p = node.parent
            var d = 0
            while (p != null && d < 5) {
                if (p.isClickable) return p.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                p = p.parent
                d++
            }
        }
        for (i in 0 until node.childCount) {
            if (findAndClickFirstYouTubeResult(node.getChild(i), depth + 1)) return true
        }
        return false
    }

    private fun findAndClickRecursive(node: AccessibilityNodeInfo?, keyword: String, exactOnly: Boolean = false): Boolean {
        if (node == null || !node.isVisibleToUser || !node.isEnabled) return false
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()

        val matched = if (exactOnly) {
            text.equals(keyword, ignoreCase = true) || desc.equals(keyword, ignoreCase = true)
        } else {
            text.equals(keyword, ignoreCase = true) || desc.equals(keyword, ignoreCase = true) ||
                (keyword.length >= 3 && (text.contains(keyword, ignoreCase = true) || desc.contains(keyword, ignoreCase = true)))
        }

        if (matched) {
            if (node.isClickable && node.isEnabled && node.isVisibleToUser) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            var parent = node.parent
            var depth = 0
            while (parent != null && depth < 3) {
                if (parent.isClickable && parent.isEnabled && parent.isVisibleToUser) {
                    return parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                parent = parent.parent
                depth++
            }
        }

        for (i in 0 until node.childCount) {
            if (findAndClickRecursive(node.getChild(i), keyword, exactOnly)) {
                return true
            }
        }
        return false
    }
}
