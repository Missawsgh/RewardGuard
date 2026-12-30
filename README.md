# RewardGuard (Android)

Kotlin + Jetpack Compose Android app implementing a **hybrid DNS ad-blocker + rewarded-ad preservation workflow** designed for mobile games without root access.

## Two Editions (Google Play Protect Compatibility)

Android's **Google Play Protect Enhanced Fraud Protection** hard-blocks APKs installed directly from file managers (such as Samsung My Files), browsers, or messaging apps whenever the APK declares `BIND_ACCESSIBILITY_SERVICE` (or SMS / Notification Listener permissions).

To handle this cleanly, RewardGuard builds two product flavors:

1. **`standard` — Direct Sideload Edition (Recommended for installing via My Files / browser)**
   - APK: `app/build/outputs/apk/standard/release/app-standard-release.apk`
   - Declares **no** `BIND_ACCESSIBILITY_SERVICE` and **no** `QUERY_ALL_PACKAGES` (uses least-privilege `<queries>` for launchable apps).
   - Includes full **Local DNS-Only VPN** (`AdBlockVpnService`), curated ad-SDK blocklist + custom rules, **Per-Game VPN Allowlist**, live DNS activity log, and **one-tap 60-second Reward Mode pause** via Notification button and Quick Settings Tile (`Reward Pause 60s`).

2. **`full` — Developer / ADB Edition (Includes Optional Accessibility Ad Assist)**
   - APK: `app/build/outputs/apk/full/release/app-full-release.apk`
   - Adds `AdAssistAccessibilityService` (auto-mutes known ad SDK windows and safely clicks Skip/Close once available while protecting rewarded-ad countdowns).
   - Because it declares `BIND_ACCESSIBILITY_SERVICE`, install it over USB/wireless ADB rather than from a file manager:
     ```bash
     adb install -r app/build/outputs/apk/full/release/app-full-release.apk
     ```

## Build & Test

```bash
./gradlew testStandardDebugUnitTest testFullDebugUnitTest assembleStandardRelease assembleFullRelease
```
