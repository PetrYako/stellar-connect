# Stellar Connect

Relaxing star‑connecting puzzles: craft constellations from easy to expert.

## Overview
Stellar Connect is a minimalist puzzle game built with Jetpack Compose. Connect stars to complete shapes and real constellations across four difficulties. It includes a guided tutorial, hints, a gentle hearts system, localization, and AdMob monetization (rewarded and interstitial).

## Features
- Core gameplay: tap‑and‑drag to connect stars and complete target patterns
- 40+ handcrafted puzzles from Easy to Expert (shapes and constellations)
- Onboarding tutorial, hints, and hearts (mistakes cost a heart)
- Rewarded ads to earn hearts, optional interstitials for milestones
- Localized UI (en, de, es, fr, hi, ja, ko, ru, zh)
- Clean Compose UI, custom starfield, splash, and dark space theme

## Tech Stack
- Android, Kotlin 2.2, Java 17
- Jetpack Compose (Material 3, Navigation)
- Coroutines/Flow
- Ktor client (network manager scaffolding)
- Google Mobile Ads (AdMob)
- In‑App Review API
- AGP 8.11, compileSdk/targetSdk 36, minSdk 24

## Project Structure
- `app/` – Android application module
  - `src/main/java/dev/piakovenko/stellarconnect/`
    - `MainActivity.kt` – Compose NavHost and screens
    - `data/PuzzleRepository.kt` – level definitions
    - `managers/` – game state, progress, ads, sound, network, review
    - `ui/` – composables, screens, theme, starfield
  - `src/main/res/values*/strings.xml` – localized strings
  - `AndroidManifest.xml` – app config + AdMob App ID

## Getting Started
### Prerequisites
- Android Studio Koala (or newer)
- JDK 17 (Android Studio bundles it)
- Android SDK Platform 36

### Setup
1. Open the project in Android Studio.
2. Let Gradle sync. If asked, use the embedded JDK 17.
3. Run on a device/emulator (API 24+).

### Build from CLI
- Debug APK: `./gradlew assembleDebug`
- Release AAB: `./gradlew bundleRelease` (output in `app/build/outputs/bundle/release/`)

## Configuration
### App ID and Package
- Application ID is set in `app/build.gradle.kts` (change to your own ID, e.g., `com.example.stellarconnect`).
- If you want to rename packages, use Android Studio Refactor > Rename for a clean migration.

### Ads (AdMob)
- Replace the test App ID in `app/src/main/AndroidManifest.xml`:
  - `<meta-data android:name="com.google.android.gms.ads.APPLICATION_ID" android:value="ca-app-pub-XXXX~YYYY"/>`
- Replace the test Ad Unit IDs in `AdManager.kt`:
  - `REWARDED_AD_UNIT_ID`
  - `INTERSTITIAL_AD_UNIT_ID`
- Ensure you comply with AdMob policies and add a Privacy Policy to your store listing.

### Localization
- Strings are localized in: `values/`, `values-de/`, `values-es/`, `values-fr/`, `values-hi/`, `values-ja/`, `values-ko-rKR/`, `values-ru/`, `values-zh/`.
- Per‑app language support is enabled via AppCompat locales service.

### Signing
- For local release signing, use Android Studio: Build > Generate Signed Bundle/APK.
- Or configure a keystore in Gradle properties and run `bundleRelease`.

## Gameplay Notes
- Hints reveal a connection when stuck.
- Wrong connections cost hearts; hearts can be restored by time or rewarded ads.
- Level select lets players jump across difficulties.

## Privacy & Permissions
- Permissions used: `INTERNET`, `VIBRATE`.
- If shipping with ads/analytics, publish a Data Safety section and Privacy Policy.

## Release Checklist
- Update app name, icon, and screenshots
- Replace AdMob App/Unit IDs
- Verify crash‑free rate and ANRs
- Fill Play Console Data Safety + Privacy Policy URL
- Generate `bundleRelease` and upload AAB

## Screenshots (optional)
Add images to an `art/` folder and reference them here:
- Gameplay – `art/screenshot_gameplay_1.png`
- Levels – `art/screenshot_levels.png`

## License
No license included
