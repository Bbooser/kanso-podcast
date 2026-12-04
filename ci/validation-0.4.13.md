# Validation 0.4.13 — 2026-12-04

Final build: versionName 0.4.13, versionCode 31. Includes the 0.4.11 and 0.4.12 stabilization changes as separate commits.

## Completed

- `testDebugUnitTest`: 89 tests, zero failures, zero skipped. Includes Room migrations, backup ZIP round-trip/merge/replace, repeated retry deduplication, oversized backup rejection, queue placement and gesture threshold tests.
- `lintDebug`: passed after adding an explicit notification permission check and SecurityException handling. Existing warnings remain; this is not a warning-free build.
- `assembleDebug`: passed with Android SDK at D:/DevData/Android/Sdk.
- Pixel 10 Pro XL: installed as an update with `adb install -r`, verified versionCode 31/versionName 0.4.13, launched MainActivity and navigated to Profile. Existing library remained visible.

## Not validated on hardware

- Long playback, screen lock/unlock, process death, reboot and recovery of position/queue.
- Bluetooth disconnect/reconnect, Android Auto, Chromecast handoff and network changes.
- Offline download playback and a full SAF automatic backup/restore in the chosen device folder.
- Large fonts, landscape, TalkBack and gesture/slider behavior. Responsive layout and semantics changes compiled but require interaction/visual review.

Device interaction stopped when the foreground app changed during the check. No further interaction with the other app was performed. No device screenshots are included in the repository.
