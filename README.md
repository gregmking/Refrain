# Refrain

A local-files music player for Pixel phones, designed to feel first-party: Material 3 Expressive, dynamic color, spring motion and haptics. No streaming, no accounts, no ads. It goes online for one thing only: looking up lyrics on [LRCLIB](https://lrclib.net), sending just the song's artist, title, album and length, and that can be turned off in Settings. See the [privacy policy](PRIVACY.md).

## Requirements

- Android Studio (latest stable), which brings its own JDK
- Android SDK Platform 37.2 (Android 17 QPR2); Gradle installs it automatically if missing
- A phone on Android 16 or newer (`minSdk 36`). The Android Emulator has no Windows ARM64 build, so on a Snapdragon PC test on a real phone over Wireless debugging.

## Build & install

There are two builds, and they install side by side with separate libraries and settings:

| Build | App name | Package | Use |
|---|---|---|---|
| Release | Refrain | `com.gregmking.refrain` | Your everyday player. Optimized with R8, signed with your own key. |
| Debug | Refrain Debug | `com.gregmking.refrain.debug` | Development. Android Studio's Run button installs this one. |

Phone over Wi-Fi: on the phone, open **Settings › System › Developer options › Wireless debugging**, then use **Pair device with pairing code** and run `adb pair <ip:port>` followed by `adb connect <ip:port>`.

### Release signing (one time)

Android only installs an update over an app signed with the same key. **Back the key file and its password up somewhere safe** (a password manager holds both well): if you lose either, the next release can't update the installed app, and you'd have to uninstall it, which wipes its settings.

1. Create the key, outside this folder. `keytool` asks for a password and a name; use the same password for the store and the key.

   ```powershell
   New-Item -ItemType Directory -Force "$env:USERPROFILE\.android-signing"
   & "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v -keystore "$env:USERPROFILE\.android-signing\refrain-release.jks" -alias refrain -keyalg RSA -keysize 4096 -validity 36500
   ```

2. Create `keystore.properties` in this folder (git ignores it):

   ```properties
   storeFile=C:/Users/<you>/.android-signing/refrain-release.jks
   storePassword=<password>
   keyAlias=refrain
   keyPassword=<password>
   ```

   The file name and alias are only labels: a key made earlier under other names (such as `tune-release.jks`) keeps working, as long as `keystore.properties` points at it.

### Install or update the release build

```powershell
.\gradlew.bat installRelease
```

Updates install over the previous version and keep your library and settings. Before building a new release, bump `versionName` in `app/build.gradle.kts` (the version code follows it). Without `keystore.properties` the release build is unsigned and won't install.

### Debug build

```powershell
.\gradlew.bat installDebug
```

`.\gradlew.bat installDebug -PfirstRunTest` installs a third copy (`com.gregmking.refrain.firstrun`) for testing first run without touching the others.

## Layout

```
app/src/main/java/com/gregmking/refrain/
  core/design    theme, Google Sans Flex typography
  core/motion    named spring tokens
  core/haptics   haptic vocabulary
  core/ui        shared composables, icons
  navigation     routes, app shell (Navigation 3)
  feature/…      one package per screen
```

## App icon

The end-repeat sign from sheet music (the bars that send a player back to the refrain): light bars and amber dots on deep indigo, `#2E2470`. The launcher icon is an adaptive icon with a monochrome layer, so it follows the themed-icons setting. Sources: `app/src/main/res/drawable/ic_launcher_*.xml`; the Play Store icon is in the store listing below.

## Store listing

The Google Play listing lives in `fastlane/metadata/android/en-US/` in the standard fastlane layout: title, short and full description, the 512 px icon, the feature graphic and phone screenshots. Fastlane `supply`, Gradle Play Publisher and F-Droid all read this layout, or upload the files by hand in Play Console.

## Bundled assets & licenses

- Google Sans Flex: SIL Open Font License 1.1 (`app/src/main/res/font/`)
- Material Symbols Rounded: Apache License 2.0 (`app/src/main/res/drawable/ic_*.xml`)

## License

Refrain is released under the [MIT License](LICENSE). Bundled fonts, icons and libraries keep their own licenses, listed above and in the app under Settings › Open-source licenses.
