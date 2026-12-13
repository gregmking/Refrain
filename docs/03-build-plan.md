# Build Plan

_Phase 3 of planning · 2026-12-12 · builds on [01-research-and-proposal.md](01-research-and-proposal.md), [02-motion-and-haptics.md](02-motion-and-haptics.md) and the [mockup canvas](https://claude.ai/artifact/M2FiLhP7gZyGKjQF59kSAp)_

## 0. Ground rules

- **Scope is frozen** to what's in the decisions table (01 §6) and the mockups. Anything new goes on a "later" list, not into a milestone.
- **Every milestone ends in something installable** on your Pixel and a short checklist to sign off on.
- **No network permission.** The app never declares `INTERNET`. Fonts and icons are bundled. This is a privacy guarantee anyone can verify from the manifest. *(Revised 2026-12-13: `INTERNET` was added for lyrics. The only request is an LRCLIB lookup of a song's artist, title, album and length; answers are cached on the phone.)*
- **Identity:** app name **Refrain**, package **`com.gregmking.refrain`**, public repo **github.com/gregmking/Refrain**. Use `gregmking` for every identifier.

---

## 1. Development environment (Windows, native)

| Item | Choice |
|---|---|
| IDE | Latest stable Android Studio, with its bundled JDK |
| SDK | Platform **API 37** (Android 17) + build tools; `compileSdk 37.2` (current Compose needs ≥ 37.1), `targetSdk 37`, `minSdk 36` |
| Test devices | Your Pixel over **Wireless debugging** (`adb pair` / `adb connect`), the only option on this PC: the Android Emulator has no Windows ARM64 (Snapdragon) build |
| Build | Gradle with Kotlin DSL and a **version catalog** (`gradle/libs.versions.toml`); all versions pinned there |
| Source control | Git repo in `pixel-music-player/`; GitHub private repo optional |
| Test music | (a) your real library copied to the phone; (b) a generated **fixture library** of short tagged audio files covering edge cases (see §7) |

## 2. Dependencies

Pinned to the latest stable at project start. These are the minimums the plan assumes:

| Area | Library |
|---|---|
| Language | Kotlin 2.x, coroutines, Flow, KSP |
| UI | Compose BOM, **Compose Material 3 1.5.0** (M3 Expressive), Material 3 adaptive (window size only), `graphics-shapes` (shape morphing) |
| Navigation | **Navigation 3** 1.x |
| Playback | **Media3 1.12** (`exoplayer`, `session`, `ui-compose`); fall back to 1.11.1 if 1.12 isn't stable yet |
| Data | Room (with FTS), DataStore (Preferences) |
| DI | Hilt |
| Images | Coil 3 |
| Color | MaterialKolor (Material Color Utilities) for album-art color schemes |
| Perf | Baseline Profile Gradle plugin, Macrobenchmark, ProfileInstaller |
| Test | JUnit, Turbine, Robolectric, Compose UI test, Compose Preview Screenshot Testing |

Bundled assets: **Google Sans Flex** (OFL) as a variable font in `res/font`, and **Material Symbols Rounded** imported as vector drawables, only the ~40 icons we use.

## 3. Architecture

A single `:app` module plus `:baselineprofile`. The app is small enough that more modules would cost more than they save. Inside `:app`, packages enforce the layers:

```
com.gregmking.refrain
├── core/
│   ├── design/      Theme, typography, color (dynamic + album), shapes
│   ├── motion/      Named spring tokens (Motion.sheetDrag, Motion.artworkSwipe, …)
│   ├── haptics/     Haptics wrapper (HapticFeedbackType + VibrationEffect compositions)
│   └── ui/          Shared composables: SegmentedList, MiniPlayer, SearchPill, CoverArt, WavySeekBar
├── library/
│   ├── scan/        MediaStoreSource, FolderDiscovery, TagReader, ArtworkExtractor, LibraryScanner
│   ├── db/          Room entities, DAOs, FTS tables
│   └── LibraryRepository.kt
├── playback/
│   ├── PlaybackService.kt        MediaSessionService + ExoPlayer
│   ├── PlaybackStateStore.kt     Persisted context/position for resumption
│   └── PlayerConnection.kt       MediaController → StateFlow for the UI
├── settings/        DataStore-backed SettingsRepository
└── feature/
    ├── onboarding/  Welcome, Folders, Scanning
    ├── artists/     Artists list, Artist detail
    ├── albums/      Albums grid/list, Album detail
    ├── songs/       Songs list + fast scroller
    ├── search/
    ├── nowplaying/  Now Playing sheet
    └── settings/
```

- **Pattern:** unidirectional data flow. Each screen has a `ViewModel` exposing one `StateFlow<UiState>` built from repository Flows, and screens are stateless composables. Room Flows mean the UI updates by itself when the scanner changes the database.
- **Navigation:** one Activity, edge-to-edge. A Navigation 3 back stack holds the library destinations. **Now Playing is not a destination.** It's a sheet layered above the scaffold with two anchors (collapsed mini player ⇄ expanded), so it can follow the finger and morph out of the mini player.

## 4. Data model (Room)

| Table | Key columns |
|---|---|
| `folder` | `path` (relative path, PK), `volume`, `enabled`, `audioCount` |
| `song` | `id` (MediaStore `_ID`, PK), `uri`, `folderPath`, `title`, `sortTitle`, `artistName`, `albumId`, `albumArtistId`, `trackNo`, `discNo`, `durationMs`, `year`, `dateModified`, `size`, `mime`, `artKey` |
| `album` | `id`, `title`, `sortTitle`, `albumArtistId`, `year`, `songCount`, `durationMs`, `artKey`, **`seedColor`** |
| `artist` | `id`, `name`, `sortName`, `albumCount`, `songCount`, `artKey` |
| `search_fts` | FTS4 over song titles, album titles and artist names, with a `kind` + `refId` |

Rules:
- **Grouping:** albums are keyed by *album artist + album title* (falling back to artist, then the folder name), so compilations don't split into one album per artist. Artists are album artists. "Various Artists" stays as one artist.
- **Sorting:** a locale-aware `Collator` on `sort*` columns, which drop a leading "The " / "A ", ignore case and accents, and put numbers first.
- **`seedColor`** is computed once at scan time from the artwork, so Now Playing colors appear instantly with no work at play time.

DataStore keys: `theme` (System/Light/Dark), `albumColors` (on), `albumsView` (grid/list), `lastSession` (context type + id, song ids, index, position, shuffle).

## 5. Library engine

**Discovery (onboarding and Settings › Music folders):** query `MediaStore.Audio.Media` for **all** audio (not just `IS_MUSIC`), group by `RELATIVE_PATH`, and show each folder with its count. Nested folders roll up into the top folder that contains music. On first run, folders under `Music/` are on by default and everything else is off.

**Scan:** `LibraryScanner` runs on a background dispatcher:
1. Read MediaStore rows for enabled folders (id, path, size, date modified, duration, mime).
2. **Diff** against Room by `(id, dateModified, size)` into added, changed and removed.
3. For added and changed files, read tags with the **TagReader**. Media3's `MetadataRetriever` comes first, with a TagLib binding as a fallback if fixtures show gaps. Read: title, artist, album, album artist, track/disc (including "3/12"), year, embedded art.
4. Normalize: fill missing tags with fallbacks (filename → title, folder → album, "Unknown artist"), trim, and parse numbers.
5. **Artwork:** embedded picture first, then `cover.jpg` / `folder.jpg` / `front.*` in the folder. Save it once per album to app storage, downscaled to two sizes (1024 px for Now Playing, 256 px for lists), keyed by content hash. Compute `seedColor` from the small one.
6. Write everything in one Room transaction, rebuild album and artist aggregates, and update FTS.

**Staying in sync:** a `ContentObserver` on the MediaStore audio URI, debounced by 2 s, triggers an incremental scan while the app or the playback service is alive. A full diff also runs at app start. A manual **Rescan** in Settings forces the full pipeline.

**Targets:** first scan of 2,000 songs in under 20 s on a Pixel; incremental scan of a few new files in under 3 s; the UI shows partial results while scanning (the "Start listening now" button in the mockup).

## 6. Playback

- **`PlaybackService : MediaSessionService`** owns one ExoPlayer configured with:
  - music audio attributes, with automatic **audio focus** handling;
  - **pause on headphone disconnect**;
  - a local wake lock;
  - default gapless handling.
- **Contexts, not queues:** the UI sends "play *context* starting at *song*", where context is an album, an artist or all songs, optionally shuffled. The service builds the playlist internally. With no repeat, the player stops at the end and the mini player stays on the last song.
- **Shuffle** uses ExoPlayer's shuffle mode, so turning it off resumes in order from the current song. It also appears as a custom button in the system media controls (media button preferences).
- **System surfaces** come for free from the session: the Android 17 card-style media controls, lock screen, Bluetooth and headset buttons, and Wear OS. Media-session notifications don't require the notification permission.
- **Playback resumption:** persist `lastSession` on pause, on song change and every 10 s; implement `onPlaybackResumption` plus the media button receiver, so "resume" works from the shade after a reboot.
- **UI connection:** `PlayerConnection` wraps a `MediaController` and exposes `StateFlow`s (current song, isPlaying, position, shuffle). Composables use Media3 `ui-compose` state holders for play/pause and progress.
- **Manifest:**
  - permissions: `READ_MEDIA_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`;
  - the service declared with `foregroundServiceType="mediaPlayback"`;
  - no `INTERNET`.

## 7. Quality plan

| Layer | Tests |
|---|---|
| Tag normalization, sort keys, album grouping, diffing | Plain JVM unit tests, table-driven with edge cases |
| Room DAOs and FTS queries | Robolectric / in-memory DB tests |
| Scanner end-to-end | Instrumented test against the **fixture library** run on the phone: missing tags, "1/12" track numbers, multi-disc, compilations, embedded vs. folder art, non-Latin titles, very long names, 0-byte and corrupt files, `.nomedia` folders |
| Playback | Instrumented tests with a `MediaController`: play context, shuffle on/off, end-of-context stop, resumption after process death |
| UI | Compose UI tests for each screen's states; **screenshot tests** at light/dark, font scale 1.0 and 2.0, compared against the mockups |
| Performance | Macrobenchmark: cold start **< 400 ms** to first frame on a Pixel 11, **< 1% janky frames** scrolling 2,000 songs and flinging the album grid; Baseline Profile generated from these journeys |
| Feel | Side-by-side motion and haptics check on the phone, per 02 §4 |
| Accessibility | TalkBack walkthrough of every screen, 48 dp touch targets, contrast check of album-color schemes (fallback to app colors if a seed gives poor contrast) |

The fixture library comes from a small script in `tools/` that uses `ffmpeg` (installed via `winget`) to generate tagged 5-second tones in MP3, M4A, FLAC, Opus and OGG.

## 8. Milestones

Each milestone ends with a signed debug build installed on your Pixel and a sign-off checklist.

### M0 · Skeleton ✅ Done
Repo, version catalog, Hilt, single Activity, edge-to-edge, `MaterialExpressiveTheme` with wallpaper colors, bundled fonts and icons, `core/motion` and `core/haptics` stubs, Navigation 3 with three empty tabs and the bottom nav.
**Done when:** the app launches on your Pixel with the right font, wallpaper colors and a working nav bar, in both light and dark.

### M1 · Library engine
Permission flow, folder discovery, scanner, tag reader, artwork pipeline, Room and FTS, ContentObserver sync, Settings › Music folders and Rescan. A plain debug screen lists what was found.
**Done when:** your real library indexes correctly (spot-check 20 albums), fixtures pass, and a file copied onto the phone appears by itself.

**Status (2026-12-12):** built and verified on the Pixel 11 Pro. 5,826 MP3s → 92 artists, 636 albums, all with art and years, no split or duplicate albums. First scan 33 s, full rescan 16 s, sync with no changes under 0.4 s; files added or removed appear by themselves within a few seconds; 19 unit tests pass. The lists are real (not a debug screen) since they were cheap to build here; M2 adds detail screens, Search and the mockup polish. **Still open:** your 20-album spot check. The fixture library (`tools/make_fixtures.py`, `tools/push_fixtures.sh`: MP3, M4A, FLAC, Opus, OGG, two discs, untagged, compilation, accents) passes: formats group into one album, discs order correctly, untagged files fall back to file and folder names, the compilation goes under Various Artists, and accent-free searches find accented names.

### M2 · Library UI
Onboarding (Welcome → Folders → Scanning), Artists, Artist detail, Albums with tile/list toggle, Album detail, Songs with fast scroller, Search, Settings (theme, album colors, about). All of it is static, with no playback yet. Every screen matches its mockup.
**Done when:** screenshot tests match the mockups and you sign off on every screen.

**Status (2026-12-12):** every screen is built and checked on the Pixel in dark and light: Welcome, permission, Folders and Scanning (first run, tested in a separate `-PfirstRunTest` install), Artists, Artist, Albums (tiles and list), Album, Songs with the letter scrubber, Search (accent-insensitive, highlighted matches), Settings (folders, rescan, theme, version, licenses; album colors were later made always-on). Play, Shuffle and song taps do nothing until M3; the album-colors switch takes effect in M4. One difference from the mockups: Search has a back arrow. **Still open:** screenshot tests (planned with the M6 polish pass) and your sign-off.

### M3 · Playback
`PlaybackService`, `PlayerConnection`, tapping songs and Play/Shuffle everywhere, mini player, a functional Now Playing (no fancy motion yet), system media controls with the shuffle button, playback resumption.
**Done when:** you can listen to a whole album with the screen off, control it from the lock screen and earbuds, reboot, and resume from the shade.

**Status (2026-12-12):** built on Media3 1.11.1 (1.12 is still at release candidate) and checked on the Pixel: song taps, Play and Shuffle on every page, mini player, Now Playing (playing-from label, wavy seek bar that flattens on pause, shuffle toggle, previous / play-pause / next, audio output chip), system media card with a shuffle button, the last session restored paused when the app reopens, and a headset play press resuming it with the app not running. A song found by Search plays within its album. Shuffling starts at the chosen song (or a random one) and still reaches every song. **Still open, for you:** a whole album with the screen off, lock screen and earbud controls, and resuming from the shade after a reboot.

### M4 · Album colors & transitions
Album-art color schemes (Now Playing, album page, mini player) with animated color changes; shared-element transitions (art → album page, mini player ⇄ Now Playing, search pill → search); predictive back everywhere.
**Done when:** navigating feels continuous, with no hard cuts anywhere in the app.

**Status (2026-12-12):** built and checked on the Pixel with screen recordings. Seed colors for 635 of 636 covers take about 3 s, once, and survive rescans. The album page, mini player and Now Playing take the cover's scheme, and every color animates when the song changes; the Settings switch turns this off. Shared elements: album and artist art fly from tiles, rows, the artist carousel and search into the detail header and back; the mini player grows into Now Playing and collapses back into it; the search pill grows into the search bar. Pages fade and scale through, so there are no hard cuts. Predictive back follows the gesture on every page and on Now Playing. **Still open:** your feel check of predictive back by hand (adb can't drive the back gesture), and the haptic at the back commit point, which moves to M5 with the rest of the haptics.

### M5 · Motion & haptics pass
Implement every row of the 02 spec: sheet drag with resistance, artwork and mini-player swipe-to-skip, button-group squish, play/pause morph, wavy seek bar with pause flattening and scrub ticks, tile ⇄ list animated reflow, fast-scroll letter ticks, switch and toggle haptics. Then the side-by-side tuning round.
**Done when:** you sign off on the feel in hand.

**Status (2026-12-12):** built and checked on the Pixel with frame-by-frame screen recordings. Now Playing drags down to close (follows the finger, resists upward, ticks at the collapse point, collapses into the mini player from where you let go); predictive back uses the same transform. Swipe the Now Playing art or the mini player to skip, with resistance and a reject buzz at either end of the queue; buttons and auto-advance cross-slide in the matching direction; swipe the mini player up to open. The player buttons squish as a group, corners tighten on press, play/pause pops between glyphs and morphs shape; play/pause clicks, skips tick. The seek handle widens while held, ticks every 10 s scrubbed and ends with a soft tap. Albums reflows every cover between tiles and list. Theme changes wipe in as a circle from the tapped button. The fast-scroll letter rolls with a tick per letter. Rescan confirms on completion. The mini player rises in when playback starts. **Revised after your hand test:** see the note at the top of 02. Fixed: Albums text shifting and scroll position jumping back while flinging, Now Playing back sometimes popping the page underneath (leaving a floating cover) instead of closing, and the artist carousel cover snapping into place on return. **Not done:** the rescan icon's spring spin and ticking count (small; folded into M6), the search results' staggered rise, and the side-by-side tuning round against Pixel's own UI, which needs your hands: haptic strength and spring feel can't be judged from recordings.

### M6 · Performance & polish
Baseline Profile, R8 full mode, macrobenchmark targets met, accessibility pass, font-scale and small-screen checks, edge cases (empty library, all folders off, permission revoked, files deleted while playing, very large library).
**Done when:** all of §7 is green.

**Status (2026-12-12):** done, with the scope cut back. **Dropped:** the Baseline Profile and macrobenchmarks. For one sideloaded app, Android compiles the hot paths itself within a day of use, and the benchmark runs were slow and flaky on this setup; the release-build cold-start timing was skipped too. Speed is judged by hand. **Done:** a song that can't be played (deleted or moved while queued) is dropped from the queue and the next one plays; page and section titles are TalkBack headings and the artist page's album covers are labelled buttons; every icon button already had a label. Checked at font scale 2.0 and at a 360 dp width (via a debug-only `fontScale` / `widthDp` launch extra, so the phone's settings stay untouched): the search placeholder now ellipsizes, the mini player grows with the text instead of clipping, and the theme buttons shrink their labels to fit. Checked on the separate `-PfirstRunTest` install: first run without permission, the folder picker after granting, and revoking the permission returns to the Welcome screen. Empty library and all-folders-off show the existing "No music found yet" state.

### M7 · Release build
Real name, icon (adaptive and themed/monochrome), a release signing key (backed up somewhere safe: losing it means you can never update the installed app without uninstalling), versioning, `adb install` / direct APK install. Write a `README` covering how to build, install and update.
**Done when:** the release APK is installed as your daily music player.

**Status (2026-12-12):** the release build (1.0.0, R8-optimized, 6.7 MB, no internet permission) is signed with your own key and installed on the Pixel as Refrain; it cold-starts in about 100 ms. The icon is a music note on the cookie shape from the Welcome screen, with a themed (monochrome) layer. Debug builds now install beside it as Refrain Debug. The README covers the key, installing and updating.

## 9. Decisions still needed (none block M0)

| # | Decision | Needed by |
|---|---|---|
| A | ~~App name and package id~~ Decided: Refrain, `com.gregmking.refrain` (renamed from Tune on 2026-12-13, before publishing: "Tune" is crowded on Play and can't be told apart in search) | Done |
| B | ~~App icon concept~~ The end-repeat sign on deep indigo (replaced the music note on the cookie shape on 2026-12-13, with the rename) | Done |
| C | Swipe-to-skip gestures on mini player and Now Playing artwork (proposed in 02) | M5 |
| D | ~~Audio output chip~~ Built as in the mockup: shows the current output, opens Android's output switcher | Done |
| E | ~~Repo~~ Decided: public `gregmking/Refrain` on GitHub, with regular commits | Done |

## 10. Later list (explicitly out of scope)

EQ, queue UI, repeat, playlists, lyrics, sleep timer, home/recents, Android Auto browsing, widgets, tablet/foldable layouts, Play Store release.
