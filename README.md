<p align="center">
  <img src=".github/readme/icon.svg" width="128" alt="Refrain icon">
</p>

<h1 align="center">Refrain</h1>

<p align="center">A clean, offline-first music player for the audio files on your phone.<br>No accounts, no ads, no streaming.</p>

<p align="center">
  <img alt="Android 13+" src="https://img.shields.io/badge/Android-13%2B-2E2470?style=flat">
  <img alt="Version 1.9.0" src="https://img.shields.io/badge/version-1.9.0-2E2470?style=flat">
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/license-MIT-2E2470?style=flat"></a>
</p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Now Playing in colors taken from the album cover">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="The Albums tab">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="Synced lyrics, highlighted as the song plays">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="An artist page with their albums">
</p>

Refrain plays the music you already own — MP3, FLAC, M4A, Ogg and other audio files stored on your device. Built with Material 3 Expressive for Android 13+, it's designed to look and feel like one of Android's own apps, down to the motion and haptics.

## Features

- **Your library, your way** — Browse by artist, album, song, genre or folder, pick which folders belong in your library, and search across everything as you type.
- **Playlists & queue** — Create playlists and add songs directly inside them with multi-select search, import `.m3u` or export `.m3u8` files, keep Liked songs plus Recently added and Recently played, and reorder your queue. Swipe any song right to like it or left to add it to the queue.
- **Your listening & yearly Recap** — See your minutes, top artists, songs and albums, and when you listen, by week, month, year or all time, all kept on your phone. Every December, flip through your year's Recap and share it as an image.
- **Back up & restore** — Save your likes, playlists, listening history and settings to one file, and restore them after a reinstall or on a new phone. Songs you haven't copied over yet find their places when they arrive.
- **Now Playing & synced lyrics** — Album art framed over a color-matched ambient backdrop that adapts the player to each cover, with synced lyrics from embedded tags or [LRCLIB](https://lrclib.net).
- **Thoughtful playback** — Gapless playback, optional crossfade and ReplayGain-aware volume normalization, a sleep timer with quick +5/+15 min extend, **Open with Refrain** for any audio file, and instant resume right where you left off.
- **Everywhere you listen** — Android Auto with voice search, a home screen widget, lock screen and Bluetooth media controls, and two-pane adaptive layouts for tablets, foldables and landscape.
- **Built for Android** — Light and dark themes, wallpaper-based dynamic color, a themed icon, and swipe gestures on the mini player.

## Download

Refrain is coming soon to Google Play. In the meantime, APKs are published on [GitHub Releases](https://github.com/gregmking/Refrain/releases), or you can build it from source (see [CONTRIBUTING.md](CONTRIBUTING.md)).

Requires **Android 13 or newer**.

## Privacy & permissions

Refrain has no accounts, ads, analytics or crash reporting. Your library, artwork, listening history, settings and playback state stay on your phone and are never sent anywhere.

Refrain goes online for one optional feature only: when you open lyrics for a song that has no embedded lyrics, it queries [LRCLIB](https://lrclib.net) with the song's title, artist, album and length. You can disable this anytime in **Settings › Playback › Look up lyrics online** to keep Refrain completely offline. See the full [privacy policy](PRIVACY.md) for details.

| Permission | Why it's needed |
|---|---|
| Music and audio (`READ_MEDIA_AUDIO`) | Find and play the audio files stored on your phone |
| Internet and network state | Optional lyrics lookup on LRCLIB when you open the lyrics view |
| Foreground service and wake lock | Keep music playing reliably with the screen off |

## Building & contributing

Interested in building Refrain from source, signing release builds, contributing code, or adding a translation? See [CONTRIBUTING.md](CONTRIBUTING.md) for setup instructions, translation guidelines and an overview of the project structure.

## License

Refrain is released under the [MIT License](LICENSE).

It bundles [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) (SIL Open Font License 1.1) and [Material Symbols](https://github.com/google/material-design-icons) (Apache License 2.0). Third-party library licenses are listed in the app under **Settings › About › Open-source licenses**.
