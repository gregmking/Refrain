# Motion & Haptics Spec

_Phase 2 of planning · 2026-12-12 · companion to [01-research-and-proposal.md](01-research-and-proposal.md) and the [mockup canvas](https://claude.ai/artifact/M2FiLhP7gZyGKjQF59kSAp)_

The goal is that every touch feels physical: things follow your finger, resist when pushed past a limit, settle with a spring, and give a small, well-placed tap in your hand. That is what makes Pixel's own UI feel premium (notification swipe resistance, recents bouncing at the end of the list, the volume slider ticking). We reuse the same building blocks Google uses instead of inventing our own feel.

> **Revised 2026-12-12 after hand testing.** Speed and smoothness come first; motion follows Google's standard components and APIs rather than custom effects. Dropped: the theme circular reveal (it re-drew the whole app every frame), the custom tile ⇄ list reflow (it broke fast scrolling; Albums now uses the standard `animateItem()`), the shared element on the artist page's album carousel (its items resize while scrolling), and haptics on Play, Shuffle, play/pause, skip and seek scrubbing. Haptics stay on switches and toggles, segmented buttons, fast-scroll letters, gesture thresholds, reject and scan complete. Where a table below disagrees, this note wins.

> **Revised again 2026-12-12: no animation may block input or draw over another page.** Shared-element transitions are gone: album and artist art no longer fly between pages, the search pill no longer morphs into the search bar, and the mini player no longer grows into Now Playing. They drew in an overlay above every page, so a cover could land on a row that had since scrolled, linger over Now Playing, or keep an invisible page catching touches until it settled. Now Playing slides up and away as a sheet (placement, not a drawn-only transform, so touches always land on what's visible), and a page you leave stops taking touches as soon as it has faded. Swiping the Now Playing artwork to skip is also gone; the mini player keeps it. Later the same day: Now Playing follows the finger 1:1 (no shrinking while dragged) and hands the release speed to a critically damped spring, closing on a downward flick (Material's 125 dp/s) or past the collapse point; Albums tiles ⇄ list swaps with a quick fade instead of items moving; lists end their fling once it has all but stopped, and the artist carousel snaps one album per swipe with a short settle, so a tap right after a swipe opens what it lands on. Haptics are back on play/pause, skip, Play and Shuffle (a key-press tap), with a light tick every 5% scrubbed on the seek bar and a soft tap on release.

## 1. Principles

1. **Springs, not durations.** All motion uses physics springs from Material 3 Expressive's `MotionScheme` (`MaterialTheme.motionScheme`), not fixed-time easing curves. Springs keep their velocity when interrupted, so a gesture can be reversed mid-animation and never "jumps".
2. **Two kinds of spring, always picked deliberately.**
   - **Spatial** (`defaultSpatialSpec` / `fastSpatialSpec` / `slowSpatialSpec`) for anything that moves, resizes or changes shape. These overshoot slightly. That's the "bounce".
   - **Effects** (`defaultEffectsSpec` / `fastEffectsSpec`) for color, opacity and blur. These never overshoot, because a color that overshoots looks like a glitch.
3. **Follow the finger 1:1, then hand off to a spring.** While dragging, the element is glued to the touch point. On release, the fling velocity feeds into the spring, so a hard flick travels further and lands with more energy.
4. **Resistance past the limit.** Dragging beyond the useful range gets progressively harder (rubber-banding), then springs back on release. This is what the notification shade does.
5. **Haptics mark moments, not motion.** A tap at a threshold, a toggle, a step, a confirmation. Never buzz continuously, never vibrate on plain navigation.
6. **Respect the system.** Honor the "Remove animations" accessibility setting (springs snap instantly), the system "Touch feedback" haptic toggle (use `HapticFeedbackType` / `performHapticFeedback`, which already obey it), and keep everything at 120 Hz with Baseline Profiles so nothing stutters.

## 2. The toolkit (what we build it with)

| Need | API |
|---|---|
| Spring tokens | `MaterialTheme.motionScheme` (Compose Material 3 1.5): spatial & effects specs, default/fast/slow |
| Morphing button shapes on press | M3E `ButtonDefaults.shapes(...)` / `IconButtonDefaults.shapes()`: pressed shape is built in |
| Button group "squish" | M3E `ButtonGroup`: the pressed button widens and neighbours compress, built in |
| Organic shapes and morphs | `MaterialShapes` + `Morph` (graphics-shapes library); experimental in 1.5, opt-in |
| Drag with snap points & resistance | `AnchoredDraggableState` (Compose foundation), spring settle |
| List edge feel | Android's **stretch overscroll** (system default on Android 12+, `OverscrollEffect` in Compose), the same edge effect Google's apps use |
| Shared element / container transforms | `SharedTransitionLayout` + `Modifier.sharedElement` / `sharedBounds` |
| Layout-change animation (tile ⇄ list) | `LookaheadScope` + `Modifier.animateBounds`, `LazyGrid`/`LazyColumn` `animateItem()` |
| Predictive back | Navigation 3 + `PredictiveBackHandler`. The page shrinks and peeks back as you swipe, the Android 15+ system behavior |
| Haptics (standard) | Compose `LocalHapticFeedback` with `HapticFeedbackType.Confirm`, `Reject`, `ToggleOn`, `ToggleOff`, `SegmentTick`, `SegmentFrequentTick`, `GestureThresholdActivate`, `GestureEnd`, `LongPress`, `ContextClick` |
| Haptics (signature moments) | `VibrationEffect.Composition` primitives (`CLICK`, `TICK`, `LOW_TICK`, `THUD`, `QUICK_RISE`, `SPIN`), and on Android 16+ the envelope API (`BasicEnvelopeBuilder`) for custom-shaped buzzes. Pixel's actuator supports all of these. |

## 3. Interaction-by-interaction

### Global
| Interaction | Motion | Haptic |
|---|---|---|
| Any button press | Corners tighten (M3E pressed shape), spring back on release | None (the system tap sound/feel only where Android already provides it) |
| Tab switch (Artists/Albums/Songs) | Content fade-through; nav indicator pill stretches horizontally into place (spatial spring) | None (Google's nav bars don't buzz) |
| Open artist / album | Tapped artwork **container-transforms** into the detail header (shared element), list fades in under it | None |
| Back from detail | Predictive back: page shrinks with rounded corners as you swipe; releasing past the threshold flies it back into its tile | `GestureThresholdActivate` when the swipe passes the commit point |
| Scroll to top/bottom of any list | Stretch overscroll, released with a spring | None |
| Fling hard into list end | Content compresses and rebounds (stretch absorbs the fling velocity) | None |

### Mini player
| Interaction | Motion | Haptic |
|---|---|---|
| Tap or swipe up | Mini player **grows into Now Playing**: artwork shared element scales up, background color sweeps from the mini player tint, controls slide in with staggered springs. Follows the finger when dragged | `GestureThresholdActivate` when the drag passes the "will open" point |
| Swipe left/right on it | Song info slides with the finger; past the threshold the next/previous song slides in; short of it, it springs back with resistance | `GestureThresholdActivate` at threshold |
| Play/pause | Button morphs shape (rounded square ⇄ pill), icon cross-morphs | Light `CLICK` primitive |
| New song starts | Artwork and title cross-slide in the swipe direction; tint color animates (effects spring) | None |

### Now Playing
| Interaction | Motion | Haptic |
|---|---|---|
| Drag down to close | Whole sheet follows the finger with resistance, artwork shrinks back toward the mini player; release past half-way → spring collapse; otherwise spring back up | `GestureThresholdActivate` at the collapse point |
| Predictive back gesture | Same collapse, driven by the back swipe | Same |
| Swipe on artwork | Skip next/previous with the artwork carried by the finger; resistance at the first/last song of the context | `GestureThresholdActivate` at threshold; `Reject` if there's no next song |
| Play/pause | Wide button morphs between pill (paused) and rounded square (playing) with overshoot; neighbours squish (`ButtonGroup`) | `CLICK` |
| Next/previous | Pressed button widens, neighbours compress, artwork cross-slides | `TICK` |
| Seek bar | Ripple wave animates while playing, **flattens smoothly** when paused (amplitude spring, not a cut); thumb widens while held | `SegmentFrequentTick` every 10 s scrubbed; `GestureEnd` on release |
| Shuffle toggle | Shape morphs (circle ⇄ rounded square), fill crossfades | `ToggleOn` / `ToggleOff` |
| Album colors change between songs | Whole scheme animates over ~400 ms with the effects spring, never a hard cut | None |
| Audio output chip | Taps open Android's own output switcher (system animation) | None |

### Library screens
| Interaction | Motion | Haptic |
|---|---|---|
| Shuffle button | Button squish, then mini player rises in from below with a spatial spring | `Confirm` |
| **Tile ⇄ list toggle (Albums)** | Each cover **animates from its tile position and size to its row position and size** (`animateBounds`); titles reflow; the selected toggle segment morphs to full-round | `SegmentTick` |
| Fast-scroll (Songs) | Thumb grows on touch; letter bubble pops in with overshoot and its letter rolls as you pass sections | `SegmentTick` on each new letter |
| Search open | Search pill container-transforms into the full-screen search; keyboard rises with it | None |
| Search results | Results rows enter with a short staggered rise (`animateItem`) as you type; no jumping | None |

### Setup & settings
| Interaction | Motion | Haptic |
|---|---|---|
| Folder switches, Album colors switch | Thumb slides and grows with a spring; check icon morphs in | `ToggleOn` / `ToggleOff` |
| Theme picker (Light/Dark/System) | Selected segment morphs to full pill; app re-themes with a circular reveal from the tap point | `SegmentTick` |
| First scan | Morphing loading shape; wavy progress; on completion the shape morphs into a check | `Confirm` on completion |
| Rescan library | Icon spins with a spring stop; result count ticks up | `Confirm` when done |

## 4. Tuning process

Motion only feels "first-party" after side-by-side tuning on a real Pixel. During the build:
1. Build each interaction with the default M3E tokens first.
2. Record it next to the Pixel equivalent (notification swipe, recents, Settings switches, the shade's media player) at 120 fps and compare frame by frame.
3. Adjust only through a small set of named app tokens (e.g. `Motion.sheetDrag`, `Motion.artworkSwipe`) so tuning one place updates every use.
4. Feel-test haptics in hand. Pixel actuators make the difference between `TICK`, `CLICK` and `LOW_TICK` obvious, and anything stronger than a light click should be rare.
