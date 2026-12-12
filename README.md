# Tune

A local-files music player for Pixel phones, designed to feel first-party: Material 3 Expressive, dynamic color, spring motion and haptics. No streaming, no accounts, no ads, and no internet permission.

- Planning: [docs/01-research-and-proposal.md](docs/01-research-and-proposal.md), [docs/02-motion-and-haptics.md](docs/02-motion-and-haptics.md), [docs/03-build-plan.md](docs/03-build-plan.md)
- Mockups: [design canvas](https://claude.ai/artifact/M2FiLhP7gZyGKjQF59kSAp) (source in `mockups/project/`)

## Requirements

- Android Studio (latest stable), which brings its own JDK
- Android SDK Platform 37.2 (Android 17 QPR2); Gradle installs it automatically if missing
- A phone on Android 16 or newer (`minSdk 36`). The Android Emulator has no Windows ARM64 build, so on a Snapdragon PC test on a real phone over Wireless debugging.

## Build & install

Open this folder in Android Studio and press Run, or from a terminal:

```powershell
.\gradlew.bat installDebug
```

Phone over Wi-Fi: on the phone, open **Settings › System › Developer options › Wireless debugging**, then use **Pair device with pairing code** and run `adb pair <ip:port>` followed by `adb connect <ip:port>`.

## Layout

```
app/src/main/java/com/gregmking/tune/
  core/design    theme, Google Sans Flex typography
  core/motion    named spring tokens
  core/haptics   haptic vocabulary
  core/ui        shared composables, icons
  navigation     routes, app shell (Navigation 3)
  feature/…      one package per screen
```

## Bundled assets & licenses

- Google Sans Flex: SIL Open Font License 1.1 (`app/src/main/res/font/`)
- Material Symbols Rounded: Apache License 2.0 (`app/src/main/res/drawable/ic_*.xml`)
