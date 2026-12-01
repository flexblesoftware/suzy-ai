# Implementation Status — Suzy AI v15.3 (Permanent Live Mic & Android Native Voice Mic Fix)

1. **Live Call Mic No-Reply Root Cause Fixed (`AudioEngine.kt`):**
   - Fixed fatal `isEchoGateActive()` & `remainingEchoGateMs()` bug where `max(playbackDrainEndTimeMs, now + 0) + echoTailGuardMs()` always evaluated to `now + 750ms > now`, keeping the echo gate permanently CLOSED (`true`) and dropping 100% of user mic audio.
   - Calibrated `VOICE_COMMUNICATION` mic threshold (`rms / 5200.0`, `0.022f` floor with 400ms pre-roll) so normal & soft human voice always triggers reliably without streaming room noise.
   - Switched `AudioFocus` from `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE` to `AUDIOFOCUS_GAIN_TRANSIENT`, removed silent `isMuted = true` lockouts in `focusChangeListener`, and added `clearMicMuteAndResume()`.
2. **Live Call Unmute, Interrupt & Reply Gate Fixed (`SuzyViewModel.kt`, `GeminiLiveClient.kt`):**
   - Unmuting (`toggleMute`) clears focus/VAD flags, flushes playback if needed, and auto-recovers recording if stopped.
   - `onAudioOutput` only drops rapid unprompted phantom 2x turns (<2.4s after previous AI turn) and never drops genuine user replies; `onUserSpeechOutput` also arms the turn.
   - Added same-model fallback if Google rejects optional `thinkingConfig` (HTTP/WS 1007).
3. **Android Native Voice Mic Permanently Fixed (`patch_manifest_and_push.py`, `SuzyViewModel.kt`, `ChatScreen.kt`):**
   - Added `<queries>` for `android.speech.RecognitionService` & `RECOGNIZE_SPEECH` to `AndroidManifest.xml` (required on Android 11–16).
   - Stopped `setChatDictationActive(true)` from stealing `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE` or playing `ToneGenerator` beeps over `SpeechRecognizer`.
   - Upgraded `ChatScreen.kt` with Main-thread `SpeechRecognizer`, 240ms hardware mic settle delay, partial-result preservation, Indian language locale mapping, `AUTO-SEND` toggle, and automatic fallback to Android's official system Native Voice Mic dialog.
