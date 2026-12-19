# Refrain privacy policy

Effective December 18, 2026.

Refrain is a music player for the music files on your phone. It has no accounts, no ads, no analytics and no crash reporting, and the developer receives no data from it.

## What Refrain reads

Refrain asks for permission to read the audio files on your phone (Android's "Music and audio" permission). It reads the files' tags (title, artist, album, track number, embedded artwork and embedded lyrics) to build your library, and plays the files. You choose which folders it includes.

If you turn on **Settings › Playback › Lyrics files**, you pick a folder in Android's own folder picker, and Refrain reads only the `.lrc` lyrics files in it. You can stop this there at any time. When another app opens an audio file with Refrain, Refrain reads only that file, to play it.

## What stays on your phone

Everything Refrain keeps is stored in its own private app storage on your phone:

- your library index and the folders you chose
- copies of album artwork, resized for the screen
- volume measurements, if you turn on volume normalization
- lyrics found online, so each song is looked up once
- your likes and playlists
- your listening history: each song you listen to, when, and for how long, which Refrain uses for its listening stats and yearly Recap
- your settings, and the song and position you last played

Only your settings (such as the theme, sort orders, crossfade and volume normalization) are included in Android's own backup of your phone, if you have it turned on, and in a transfer to a new phone, so they're there if you reinstall. Android handles that backup, and the developer can't see it. Nothing else is backed up or copied: the rest is tied to this phone's music and is rebuilt on a new one. To keep the rest, **Settings › Backup › Back up to a file** saves your likes, playlists, listening history, settings and music folder choices to a file in a place you choose, and **Restore from a backup** adds them back. **Settings › Listening history** can do the same for your listening history alone. Those files are yours: Refrain doesn't send them anywhere.

Sharing a Recap creates an image of it on your phone and opens Android's share sheet; it goes only where you send it.

If you use Android Auto, Refrain lists your library and album covers to Auto on your phone so you can browse and play from the car's screen. That stays on your phone and in your car. Uninstalling Refrain, or clearing its storage in Android's settings, deletes all of it.

## What leaves your phone

Refrain connects to the internet for one thing only: looking up lyrics on [LRCLIB](https://lrclib.net), a free, public lyrics database. When you open the lyrics view for a song that has no synced lyrics in its file, Refrain sends LRCLIB that song's title, artist, album and length. Nothing is sent for songs you only listen to. The lookup goes over an encrypted (HTTPS) connection. Like any website, LRCLIB also sees your phone's IP address. Its handling of that information is covered by its own terms at lrclib.net.

You can turn this off at any time in Settings › Playback › Look up lyrics online. With it off, Refrain makes no internet connections.

Refrain doesn't send your music files, your library, or anything that identifies you to anyone.

**Send feedback** in Settings opens a new issue on GitHub in your browser, with Refrain's version, your Android version and your phone's model filled in. Nothing is sent unless you post it, and you can edit or remove those details first.

## Children

Refrain doesn't collect personal information from anyone, including children.

## Changes

If this policy changes, the new version will be posted here with a new effective date.

## Contact

Questions about this policy: email [development@gregmking.com](mailto:development@gregmking.com), or open an issue at [github.com/gregmking/Refrain](https://github.com/gregmking/Refrain/issues).
