# Implementation Status — Suzy AI v13.4 (True Full-Screen Edge-to-Edge 4-Side Neon Fix)

- **True Edge-to-Edge Overlay Window (`ScreenVisionOverlayService.kt`):**
  - Uses `WindowManager.maximumWindowMetrics.bounds` (API 30+) / `Display.getRealMetrics()` (older Android), `fitInsetsTypes = 0`, `isFitInsetsIgnoringVisibility = true`, and `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` so the neon border covers the full physical display including status bar, notch/Dynamic Island, and gesture bar on every Android phone.
  - Dynamically reads per-corner hardware display radii (`WindowInsets.getRoundedCorner` on Android 12+) with adaptive fallback for older devices.
  - Replaced floating pill and inset grey band with 5-layer clipped inward-feathering neon bezel glow flowing smoothly top-to-bottom.
- **No Double Border (`GlassComponents.kt`):**
  - Disables the in-app fallback neon border whenever the system overlay is active (`Settings.canDrawOverlays(context)`).
- **Compile Fix (`ChatScreen.kt`):**
  - Permanently fixed `SpeechRecognizer.RESULTS_RECOGNITION` and string interpolation quotes.
