# Contributing to Refrain

Thanks for your interest in building or contributing to Refrain. This guide covers local builds, release signing, translations and how the codebase is organized.

## Building

You'll need [Android Studio](https://developer.android.com/studio) (which bundles its own JDK) and a device running Android 13 or newer. Gradle downloads the required Android SDK platform automatically.

```powershell
# Windows (PowerShell)
.\gradlew.bat installDebug
```

```bash
# macOS / Linux
./gradlew installDebug
```

This installs **Refrain Debug** (`com.gregmking.refrain.debug`), which lives alongside the release build with its own library and settings. Android Studio's Run button installs the same build. Pass `-PfirstRunTest` to install a third copy (`com.gregmking.refrain.firstrun`) for testing the first-run onboarding screens.

### Wireless debugging

To install on a phone over Wi-Fi, enable **Settings › System › Developer options › Wireless debugging**, choose **Pair device with pairing code**, and run:

```bash
adb pair <ip:port>
adb connect <ip:port>
```

> **Note:** On Windows on Arm PCs, test on a physical Android device — the Android Emulator is not supported there.

### Running tests

```powershell
.\gradlew.bat testDebugUnitTest
```

## Release builds

Release builds are minified with R8 and signed with your own key. Android only installs an update over an app signed with the same key, so **keep your keystore file and passwords safe** — losing them means future updates cannot install over the existing app without erasing its library and settings.

1. Generate a signing key outside the repository (use the same password for the keystore and key):

   ```powershell
   New-Item -ItemType Directory -Force "$env:USERPROFILE\.android-signing"
   & "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v -keystore "$env:USERPROFILE\.android-signing\refrain-release.jks" -alias refrain -keyalg RSA -keysize 4096 -validity 36500
   ```

2. Point Gradle at it via a `keystore.properties` file in the repository root (this file is git-ignored):

   ```properties
   storeFile=C:/Users/<you>/.android-signing/refrain-release.jks
   storePassword=<password>
   keyAlias=refrain
   keyPassword=<password>
   ```

3. Build and install:

   ```powershell
   .\gradlew.bat installRelease
   ```

For each release, bump `versionName` in [`app/build.gradle.kts`](app/build.gradle.kts); `versionCode` is derived from it automatically.

### Google Play bundle

Google Play takes an Android App Bundle (`.aab`) rather than an APK. With `keystore.properties` in place, build it with:

```powershell
.\gradlew.bat bundleRelease
```

The signed bundle is `app/build/outputs/bundle/release/app-release.aab`. It carries R8's mapping file, so Play Console shows readable stack traces without a separate upload. Without `keystore.properties` the bundle is unsigned and Play Console rejects it.

Play re-signs every app it delivers (Play App Signing), so choose its key with care: Play allows one later key upgrade, and that reaches only new installs. Play asks for the key while you prepare the **first release** (Create release, under app integrity), before you upload its bundle; if you upload without choosing, Google generates its own key. Choose to **use your own key** there and upload the existing release key with the PEPK tool that page links to. Play then signs with the same key as the APKs on GitHub Releases, so people can move between the two without reinstalling. Uploads can then be signed with that same key, or, for safety, with a separate upload key registered on the same page; Google can reset a lost upload key, but not a lost app signing key.

### Baseline profiles

Release builds ship baseline and startup profiles (in `app/src/release/generated/baselineProfiles`), so the app starts and scrolls smoothly from its first launch. They're generated on an emulator by the `baselineprofile` module. After a change to start-up or the main screens, run the **Baseline profile** workflow from the Actions tab (or `./gradlew :app:generateReleaseBaselineProfile` on a computer that can run the Android emulator) and commit the new profiles.

## Translations

Refrain is currently in English. All user-facing strings live in [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml), with translator notes where meaning isn't obvious and examples for placeholders.

To add a translation:

1. Copy `strings.xml` to `app/src/main/res/values-<lang>/strings.xml` (for example `values-de` or `values-pt-rBR`).
2. Translate every string, leaving user-owned song metadata (titles, artist names, etc.) untouched.
3. Open a pull request.

A language ships only once every string is translated and reviewed by a fluent speaker; lint fails the build on missing or extra translations. Android exposes Refrain's languages under **Settings › Apps › Refrain › Language**.

### Testing layouts with pseudolocales

Debug builds include pseudolocales so you can verify text expansion and RTL layouts before a translation exists: switch the app's language to **English (XA)** (accented, longer text) or **Arabic (XB)** (right-to-left) in system settings, or run:

```bash
adb shell cmd locale set-app-locales com.gregmking.refrain.debug --locales en-XA
```

## Project structure

Refrain is written in Kotlin with Jetpack Compose and plays audio with Media3 ExoPlayer, using Room, DataStore, Hilt, Navigation 3 and Coil.

```text
app/src/main/java/com/gregmking/refrain/
├── core/         design system, motion, haptics and shared components
├── di/           dependency injection setup
├── feature/      one package per screen: library, player, lyrics, search, settings…
├── library/      music scanning, tags, covers and the library database
├── navigation/   routes and the app frame
├── playback/     the playback service, queues and volume normalization
└── settings/     stored preferences

baselineprofile/  generates the release build's baseline and startup profiles
```

The Google Play listing lives in [`fastlane/metadata/android/en-US`](fastlane/metadata/android/en-US), using the standard fastlane / F-Droid metadata layout.
