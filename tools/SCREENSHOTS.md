# Store screenshots

The Play listing and the README use the same images, in
`fastlane/metadata/android/en-US/images/`. They're made from a demo library of made-up artists,
covers drawn by a script, and lyrics written for it, so nothing on the listing is anyone else's
work.

1. **Make the demo library** (needs ffmpeg):

   ```sh
   python tools/make_showcase.py <ffmpeg> <out>
   adb push "<out>/Refrain Demo" /sdcard/
   adb shell content call --method scan_volume --uri content://media --arg external_primary
   ```

   It's a top-level folder of its own, so it can be the only folder included.

2. **Install the debug build**, which sits beside the release app with its own data, so your
   own library and settings stay as they are: `./gradlew installDebug`. In its setup, include
   only *Refrain Demo*.

3. **Turn on demo mode** for a clean status bar: `tools/demo_mode.sh on`.

4. **Capture** each screen in `SHOTS` (in `tools/store_images.py`), full screen, into one folder:

   ```sh
   adb exec-out screencap -p > raw/now_playing.png
   ```

   - `now_playing`: *Lanternlight* by Juniper Vale, playing
   - `lyrics`: the same song with lyrics open, about 1:30 in, with no line under the top buttons
   - `albums`: the Albums tab
   - `artist`: Juniper Vale
   - `album`: *Northbound* by The Quiet Engines
   - `search`: a search for "la"
   - `settings`: Settings

5. **Frame them**: `python tools/store_images.py <ffmpeg> raw`. This writes the phone screenshots
   and the feature graphic.

6. `tools/demo_mode.sh off`. Then remove the demo music from the phone, or keep it for next time.

Tablet screenshots (7" and 10") follow the same steps on a tablet or a tablet emulator, saved to
`sevenInchScreenshots/` and `tenInchScreenshots/`.
