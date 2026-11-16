# GLT Android — Handoff

_Last updated: 2026-11-15_

Greg Local Time (GLT) is a clock where sunset is always at a fixed time (default 20:00).
This repo is the Android app. The website at `~/Documents/GitHub/Greg-local-time`
(`index.html`) is the reference implementation.

## Current state

- Branch `main`; `origin/main` is at `6eb877d`, so the commits after it are not pushed
  (pushing works from Android Studio, not from the agent's shell).
- Repo lives at `~/Developer/glt-android` (moved out of iCloud-synced `~/Documents`).
- 61 unit tests pass; debug build and lint OK. Runs on the `Medium_Phone_API_37.0` emulator.
- **Settings** (committed `764df1c`): gear → bottom sheet with manual lat/lon, "Use my location",
  sunset target (`TimePickerDialog`), 12/24-hour toggle. Verified on the emulator, including
  persistence across force-stop/relaunch.
- **Real clock screen** (committed `0c670f0`): sky gradient + horizon + sun dot
  (port of `updateSky`), GLT clock, "Greg Local Time · right now", location line with
  coloured source tag, UTC / device-local / offset row, website palette everywhere.
  Checked in previews (day/sunset/night) and on the emulator, portrait and landscape.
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
10. **Dependencies added:** DataStore Preferences 1.3.0, lifecycle runtime/viewmodel
   compose 2.11.0 (lifecycle bumped from 2.6.1), core-ktx 1.19.1, coroutines-test 1.11.0.

## Next steps

1. ~~Settings~~: done (`764df1c`).
2. ~~Real clock screen~~: done (`0c670f0`).
3. ~~Website extras~~: done. **Before shipping:** review and publish the privacy-policy edit
   in the website repo, and do one real sharing test on a phone (then check map.html).
4. **Play Data Safety form** (when publishing): location shared (approximate, optional,
   for app functionality/public map), not linked to identity; location sent to Google for
   place names.
5. ~~Backups~~: done (location excluded).
6. Optionally move `~/Documents/GitHub/Greg-local-time` out of iCloud too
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
- Emulator mock location: `adb emu geo fix <lon> <lat>` (e.g. `151.21 -33.87` for Sydney).
- Tapping the permission dialog via adb is flaky (it animates in). Use
  `adb shell pm grant/revoke com.greglocaltime.glt android.permission.ACCESS_COARSE_LOCATION`
  and `pm set-permission-flags ... user-set user-fixed` to simulate "Don't allow".
- iCloud sync previously created `* 2.xml` duplicates in `app/build/`, breaking the build.
  Fixed by moving the repo; if it ever recurs, `./gradlew clean`.
- Pushing from the agent's shell got a 403 (its GitHub credentials lack write access);
  pushing from Android Studio worked.
