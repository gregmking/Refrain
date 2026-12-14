<p align="center">
  <img src=".github/readme/icon.svg" width="128" alt="Refrain icon">
</p>

<h1 align="center">Refrain</h1>

<p align="center">A simple music player for the music files on your phone.<br>No ads, no accounts, no streaming.</p>

<p align="center">
  <img alt="Android 14+" src="https://img.shields.io/badge/Android-14%2B-2E2470?style=flat">
  <img alt="Version 1.0.0" src="https://img.shields.io/badge/version-1.0.0-2E2470?style=flat">
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/license-MIT-2E2470?style=flat"></a>
</p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Now Playing in colors taken from the album cover">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="The Albums tab">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="Synced lyrics, highlighted as the song plays">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="An artist page with their albums">
</p>

## About

Refrain plays the music you already have: the MP3, FLAC, M4A, Ogg and other audio files stored on your phone. It's built for Pixel phones with Material 3 Expressive, so it looks and feels like one of Android's own apps, down to the motion and haptics.

## Features

- **Library** by artist, album and song, with album tiles or a list, plus genres and folders
- **Search** across your whole library as you type
- **Playlists** you make, import from `.m3u` files or export as `.m3u8`, liked songs, and Recently added and Recently played
- **Queue** to reorder, with Play next and Add to queue anywhere
- **Now Playing** with the album art at full size, in colors taken from the cover
- **Synced lyrics** from the song file, an `.lrc` file next to it, or looked up on [LRCLIB](https://lrclib.net)
- **Open with Refrain**: play an audio file from the Files app, a download or an attachment
- **Gapless playback**, and crossfade between songs if you want it
- **Volume normalization**, if you want it: one fixed adjustment per song, from ReplayGain tags when the file has them
- **Sleep timer**, after a set time or at the end of the song
- **Android Auto**: browse your library and ask for music by voice in the car
- **Tablets, foldables and landscape**, with a navigation rail and a two-pane Now Playing
- **Swipe the mini player** to skip, or swipe it up to open Now Playing
- **Picks up where you left off**, with the same song, queue and position
- **System media controls**, Bluetooth and the lock screen, with shuffle and repeat buttons
- **Music folders**: choose which folders count as your library
- **Light and dark theme**, dynamic color from your wallpaper and a themed icon

## Download

Refrain 1.0 is coming to Google Play, with the APK also available on [GitHub Releases](https://github.com/gregmking/Refrain/releases). Until then, you can [build it yourself](#building).

Refrain needs Android 14 or newer.

## Privacy

Refrain has no accounts, ads, analytics or crash reporting. Your library, settings and covers stay on your phone and aren't backed up or copied anywhere.

It goes online for one thing only: when you open the lyrics for a song that has no synced lyrics in its file, Refrain asks LRCLIB for them, sending the song's title, artist, album and length. You can turn this off in **Settings › Playback › Look up lyrics online**, and Refrain then makes no internet connections at all. The full [privacy policy](PRIVACY.md) has the details.

## Permissions

| Permission | Why |
|---|---|
| Music and audio (`READ_MEDIA_AUDIO`) | To find and play the music files on your phone |
| Internet and network state | To look up lyrics, and to wait for a connection before trying |
| Foreground service and wake lock | To keep music playing with the screen off |

## Building

You'll need [Android Studio](https://developer.android.com/studio) (it brings its own JDK) and a phone on Android 14 or newer. Gradle downloads the Android SDK platform it needs.

```powershell
.\gradlew.bat installDebug
```

This installs **Refrain Debug** (`com.gregmking.refrain.debug`), which sits alongside the release build with its own library and settings. Android Studio's Run button installs the same build. Add `-PfirstRunTest` to install a third copy (`com.gregmking.refrain.firstrun`) for trying the first-run screens.

To install on a phone over Wi-Fi, open **Settings › System › Developer options › Wireless debugging** and choose **Pair device with pairing code**. Then run `adb pair <ip:port>` and `adb connect <ip:port>`.

On a Windows on Arm PC, test on a real phone: the Android Emulator doesn't run there.

### Release builds

Release builds are optimized with R8 and signed with your own key. Android only installs an update over an app signed with the same key, so **keep the key file and its password safe**. Without either, an update can't install over the app, and uninstalling it erases its library and settings.

1. Create a key outside the repository. `keytool` asks for a password and a name; use the same password for the store and the key.

   ```powershell
   New-Item -ItemType Directory -Force "$env:USERPROFILE\.android-signing"
   & "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v -keystore "$env:USERPROFILE\.android-signing\refrain-release.jks" -alias refrain -keyalg RSA -keysize 4096 -validity 36500
   ```

2. Point the build at it with a `keystore.properties` file in the repository root. Git ignores this file.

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

Updates install over the previous version and keep the library and settings. For each release, bump `versionName` in `app/build.gradle.kts`; the version code is derived from it.

## Translations

Refrain is in English for now. All of its text is in [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml). Each string has a note for translators where the meaning isn't obvious, and an example for each placeholder. To translate it, copy that file to `values-xx/strings.xml` (`xx` is the language code, such as `de` or `pt-rBR`) and open a pull request. Leave song data such as titles and artist names alone, since it's the user's own.

A language ships only when every string is translated and a fluent speaker has reviewed it. The build fails if a language is missing a string. Android lists Refrain's languages under *Settings › Apps › Refrain › Language*.

To check a layout before any translation exists, use a debug build and switch the app to *English (XA)* (accented, longer text) or *Arabic (XB)* (right to left). You can do that in its Language setting, or with `adb shell cmd locale set-app-locales com.gregmking.refrain.debug --locales en-XA`.

## Project structure

Refrain is written in Kotlin with Jetpack Compose, and plays audio with Media3 ExoPlayer. It also uses Room, DataStore, Hilt, Navigation 3 and Coil.

```
app/src/main/java/com/gregmking/refrain/
├── core/         design system, motion, haptics and shared components
├── di/           dependency injection setup
├── feature/      one package per screen: library, player, lyrics, search, settings…
├── library/      music scanning, tags, covers and the library database
├── navigation/   routes and the app frame
├── playback/     the playback service, queues and volume normalization
└── settings/     stored preferences
```

The Google Play listing is in [`fastlane/metadata/android/en-US`](fastlane/metadata/android/en-US), in the standard layout that fastlane, Gradle Play Publisher and F-Droid read.

## License

Refrain is released under the [MIT License](LICENSE).

It bundles [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) (SIL Open Font License 1.1) and [Material Symbols](https://github.com/google/material-design-icons) (Apache License 2.0). Its libraries keep their own licenses, listed in the app under **Settings › About › Open-source licenses**.
