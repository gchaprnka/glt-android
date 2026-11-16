# GLT Android — Handoff

_Last updated: 2026-11-15_

Greg Local Time (GLT) is a clock where sunset is always at a fixed time (default 20:00).
This repo is the Android app. The website at `~/Documents/GitHub/Greg-local-time`
(`index.html`) is the reference implementation.

## Current state

- Branch `main`, in sync with `origin/main` (github.com/gchaprnka/glt-android).
- Repo lives at `~/Developer/glt-android` (moved out of iCloud-synced `~/Documents`).
- 71 unit tests pass; debug build and lint OK. Runs on the `Medium_Phone_API_37.0` emulator.
- **Settings** (committed `764df1c`): gear → bottom sheet with manual lat/lon, "Use my location",
  sunset target (`TimePickerDialog`), 12/24-hour toggle. Verified on the emulator, including
  persistence across force-stop/relaunch.
- **Real clock screen** (committed `0c670f0`): sky gradient + horizon + sun dot
  (port of `updateSky`), GLT clock, "Greg Local Time · right now", location line with
  coloured source tag, UTC / device-local / offset row, website palette everywhere.
  Checked in previews (day/sunset/night) and on the emulator, portrait and landscape.
- **Home-screen widget** (2026-11-15): `widget/GltWidget.kt`. Two picker entries: "Greg Local
  Time" (2×2) and "GLT wide" (4×1); both resize and pick a layout from their size: SQUARE
  (stacked), WIDE (one row) or LARGE (3+ rows, adds UTC / local / offset). Checked on the
  emulator at 2×2, 4×1, 4×2 and 4×3: correct GLT time for Sydney, ticks on its own, sky/sun
  right, tap opens the app, settings changes show immediately, neutral "GLT" loading state.
- **Lock-screen widget** (2026-11-15): both widgets declare `widgetCategory="home_screen|keyguard"`.
  On the lock screen (`OPTION_APPWIDGET_HOST_CATEGORY` has KEYGUARD) the place name and
  coordinates are hidden, since anyone holding the locked phone could read them; GLT, the eyebrow and
  the sky stay. Unit-tested only: **not seen running**. The lock-screen hub ("Glanceable hub")
  is behind the read-only `com.android.systemui.communal_hub` flag, which is off on both the
  API 37 phone image and the API 35 Play Store *tablet* image (`user` builds, can't be overridden).
  Needs a real device with "Widgets on lock screen" (e.g. Pixel Tablet / recent Pixel).
- **Website extras** (2026-11-15): checked on the emulator: GPS fix in Sydney showed
  "Darlinghurst, New South Wales — 33.87°S, 151.21°E (GPS)" (Android gives the suburb), map link
  appeared and opens the browser, settings section renders with sharing off. Sharing itself was
  only unit-tested (enabling it would publish a real point).
  - Place name via the platform `Geocoder`, shown as "Sydney, New South Wales — 33.87°S, …".
  - Opt-in public map sharing (settings → "Public map"), mirroring the iPhone app's policy rules.
  - "see where GLT is being used →" link after a GPS fix; "View the map" / "Privacy policy"
    links in settings. No tip jar (Greg's call).
  - Backups: preferences yes, location no (two DataStore files).
  - Privacy policy: Android wording added to the **local** `Greg-local-time/privacy.html`;
    not committed or published.

### Commits

| Commit | What |
|---|---|
| `129540f` | GLT core algorithm (port of web JS) + unit tests |
| `2f3da1a` | Android Studio project scaffold |
| `eafd918` | Project setup: theme, launcher icon, Gradle config |
| `c3b05a1` | Persist daily offset (DataStore) + device location |
| `6eb877d` | Re-anchor offset when location moves to a different zone |
| `764df1c` | Settings sheet: manual location, sunset target, 12/24-hour clock |
| `0c670f0` | Real clock screen: sky, sun, UTC / local / offset row, website palette |

### Code map (`app/src/main/java/com/greglocaltime/glt/`)

| File | Role |
|---|---|
| `core/GltCalculator.kt` | Plain Kotlin, no Android APIs. NOAA sunset, 9-day linear-fit smoothing, UTC-anchored offset on the branch closest to the previous offset. Line-by-line port of the website's "Ported solar / GLT core". |
| `core/DailyOffset.kt` | `recomputeOffsetIfNeeded`: computes the offset at most once per UTC day (port of the website function of the same name). |
| `data/GltSettings.kt`, `data/SettingsRepository.kt` | Two DataStore files: `glt_location` (coords, source, offset + the day *and target* it's for, place name + its coords, last map share; excluded from backup) and `glt_prefs` (target, clock format, map opt-in; backed up). |
| `location/PlaceNamer.kt` | `GeocoderPlaceNamer`: platform reverse geocoding, "Place, Region", 10 s timeout, null on failure. |
| `widget/GltWidget.kt` | Classic `AppWidgetProvider` (not Glance, see Decisions). Redraws the sky bitmap and refreshes the offset every 30 min, on resize and on settings changes; the clock is a `TextClock`. |
| `widget/WidgetLayout.kt` | Pure: size → SQUARE / WIDE / LARGE, clock text size, when to shorten eyebrow/place. |
| `widget/WidgetClock.kt` | Pure helpers: GLT offset → "GMT±hh:mm" zone ID; TextClock patterns for the app's 12/24 h choice. |
| `map/PublicMap.kt` | Map/privacy URLs, 0.1° JS-style rounding, hourly limit, `FirestoreMapPointUploader` (same REST call as the website's `logVisit`). |
| `location/DeviceLocationProvider.kt` | One-shot **coarse** location via `LocationManagerCompat` (no Play services), 10 s timeout, falls back to last known fix. Behind a `LocationProvider` interface. |
| `ui/GltViewModel.kt` | Combines settings + location status; checks every 30 s for a new UTC day and recomputes; looks up place names; shares GPS fixes to the map when opted in. |
| `ui/GltScreen.kt` | Main screen: sky, GLT clock, location line, UTC / local / offset row, gear button. Day/sunset/night previews. |
| `ui/Sky.kt` | Pure port of `updateSky`: `skyState(gltMinutes, target)` → gradient colours, sun x, sun opacity. |
| `ui/SkyBackground.kt` | Canvas drawing of the sky; CSS-like transitions (2 s colours, 1 s sun). `HORIZON_Y = 0.62`. |
| `ui/theme/` | Website palette (Ink, Dusk, Horizon, Glow, Paper, Slate); always-dark Material scheme, no dynamic colour. |
| `ui/SettingsSheet.kt` | `ModalBottomSheet` port of the website's "Location & settings" panel. |
| `ui/Formatting.kt` | Pure helpers: GLT time / target formatting (12/24 h), coordinate parsing and validation. |

Tests (`app/src/test/...`): `GltCalculatorTest` (13), `DailyOffsetTest` (6),
`GltViewModelTest` (16, in-memory DataStore + fake location), `FormattingTest` (9), `SkyTest` (5),
plus the template example test.

## Decisions

1. **The website JS is the source of truth** for the algorithm. Kotlin must match it
   within 0.01 minutes. Expected test values were generated by running the verbatim JS
   with `osascript -l JavaScript` (Node isn't installed). The generator script was in
   `/tmp/glt-golden/golden.js` and may be gone; it's easy to recreate from `index.html`.
2. **JS quirks kept on purpose** (could be revisited):
   - Always divides by 365, even in leap years.
   - Near polar day/night the 9-day fit uses only days with a sunset and can drift
     (Tromsø jumps ~108 min in early December, then holds through polar night).
   - With no previous offset and no sunset, falls back to `round(lon/15)` hours.
   - Uses JS `Math.round` semantics (halves round up, e.g. -2.5 → -2) via `jsRound`.
3. **One intentional deviation from the website:** when the location changes to a
   different nominal zone (`round(lon/15)`), the saved offset is dropped and the new
   offset is anchored on the new zone. Without this, Baltimore → Sydney gave -12.59 h
   instead of +11.41 h, and since the app saves the offset it would stick. Same-zone
   moves still anchor on the previous offset, as the website does. Keep deviations like
   this out of `GltCalculator` (which stays identical to the JS).
4. **Location:** coarse permission only, no Play services. Asks once per launch.
   The automatic lookup at launch doesn't override a manually entered location; tapping
   "Use my location" always does. Default/fallback is Baltimore (39.29, -76.61).
5. **Settings behaviour:** the clock format is `null` (follows the device's 12/24 h setting)
   until chosen. The website defaults to 12 h. A manual location cancels an in-flight GPS lookup.
   Re-saving identical coordinates, or the same target, doesn't invalidate today's offset.
   No icons library: the gear is a vector drawable (`res/drawable/ic_settings.xml`).
6. **Clock screen deviations from the website** (visual only):
   - Secondary text is translucent paper with a soft ink shadow, not slate: slate is nearly
     invisible on the daytime sky.
   - Content is centred in the sky *above* the horizon (62%) so the line and sun don't cross the
     text on tall phones; on short screens it scrolls past.
   - Clock size is `clamp(51dp, 13% width, 128dp)` and at most 20% of height (landscape);
     sized in dp, so it ignores the font-scale setting (it's already huge).
   - Nothing but the sky is drawn until DataStore has loaded (`GltUiState.loaded`), to avoid a
     flash of the Baltimore/8 PM defaults.
   - Location status messages only appear in the settings sheet, as on the website.
   - Footer text not ported; privacy link lives in settings. Tip jar skipped on purpose.
7. **Place names:** platform `Geocoder` (Google on most phones) instead of the website's
   BigDataCloud. Looked up for GPS and manual locations, once per location per session; the
   default location uses the fixed "Baltimore, MD", like the website. Region is the full
   `adminArea` ("Maryland"); Android gives no short code.
8. **Public map sharing** follows the privacy policy's iPhone rules, not the website: opt-in,
   off by default; GPS fixes only (never manual/default); rounded to 0.1° with JS rounding;
   at most once an hour (recorded only on success); no place name, device ID or account.
   The document keeps the website's shape with `city: ""` because the Firestore rules aren't in
   any repo here and may expect it. Opting in shares the current GPS location right away if due.
   Never enable it while testing on an emulator: it publishes a real point.
9. **Data split for backups:** the offset stores the target it was computed for
   (`offset_target_minutes`), so changing the target only touches the prefs file. Old
   `glt_settings` data from dev builds is not migrated (app unreleased).
10. **Widget clock:** a `TextClock` in a custom "GMT±hh:mm" zone shows GLT and is ticked by the
    launcher, so no app process or minute-by-minute updates are needed. Zone offsets are whole
    minutes, so the widget's minute can flip up to 30 s before/after the app's (no seconds shown).
    That's why it's a classic `AppWidgetProvider` + XML: Glance has no TextClock (it would need
    `AndroidRemoteViews`) and would add a dependency. The 30-minute update (the minimum)
    redraws the sky and recomputes the daily offset from the *saved* location, so it stays right
    if the app isn't opened; it never asks for GPS. The picker preview is static ("8:00 PM" at
    sunset) because a live TextClock there would show device time. Narrow widgets drop "GLT ·"
    and the region so text fits.
11. **Dependencies added:** DataStore Preferences 1.3.0, lifecycle runtime/viewmodel
   compose 2.11.0 (lifecycle bumped from 2.6.1), core-ktx 1.19.1, coroutines-test 1.11.0.

## Next steps

1. ~~Settings~~: done (`764df1c`).
2. ~~Real clock screen~~: done (`0c670f0`).
3. ~~Home-screen widget sizes~~: done. Lock-screen widget: code done, needs a real-device check
   (see Current state). Then Wear OS (the iPhone app has a watch app and complications).
4. ~~Website extras~~: done. **Before shipping:** review and publish the privacy-policy edit
   in the website repo, and do one real sharing test on a phone (then check map.html).
5. **Play Data Safety form** (when publishing): location shared (approximate, optional,
   for app functionality/public map), not linked to identity; location sent to Google for
   place names.
6. ~~Backups~~: done (location excluded).
7. Optionally move `~/Documents/GitHub/Greg-local-time` out of iCloud too
   (`mv ~/Documents/GitHub/Greg-local-time ~/Developer/`).

## Build & test notes

- No system Java. Prefix Gradle with
  `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
- Tests: `./gradlew :app:testDebugUnitTest`. Build: `./gradlew :app:assembleDebug`.
  If `./gradlew` via the agent's shell hangs without starting, the IDE's `gradle_build` tool works.
- The IDE deploy tool timed out; installing with
  `~/Library/Android/sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk` works.
- If the emulator crashed, the next start can hang on a hidden crash-report consent dialog
  (`Showing crashdialog to get consent` in its log). Move `/tmp/android-$USER/emu-crash-*.db`
  aside and cold-boot with `-no-snapshot-load`. Kill emulator/adb by PID, not `pkill -f`
  (that matches and kills the calling shell too).
- AVDs: `Medium_Phone_API_37.0` (main) and `medium_tablet` (API 35 Play Store tablet image,
  created 2026-11-15 to look for the lock-screen hub; ~2.5 GB, delete if not needed). On the
  tablet AVD a swipe lock was enabled (`locksettings set-disabled false`).
- Emulator mock location: `adb emu geo fix <lon> <lat>` (e.g. `151.21 -33.87` for Sydney).
- Tapping the permission dialog via adb is flaky (it animates in). Use
  `adb shell pm grant/revoke com.greglocaltime.glt android.permission.ACCESS_COARSE_LOCATION`
  and `pm set-permission-flags ... user-set user-fixed` to simulate "Don't allow".
- iCloud sync previously created `* 2.xml` duplicates in `app/build/`, breaking the build.
  Fixed by moving the repo; if it ever recurs, `./gradlew clean`.
- Pushing from the agent's shell once got a 403; since 2026-11-15 it works. If it fails again,
  push from Android Studio.
