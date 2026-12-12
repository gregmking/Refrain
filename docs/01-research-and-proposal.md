# Local Music Player for Pixel: Research & Technical Proposal

_Phase 1 of planning · researched 2026-12-12 · next: [mockups](https://claude.ai/artifact/M2FiLhP7gZyGKjQF59kSAp), [motion & haptics](02-motion-and-haptics.md), [build plan](03-build-plan.md)_

## 0. Product goal

A local-files music player that looks and feels like a Google first-party Pixel app: Material 3 Expressive, dynamic color, Google motion and type. It has a deliberately tiny feature set:

- Choose device folders to import and sync from
- Artists, Albums, Songs, and Settings, with search and shuffle
- A simple, attractive Now Playing screen
- Nothing else: no EQ, no queue UI, no home/recents/recommendations, no sleep timer, no ads

---

## 1. Platform landscape (December 2026)

| Item | Current state | What it means for us |
|---|---|---|
| **Android 17 (API 37)** | Stable on Pixel 6 and later since June 16, 2026. QPR1 shipped in September and QPR2 with the November Pixel Drop. | Target and compile against API 37. |
| **Pixel 11 / 11 Pro / 11 Pro XL / 11 Pro Fold** | Launched August 12, 2026 with Tensor G6, shipped on Android 17. | This is the reference device. The Fold matters (see the large-screen row). |
| **Material 3 Expressive (M3E)** | Rolled out to Pixel 6+ in Sept 2025 (Android 16 QPR1). It's now the system look, and most Google apps have adopted it. | This is the design language we have to match. |
| **System media controls** | Android 17 QPR1 replaced the swipeable shade/lock-screen media carousel with **card-based** media controls: the active player plus small cards for inactive sessions that you tap to switch. | We get these for free from a correct `MediaSession`. Our artwork, metadata, and custom buttons (shuffle) appear there. |
| **Large-screen rule change** | Apps targeting API 37 lose the opt-out: on screens ≥600dp the system **ignores** orientation locks, `resizeableActivity`, and aspect-ratio limits. | The app *must* lay out well on the Pixel Fold and Pixel Tablet. We'll design adaptive layouts from day one. |
| **Edge-to-edge / predictive back** | Edge-to-edge has been mandatory since targeting API 35. Predictive back is the default system gesture. | Draw behind the system bars, and support the predictive-back "peek" when collapsing Now Playing. |

## 2. Libraries & APIs (latest versions)

### UI
| Library | Version | Use |
|---|---|---|
| **Jetpack Compose + Compose Material 3** | **1.5.0 stable** (Nov/Dec 2026); 1.6.0-alpha02 is in progress | The entire UI. 1.5.0 is the release where most M3E components went stable. |
| **Navigation 3** | 1.0 stable since Nov 2025 | Back stack, plus the Scenes API for list-detail layouts on Fold/Tablet. |
| **Material 3 adaptive** (`WindowSizeClass`) | stable | Swaps the nav bar for a rail and adds two-pane layouts on large screens. |
| **Google Sans Flex** | Open-sourced under OFL 1.1 (Nov 2025) | Google's own UI typeface. Bundling it is the single biggest "looks first-party" win. |
| **Material Color Utilities** (or MaterialKolor, which is built on it) | stable | Builds a full M3 color scheme from album art, so Now Playing is tinted by the art like Pixel's own media player. |
| **Coil 3** | stable | Artwork loading and caching, with a custom fetcher for embedded art. |

**M3E components that are stable in Compose M3 1.5.0 and that we'd use:**
- `MaterialExpressiveTheme`, expressive color scheme, `MotionScheme` (spring-based motion tokens)
- `ShortNavigationBar` / `WideNavigationRail` (M3E's shorter nav bar and its large-screen counterpart)
- `MediumFlexibleTopAppBar` / `LargeTopAppBar` with scroll collapse
- `SearchBar` + `ExpandedFullScreenSearchBar` (the M3 search split)
- Expressive / **segmented `ListItem`** (the grouped, rounded list style in the Android 16/17 Settings app)
- `ButtonGroup`, `ToggleButton`s, `SplitButton`
- `WavyLinearProgressIndicator` / `WavyCircularProgressIndicator`
- `FloatingToolbar`, `HorizontalFloatingToolbar`
- `Slider` (new stateful API), multi-browse `Carousel`

**Still experimental in 1.5.0. We can use them, with an opt-in annotation:** `MaterialShapes` (the 35 expressive shapes and shape morphing, e.g. the "cookie" play button), `LoadingIndicator`, and `AppBarWithSearch`.

### Playback
| Library | Version | Use |
|---|---|---|
| **Jetpack Media3** (ExoPlayer + Session) | **1.11.1 stable**; 1.12.0-rc01 (Nov 25, 2026), so 1.12 stable is imminent | Playback engine, `MediaSessionService`, the system notification, lock screen, Bluetooth/headset buttons, and playback resumption. |
| `media3-ui-compose` / `-material3` | ships with 1.11 | State holders (`rememberPlayPauseButtonState`, `rememberCurrentMediaItemState`, progress state) that wire our own Compose UI to the player. 1.11 also adds a stock `MiniController`. We'll use the state holders and draw our own visuals. |

What Media3 gives us with little code:
- Gapless playback (MP3 with LAME/iTunes info, AAC/M4A, FLAC, Opus, Vorbis), audio focus handling, and pausing when headphones disconnect ("becoming noisy").
- System media controls in the new A17 card UI, with **shuffle as a custom media button** through media button preferences (these APIs become stable in 1.12).
- **Playback resumption**: after a reboot, or after the app is killed, the shade still offers "resume last song". We need to implement `onPlaybackResumption` and a media button receiver.
- Bluetooth, car head-unit, and Wear OS controls through the session.

### Storage & library indexing

There are two Android mechanisms for "pick folders to sync from":

| | **A. MediaStore + `READ_MEDIA_AUDIO`** | **B. Storage Access Framework (`OpenDocumentTree`)** |
|---|---|---|
| Permission UX | One system "Allow access to music and audio" dialog | No permission. The user picks a folder in the system file picker and taps "Use this folder". |
| Folder picker | **We build it**: a list of every folder that contains audio, each with a checkbox or toggle | The system picker, one folder per launch |
| Speed | Very fast, because the system has already indexed everything | Slow on large libraries (each file walked through DocumentsContract) |
| Auto-sync | `ContentObserver` on MediaStore means new files appear on their own | Manual rescans only |
| Metadata quality | MediaStore's parser is weak: album artist, multi-artist, and disc numbers are often wrong | We'd parse tags ourselves anyway |

**Recommendation: A, plus our own tag parsing.** Use MediaStore to *discover* files and detect changes, then read each file's tags ourselves (Media3's `MetadataRetriever` or a TagLib binding) for accurate album artist, track/disc numbers, year, and embedded art. Cache everything in **Room**. The folder picker becomes an in-app screen of toggles, the same pattern as Google Photos' Backup → "Back up device folders". That reads as more first-party than bouncing out to the file manager. The trade-off is one permission dialog at onboarding.

### Rest of the stack
- **Kotlin 2.x + coroutines/Flow**, single-Activity app
- **Room** (library index), **DataStore** (settings), **Hilt** (DI)
- **Baseline Profiles + R8 full mode**. Jank-free scrolling and a fast cold start do as much for the "premium" feel as visuals do.
- **SDK levels:** `targetSdk/compileSdk 37`, **`minSdk 33`** (Android 13). That gives one storage-permission model (`READ_MEDIA_AUDIO`) and covers every Pixel that still gets updates, plus most other modern phones if you ever share it. If you'd rather be Pixel-only, `minSdk 35` simplifies a little more.

---

## 3. Google apps to mirror

| Reference app | What to borrow |
|---|---|
| **Pixel system media player** (shade / lock screen) | Album-art-derived color, the **squiggly seek bar** that animates while playing, and the morphing play/pause shape. Our Now Playing should feel like a full-screen version of this. |
| **YouTube Music** (Now Playing, album pages) | Layout proportions for Now Playing (big art, title/artist block, scrubber, controls), and the album header with Play/Shuffle buttons. We'd skip its queue, lyrics, and related tabs. |
| **Google Photos** | Library grid density and the albums view; the **device-folders toggle list** for our folder selection; collapsing large headers. |
| **Android 16/17 Settings app** | The **segmented, grouped list** style for our Settings page. |
| **Files by Google** | M3E nav, how it uses `WideNavigationRail` on large screens, and a pill toolbar in place of FABs. |
| **Recorder** | A minimal, content-first playback screen with expressive overflow sheets in place of crowded toolbars. |
| **Clock** | M3E FAB shapes (square-rounded large FAB). |

Google's M3E rule that shapes our layout: **floating toolbars should not share a screen with a bottom nav bar.** Primary tabs get the nav bar, and detail pages (album/artist) get contextual action toolbars or button groups.

---

## 4. Proposed app structure (input to mockups)

**Navigation**
- Phone: `ShortNavigationBar` with **Artists · Albums · Songs**, plus a persistent **mini player** docked above it.
- Fold/Tablet: `WideNavigationRail` with list-detail panes (e.g. the album list on the left, the album's tracks on the right).
- **Search:** a search bar at the top of each library tab that expands to full screen and searches artists, albums, and songs together, with grouped results.
- **Settings:** an icon/avatar slot in the top bar, as Google apps do, not a fourth tab. _(Decision for you, see §6)._

**Screens**
1. **Onboarding:** welcome → grant audio access → choose folders → initial scan, using the wavy progress / `LoadingIndicator`.
2. **Artists:** list with circular artist art (taken from the first album's art); tap opens the artist's albums, then their songs.
3. **Albums:** 2-column art grid (3–4 on Fold/Tablet). Album detail has a large art header, a `ButtonGroup` with **Play / Shuffle**, and the track list.
4. **Songs:** A–Z list with a fast-scroll letter thumb and a **Shuffle all** button at the top.
5. **Now Playing:** full-screen sheet that expands from the mini player with a shared-element artwork transition. Colors come from the art. It has big artwork, title and artist (tap the artist to open their page), a squiggly seek slider, a shape-morphing play/pause between previous and next, and a shuffle toggle (no repeat). Predictive back or a swipe down collapses it.
6. **Settings:** Folders (the toggle list and a "Rescan" action), Theme (System/Light/Dark), "Use album colors in Now Playing", and About.

**Playback semantics without a queue:** tapping a song plays that context (the album, artist, or Songs list) from that song onward, and shuffle shuffles that context. The queue exists internally, but there's no UI to view or edit it.

---

## 5. Risks & notes
- **Tag edge cases:** "Various Artists" compilations, multi-artist tags, and files with no tags. We need a defined fallback (album artist → artist → folder name).
- **ALAC/WMA formats:** platform decoder support varies. We'd verify ALAC on Pixel, or add Media3's FFmpeg decoder extension if needed.
- **Name & icon:** it must not use Google's trademarks or branding. It should *feel* first-party without claiming to be.
- **Media3 1.12** should be stable before we write session code. It stabilizes the media-button-preference APIs we need for the shuffle button.

## 6. Decisions

| # | Topic | Decision (2026-12-12) |
|---|---|---|
| 1 | Folder model | **In-app folder list.** MediaStore + `READ_MEDIA_AUDIO`, with our own screen of folders that contain audio, each with a toggle. Auto-syncs through a MediaStore observer. We parse tags ourselves. |
| 2 | Settings placement | **Top-bar icon.** Not a tab. |
| 3 | Repeat | **Shuffle only.** No repeat toggle; playback stops at the end of the context. |
| 4 | Default tab | **Artists** |
| 5 | Distribution | **Personal sideload for now.** No Play Store work (privacy policy, listing) yet. |
| 6 | Large screens | **Slab phones only.** The layout should be generally responsive (font scaling, small and large phones, landscape that doesn't break), but there are no Fold/Tablet-specific layouts. The A17 resizability rule only applies to ≥600dp screens, so it doesn't affect slab phones. |
| 7 | Tile/list view | **Albums only.** A two-segment toggle (tiles / list) under the title; the choice is remembered. Artists and Songs stay lists. |
| 8 | Motion & haptics | **First-class requirement.** Spring-based M3E motion and haptics on every interaction. See [02-motion-and-haptics.md](02-motion-and-haptics.md). |

Consequences:
- Navigation: `ShortNavigationBar` only, no `WideNavigationRail` and no list-detail scenes. Tabs: **Artists · Albums · Songs**, with Artists first.
- With sideload-only use on a current Pixel, `minSdk` can go up to **36** (Android 16) to drop compatibility code. Raise it to 33 again only if the app ever ships more widely.

---

## Sources
- Android 17 stable: [Android Authority](https://www.androidauthority.com/android-17-stable-rollout-features-3675016/), [Google blog](https://blog.google/products-and-platforms/platforms/android/android-17-features/), [Beebom (QPR2)](https://gadgets.beebom.com/news/android-17-qpr2-stable-update-pixel-phones-features)
- A17 media controls redesign: [9to5Google](https://9to5google.com/2026/05/20/android-17s-media-player-carousel-gets-a-card-based-redesign-in-qpr1-beta-3/), [Android Authority](https://androidauthority.com/android-17-new-media-app-switcher-ui-3669602/)
- Pixel 11: [Google blog](https://blog.google/products-and-platforms/devices/pixel/google-pixel-11-pro-xl/)
- A17 resizability: [Android Developers](https://developer.android.com/blog/posts/prepare-your-app-for-the-resizability-and-orientation-changes-in-android-17)
- Compose Material 3 releases: [developer.android.com](https://developer.android.com/jetpack/androidx/releases/compose-material3), [Android Headlines](https://www.androidheadlines.com/2026/12/compose-material-3-expressive-stable-material-2-deprecated.html)
- Media3: [1.11 blog](https://android-developers.googleblog.com/2026/08/media3-1-11-whats-new.html), [releases](https://developer.android.com/jetpack/androidx/releases/media3), [1.10 blog](https://android-developers.googleblog.com/2026/03/media3-110-is-out.html), [Media controls](https://developer.android.com/media/implement/surfaces/mobile), [Background playback](https://developer.android.com/media/media3/session/background-playback)
- Storage: [Access media files](https://developer.android.com/training/data-storage/shared/media)
- Navigation 3: [stable announcement](https://developer.android.com/blog/posts/jetpack-navigation-3-is-stable)
- Google Sans Flex: [9to5Google](https://9to5google.com/2025/11/18/google-sans-flex-font-available/), [Making Google Sans Flex](https://design.google/library/google-sans-flex-font)
- M3E in Google apps: [9to5Google recap](https://9to5google.com/2025/12/27/recap-material-3-expressive/), [toolbars](https://9to5google.com/2025/05/18/material-3-expressive-toolbars/), [Files](https://9to5google.com/2025/08/18/files-m3-expressive-redesign/), [YouTube Music Now Playing](https://9to5google.com/2026/04/23/youtube-music-split-now-playing-redesign/)
- Color from art: [Material Color Utilities](https://github.com/material-foundation/material-color-utilities/), [MaterialKolor](https://github.com/jordond/MaterialKolor)
