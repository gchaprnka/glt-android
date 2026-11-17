# GLT Android — Handoff

_Last updated: 2026-11-16_

Greg Local Time (GLT) is a clock where sunset is always at a fixed time (default 20:00).
This repo is the Android app (phone + Wear OS). The website at `~/Documents/GitHub/Greg-local-time`
(`index.html`) is the reference implementation. Its `privacy.html` also covers the iPhone app.

## ▶ Where to pick up: Wear OS settings sync (code + unit tests done; end-to-end needs a paired phone)

Greg's order: widget sizes ✅ → lock-screen widget ✅ (code; real-device check pending) → **Wear OS**.

### Wear plan (agreed with Greg 2026-11-15)

1. ✅ **`:core` module** (committed `7d8a72f`, pushed): shared plain-Kotlin code for phone + watch.
2. ✅ **`:wear` app**: verified on the Wear OS 7.0 emulator (2026-11-16), see below.
3. ✅ **Complication**: verified on the emulator's default face ("Offhand").
4. 🟡 **Phone → watch settings sync** (Wearable Data Layer): target sunset, 12/24 h and the
   phone's location (Greg 2026-11-16: "watch on phone location is good"). Unit-tested; **not yet
   seen working end-to-end** (see below).
5. ✅ **Wear widget** (Glance Wear / Remote Compose, alpha): verified on the emulator
   (2026-11-16), debug and release. See "Wear widget" below.

### Wear widget (2026-11-16)

- `wear/.../widget/GltWearWidget.kt`: `GltWearWidgetService` (+ `@AssociateWithGlanceWearWidget`),
  `GltWearWidget.provideWidgetData` reads `WearRepository` (refreshing the offset), builds a
  `GltWidgetModel`, returns `document(model)`. Content: eyebrow "SUNSET 8:00 PM", big GLT time
  (+ AM/PM), LARGE adds coordinates and offset; static dusk→ink gradient; tap opens the app.
- **The time ticks on the host:** a Remote Compose expression over `RemoteTimeVariables.minuteOfDay`
  and `utcOffsetSeconds` (local − UTC offset + GLT whole-minute offset, mod 1440). Verified
  flipping 6:06 → 6:07 on the minute with the app not running, and the UTC-offset sign on an
  EST emulator. Only public APIs: `RemoteContext.FLOAT_*` ids and `RemoteFloat op Float` operators
  are `@RestrictTo` (lint error) — use `RemoteTimeVariables` and `x op 1f.rf`.
- Updates: `GltWearWidget.updateAll` (wraps `triggerUpdateAll`, logs failures) is called with the
  complication refresh from `WearViewModel` (offset/target/format/location change) and
  `PhoneSettings.apply`.
- Manifest service with `BIND_TILE_PROVIDER` + `BIND_WIDGET_PROVIDER`; `res/xml/glt_widget_info.xml`
  (SMALL + LARGE, preferred LARGE); picker PNGs `res/drawable-nodpi/glt_widget_preview_{small,large}.png`
  (448×168, 464×288) rendered from `GltWidgetCatalogPreview` (`GltWearWidgetPreviews.kt`, fixed
  Baltimore data). Re-render and replace them if the layout changes.
- Emulator: `android run --type=WEAR_WIDGET --apks=<debug apk> --activity=<service>` adds it
  (debug builds only; the debug surface rejects release builds — add via the carousel instead).
  Only the SMALL container was seen on the emulator; LARGE only in previews.
- Versions: glance-wear 1.0.0-alpha22, compose-remote 1.0.0-alpha23, wear-compose-remote-material3
  1.0.0-alpha15.

### Long complication

Not verifiable on the emulator: its only faces (Offhand, Perfunctory, Superficial) have no
LONG_TEXT slot. Check on a real watch face with a wide slot.

### Settings sync (2026-11-16)

- `:core` `SyncedSettings`: path `/glt/settings`, keys `target_sunset_minutes` (Int),
  `clock_format` (Int: 0 = follow device, 12, 24, since DataMap has no nullable boolean), and
  `latitude`/`longitude` (Double, left out while the phone is on the default Baltimore location);
  `fromValues` rejects a missing/out-of-range target and drops an incomplete/invalid location.
- **Location rule** (2026-11-16, after Greg OK'd "watch on phone location" and the staleness
  follow-up): a location entered by hand on the phone always wins. Otherwise the newest fix wins,
  phone's or watch's (timestamps: phone `location_fix_millis` from `SettingsRepository`, watch
  `Location.time`). The watch only looks up its own fix when there's no phone location or the
  phone's GPS fix is over 24 h old (`SyncedSettings.phoneLocationWins`,
  `WearState.needsOwnFix`), because the phone only gets a fix when its app is opened. Re-reading an
  older phone item at app start doesn't undo a newer watch fix. All checks are inside the DataStore
  edit (atomic). An item without a location hands location back to the watch. Phone locations use
  the same re-anchor rule (`moveTo`). Extra keys: `location_manual` (Boolean),
  `location_fix_millis` (Long). `PhoneSettings.decode` (DataMap) isn't unit-tested (Android class;
  no Robolectric) — check it end-to-end.
- Phone: `watch/WatchSettingsPublisher.kt` (`DataLayerWatchSettingsPublisher`: urgent
  `putDataItem`, failures only logged at debug, tag `GltWatchSync`). `GltViewModel` publishes
  `(target, use24HourClock, location unless DEFAULT)` at start (catch-up) and on change;
  offset/place-name changes aren't sent.
- Watch: `data/PhoneSettings.kt`: `PhoneSettingsListenerService` (manifest: `DATA_CHANGED`,
  `wear://*/glt/settings`) saves settings, recomputes the offset, refreshes complications;
  `PhoneSettings.fetch` pulls the latest item when the app opens (`WearViewModel`).
  `WearRepository` stores target + clock format and `offset_target_minutes` (like the phone: a new
  target makes today's offset stale but keeps it as the anchor; older offsets with no recorded
  target count as made for 20:00). Screen + complication use the synced format, else the watch's own.
- Deps: `play-services-wearable` 20.0.1 + `kotlinx-coroutines-play-services` (both apps). This is
  the first Play-services dependency in the phone app (location still doesn't use Play services).
- Tests: core `SyncedSettingsTest` 7, app `GltViewModelTest` +2, wear `WearRepositoryTest` 10,
  `WearViewModelTest` 4. Totals: core 41, app 40, wear 17.
- On the emulator: the new watch build runs fine with no phone (defaults, no crash).
  **End-to-end not checked**: the phone AVD has no Wear OS companion app (needs a Play Store
  sign-in, Greg's step). To test: install the Wear OS app on the phone, pair with Android Studio's
  Device Manager → "Pair Wearable", install both debug APKs (same debug key, so the Data Layer
  accepts them), change the target / 24 h on the phone, and check the watch app + complication.
- Privacy: the phone's location goes to the user's own watch via Google Play services' Data
  Layer. **Local** `Greg-local-time/privacy.html` edited 2026-11-16 (date, short version, a Wear OS
  paragraph after the Android one, Third parties); not committed or published, Greg to review.

### Wear files (committed as WIP on 2026-11-16, see the latest commit)

- `settings.gradle.kts` (modified: `include(":wear")`), `gradle/libs.versions.toml` (modified:
  `wearCompose = 1.7.1`, `wearComplications = 1.3.0`, `wearToolingPreview = 1.0.0` + library aliases).
- `wear/build.gradle.kts`: namespace `com.greglocaltime.glt.wear`, **applicationId
  `com.greglocaltime.glt`** (same as phone: Play pairs them; Data Layer needs it), minSdk 30,
  target/compile 37, depends on `:core`.
- `wear/src/main/AndroidManifest.xml`: `android.hardware.type.watch`, coarse location,
  `com.google.android.wearable.standalone=true`, `WearActivity`, `GltComplicationService`
  (SHORT_TEXT, LONG_TEXT, `UPDATE_PERIOD_SECONDS=3600`).
- `wear/src/main/java/com/greglocaltime/glt/wear/`
  - `WearActivity.kt`: `LocalAmbientModeManager` provided at the top, `GltWearTheme`,
    `AppScaffold(timeText = { TimeText() })`, asks for coarse location once per launch.
  - `WearViewModel.kt`: `WearUiState(state, loaded, permissionDenied)`; refreshes the offset per
    UTC day / after location changes; calls `GltComplicationService.requestUpdate` when the
    offset changes.
  - `WearClockScreen.kt`: `ScreenScaffold` + non-scrolling content. Interactive: sky canvas
    (horizon at 70 %, sun), eyebrow "SUNSET 8:00 PM", big auto-sized `hh:mm` (`BasicText` +
    `TextAutoSize`, so it never needs scrolling at large fonts) with small ":ss AM", coordinates,
    offset in glow colour. Ambient: black, no sky, no seconds, `AmbientTickEffect` (~1/min).
    Previews: Day (large round), Sunset (small round), Ambient. All three rendered fine.
  - `data/WearRepository.kt`: DataStore `glt_wear_location` (lat, lon, fromDevice, offset,
    offset day). Same re-anchor rule as the phone (drop offset when the nominal zone changes).
    Target is fixed at the default 20:00 until sync exists. `refreshOffsetIfNeeded(now)`.
  - `data/WearLocation.kt`: one-shot coarse fix, providers `fused` → network → gps, 15 s
    timeout, last-known fallback.
  - `complication/GltComplicationService.kt`: `SuspendingComplicationDataSourceService`.
    Text is a `TimeFormatComplicationText` in the GLT zone (`android.icu.util.TimeZone` with
    `gltTimeZoneId`, NOT `java.util.TimeZone`, which doesn't compile), so the watch face ticks
    GLT itself. SHORT: "h:mm"/"H:mm", title "GLT". LONG: "h:mm a"/"HH:mm", title
    "GLT · sunset 8:00 PM". Monochrome sun icon, tap opens the app. Preview data = Baltimore.
  - `theme/GltWearTheme.kt`: website palette in a Wear M3 `ColorScheme`.
- `wear/src/main/res/`: strings, `drawable/ic_glt_sun.xml` (complication icon),
  launcher `mipmap-anydpi/ic_launcher.xml` (adaptive + monochrome) with vector foreground and
  sunset-gradient background, `xml/backup_rules.xml` + `data_extraction_rules.xml` (exclude the
  location file, like the phone).

Build status (2026-11-16, after the ambient fix): `:wear:assembleDebug` ✓, `:wear:lintDebug` ✓,
`:core:test` 34 ✓, `:app:testDebugUnitTest` 38 ✓, `:wear:testDebugUnitTest` 3 ✓.

### Emulator check (2026-11-16, AVD `Wear_Large_Round_API_37.0`)

- Launch with default Baltimore: GLT 6:54 AM at 08:47 UTC, offset -1.88 h ✓.
- `adb emu geo fix 151.21 -33.87` + relaunch → 33.86°S (coarse fuzzing), +11.39 h, GLT 8:11 PM
  at 08:48 UTC, sun on the horizon just after sunset ✓ (re-anchor works, no -12.59 h).
  The fix can arrive after the app's one-shot request on first boot; a relaunch picks it up.
- Ambient (`input keyevent KEYCODE_SLEEP`): black, no sky/seconds, dim text ✓.
  **Bug found and fixed:** ambient redraws only on the device minute, but GLT minutes roll over
  mid-minute (+11:23:24 → at :36), so the ambient clock lagged up to a minute. Ambient now uses
  the whole-minute offset (`displayOffsetMinutes`, same rounding as the complication zone);
  verified it flips 8:18 → 8:19 on the device tick. Test: `wear/src/test/.../DisplayOffsetTest`.
  After ~1 min in ambient the system returns to the watch face (normal for non-ongoing apps).
- Complication: long-press face → pencil → swipe to the slots page → tap a slot → scroll the
  list to "Greg Local Time". Shows sun icon + "8:15", correct for the rounded offset; ticked
  8:14 → 8:15 on the face; tap opens `WearActivity` ✓. Only SHORT_TEXT seen (the face's slots);
  LONG_TEXT not exercised.

### Next steps for Wear

1. Greg: pair the emulators (or real devices) and check sync end-to-end (see above), including
   that a manual location on the phone moves the watch.
2. Greg: review/publish the privacy-policy edit (see above).
3. On real devices also check: the LARGE widget, the long complication, the release builds.
4. Before Play: a release signing config, Wear screenshots, "Wear OS" + complication/widget
   mentioned in the store listing (Play's top Wear rejection reasons).

<!-- old step list, superseded:
4. Then: Data Layer sync of phone settings (target sunset, clock format; decide whether the
   watch should use the phone's location / manual location). Privacy policy: the watch uses
   location only on-device and sends nothing, so no policy change is needed for this stage.
   A synced manual location would still be on-device only.
5. Then: Wear widget (Glance Wear). The `wear-widgets` skill has the setup; it's alpha.
-->

## Current state (phone)

- Branch `main`, in sync with `origin/main`; latest commit is the WIP `:wear` module (on top of
  `7d8a72f`, the `:core` extraction). Repo: `~/Developer/glt-android`.
- **Settings** (`764df1c`): bottom sheet with manual lat/lon, "Use my location", sunset target,
  12/24 h, public map section.
- **Clock screen** (`0c670f0`): sky gradient + horizon + sun (port of `updateSky`), GLT clock,
  location line, UTC / local / offset row, website palette.
- **Website extras** (`2fbd862`): Geocoder place names, opt-in public map sharing (iPhone policy
  rules), map/privacy links, backups exclude location. Sharing only unit-tested (enabling it on an
  emulator would publish a real point).
- **Home-screen widget** (`7914f9b`, sizes `0838419`): "Greg Local Time" (2×2) and "GLT wide"
  (4×1) entries; layout by size: SQUARE / WIDE / LARGE (adds UTC / local / offset). Checked on
  the emulator at 2×2, 4×1, 4×2, 4×3.
- **Lock-screen widget** (`135d728`): `widgetCategory="home_screen|keyguard"`; on the keyguard the
  place/coordinates are hidden. Unit-tested only, **not seen running**: the lock-screen hub is
  behind the read-only `com.android.systemui.communal_hub` flag, off on the API 37 phone image
  and the API 35 Play Store tablet image. Needs a real Pixel with "Widgets on lock screen".
  Greg can't test on a Pixel yet.
- Privacy policy: Android wording added to the **local** `Greg-local-time/privacy.html`
  (6 small edits; iPhone parts unchanged). Greg accepted the diff in the IDE; not committed or
  published from here.

### Commits (newest first)

| Commit | What |
|---|---|
| (latest) | Wear: ambient GLT on whole minutes; emulator-verified app + complication |
| `aa4f206` | WIP: Wear OS app + complication |
| `7d8a72f` | Extract shared `:core` module for the watch app |
| `135d728` | Lock-screen widget category; hide place/coordinates on the keyguard |
| `0838419` | Widget sizes: wide (4×1) and large layouts, GLT wide entry, loading layout |
| `7914f9b` | Home-screen widget |
| `2fbd862` | Place names, opt-in public map sharing, map/privacy links, backup rules |
| `0c670f0` | Real clock screen |
| `764df1c` | Settings sheet |
| `6eb877d` | Re-anchor offset when location moves to a different zone |
| `c3b05a1` | Persist daily offset (DataStore) + device location |
| `eafd918`, `2f3da1a`, `129540f` | Project setup, scaffold, GLT core algorithm |

## Code map

### `:core` (`core/src/main/kotlin/com/greglocaltime/glt/core/`, plain Kotlin JVM, `kotlin-jvm` plugin)

| File | Role |
|---|---|
| `GltCalculator.kt` | NOAA sunset, 9-day linear-fit smoothing, UTC-anchored offset. Line-by-line port of the website's JS. `epochDayOf`, `jsRound`, `nominalZoneOffsetMinutes` are public. |
| `DailyOffset.kt` | `recomputeOffsetIfNeeded`: at most once per UTC day (port of the JS function). |
| `Sky.kt` | `skyState(gltMinutes, target)` → gradient colours, sun x, sun opacity (port of `updateSky`). |
| `ClockFormat.kt` | `ClockText`, `formatGltTime`, `gltMinutesOfDay`, `formatZoneTime`, `zoneLabel`, `formatMinutesOfDay`, `formatCoordinates`. |
| `GltTimeZone.kt` | `gltTimeZoneId(offset)` → "GMT±hh:mm" (whole minutes, normalised to ±12 h) for system-drawn clocks (phone TextClock, watch complication). |

Tests (`core/src/test/...`): GltCalculator 13, DailyOffset 6, Sky 5, ClockFormat 7, GltTimeZone 3.

### `:app` (`app/src/main/java/com/greglocaltime/glt/`)

| File | Role |
|---|---|
| `data/GltSettings.kt`, `data/SettingsRepository.kt` | DataStore `glt_location` (coords, source, offset + its day *and target*, place name, last map share; not backed up) and `glt_prefs` (target, clock format, map opt-in; backed up). `refreshOffsetIfNeeded` shared by app and widget. |
| `location/DeviceLocationProvider.kt` | One-shot coarse location, no Play services. |
| `location/PlaceNamer.kt` | `GeocoderPlaceNamer` ("Place, Region"). |
| `map/PublicMap.kt` | Map/privacy URLs, 0.1° rounding, hourly limit, Firestore REST uploader. |
| `ui/GltViewModel.kt` | Settings + location; daily recompute; place names; opt-in map share; asks widgets to redraw on displayed changes. |
| `ui/GltScreen.kt`, `ui/SkyBackground.kt`, `ui/SettingsSheet.kt`, `ui/theme/` | Clock screen, sky drawing, settings sheet, palette. |
| `ui/Formatting.kt` | Coordinate entry/parsing only (clock formatting moved to `:core`). |
| `widget/GltWidget.kt` | `GltWidgetProvider` (+ `GltWideWidgetProvider`), render, sky bitmap, TIMEZONE_CHANGED/TIME_SET handling. |
| `widget/WidgetLayout.kt` | Size → SQUARE/WIDE/LARGE, clock text size, short eyebrow/place, `widgetShowsPlace` (keyguard). |
| `widget/WidgetClock.kt` | TextClock patterns for 12/24 h. |

Tests (`app/src/test/...`): GltViewModelTest (~25), PublicMapTest, WidgetLayoutTest, WidgetClockTest,
FormattingTest, example test: 38 total.

## Decisions

1. **The website JS is the source of truth** for the algorithm; Kotlin matches it within 0.01 min.
   Keep deviations out of `GltCalculator`.
2. **JS quirks kept on purpose:** divide by 365 in leap years; polar-region 9-day fit drift;
   no-sunset fallback `round(lon/15)` h; JS `Math.round` via `jsRound`.
3. **One algorithmic deviation:** moving to a different nominal zone drops the saved offset so the
   new one anchors on the new zone (else Baltimore → Sydney gives -12.59 h). Same rule on the watch.
4. **Location:** coarse only, no Play services; asked once per launch; automatic lookup never
   overrides a manual location; default Baltimore (39.29, -76.61).
5. **Settings:** clock format `null` = follow device; manual location cancels an in-flight GPS
   lookup; re-saving identical values doesn't invalidate the offset.
6. **Clock screen deviations from the website** (visual): muted paper + ink shadow instead of slate
   text; content above the 62 % horizon; clock sized in dp; only the sky until DataStore loads.
7. **Place names:** platform Geocoder (Google), not BigDataCloud. Default location = "Baltimore, MD".
8. **Public map sharing:** iPhone policy rules (opt-in, GPS only, 0.1°, hourly, no ID/place);
   document keeps `city: ""`. Never enable on an emulator.
9. **Backups:** location file excluded (phone and watch); offset stores the target it was made for.
10. **Widget clock:** `TextClock` in a "GMT±hh:mm" zone, ticked by the launcher (classic
    `AppWidgetProvider`, not Glance). 30-min refresh redraws the sky and recomputes the offset from
    the saved location. Static picker previews; neutral "GLT" loading layout (no TextClock, which
    would show device time before the zone is set).
11. **Lock screen:** hide place/coordinates on the keyguard.
12. **Wear:** follows the phone's target, 12/24 h and location (Data Layer); own location only
    without a phone location; same applicationId as the phone; non-scrolling
    clock screen with auto-sized time; ambient = black/no sky/no seconds; complication uses a
    time-format text in the GLT zone so the face ticks it.
13. **Dependencies:** DataStore 1.3.0, lifecycle 2.11.0, core-ktx 1.19.1, coroutines-test 1.11.0,
    Compose BOM 2026.02.01 (material3 1.4.0), Wear Compose 1.7.1, complications data source 1.3.0,
    wear-tooling-preview 1.0.0. AGP 9.5.1, Kotlin 2.2.10, compileSdk/targetSdk 37.

## Other open items

1. Lock-screen widget: verify on a real Pixel with "Widgets on lock screen".
2. Before shipping: publish the privacy-policy edit (website repo); do one real public-map sharing
   test on a phone and check `map.html`; fill in the Play Data Safety form (approximate location
   shared optionally for the public map, not linked to identity; location sent to Google for place names).
3. Optionally move `~/Documents/GitHub/Greg-local-time` out of iCloud.

## Play Store prep (2026-11-16)

- Listing text, App content answers (Data safety, content rating, target audience), Wear opt-in
  steps and release/closed-test steps are in Greg's Claude doc "Greg Local Time — Play Store
  listing kit" (https://claude.ai/artifact/13uBpL4Ugux1w9xTwfWaCa).
- Assets in `play/` (see `play/README.md`): 512 icon, 1024×500 feature graphic, 4 phone and 4 Wear
  screenshots from the release builds on the emulators.
- The phone launcher icon was still the template's Android robot; it now uses the watch's
  sunset-sun adaptive icon (template webp mipmaps deleted; minSdk 26 so adaptive covers all).
  Not yet seen on a launcher (the phone emulator's launcher stopped responding).
- Release signing: both modules read `keystore.properties` (git-ignored: storeFile,
  storePassword, keyAlias, keyPassword) into an `upload` signing config; without it release
  builds stay unsigned. Greg creates the upload key (command in the doc).
- Merged release manifests: phone COARSE_LOCATION + INTERNET, watch COARSE_LOCATION; no AD_ID.
- Phone Settings sheet and manual coordinates checked in the release build on the emulator.

## Release builds (2026-11-16)

- The template's `optimization { packageScope = androidx/kotlin/kotlinx }` (experimental, and
  missing `android.r8.gradual.support=true`) produced a watch release build that **crashed at
  launch** (`IllegalAccessError` in `kotlin.sequences`). Both apps now use full R8
  (`optimization { enable = true }`). Watch release checked on the emulator: app, location
  lookup, complication OK. Phone release: launches, clock ticks, watch sync fails gracefully
  (`API_UNAVAILABLE`, debug log); settings sheet not exercised (emulator System UI hung).
- Local release test: zipalign + `apksigner` with `~/.android/debug.keystore` (needs
  `JAVA_HOME` = Studio's JBR). No release signing config exists yet (needed for Play).
- versionCodes (changed 2026-11-16): phone and watch share one package on Play, so codes must be
  unique across both. The phone uses odd codes (1 shipped, 3 = 1.1 with the built-in map) and
  the watch even ones (2). Each release takes the next unused number of its parity; never reuse
  or lower one. (The watch was 371_000_001 before, from the Wear packaging guide's
  targetSdk-prefixed scheme.)

## Build & test notes

- No system Java: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
- **Use the IDE's `gradle_build` tool** (e.g. `:core:test :app:testDebugUnitTest :wear:assembleDebug`).
  `./gradlew` launched from the agent's shell often hangs without starting.
- After adding a module or catalog entries, run the IDE's Gradle sync, or previews and the editor
  won't see the new code.
- Install with `~/Library/Android/sdk/platform-tools/adb install -r <apk>`.
- Emulators started with `nohup … & disown` from the agent shell sometimes die when the call
  ends; a `run_shell_command` with `runInBackground = true` session keeps them alive.
  Running the phone and watch emulators together can hang the phone's System UI.
- Emulator mock GPS can lag/stick (geo fix accepted but providers keep the old fix); it caught
  up a few minutes later.
- Start emulators detached: `nohup ~/Library/Android/sdk/emulator/emulator -avd <name>
  -no-snapshot-load -no-snapshot-save -no-boot-anim > /tmp/x.log 2>&1 < /dev/null & disown`.
  If a previous emulator crashed, move `/tmp/android-$USER/emu-crash-*.db` aside first (a hidden
  crash-report dialog otherwise blocks boot). Kill emulator/adb by PID, never `pkill -f`
  (it kills the calling shell). If `adb` hangs, kill `pgrep -x adb` and `adb start-server` detached.
- AVDs: `Medium_Phone_API_37.0` (main), `medium_tablet` (API 35 Play Store tablet, ~2.5 GB, made
  for the lock-screen hub check; swipe lock enabled; can be deleted), `Wear_Large_Round_API_37.0`
  (Wear OS 7.0, `system-images/android-37.0/android-wear-signed/arm64-v8a`, 454×454 round). The
  `android` CLI has no Wear profile, so its `config.ini` was hand-written in `~/.android/avd/`.
- Wear: KEYCODE_HOME on the face opens the app list (BACK returns). `android layout --flat` lists
  picker entries with centres; swipe slowly to scroll.
- Launcher automation: long-press needs `motionevent DOWN`, ~1.5 s wait, `motionevent UP`; check the
  screen after every step (taps drift when menus close). Widget picker: home long-press →
  Widgets → search "Greg".
- Emulator mock location: `adb emu geo fix <lon> <lat>`. Permissions: `adb shell pm grant ...`.
- `git push` from the agent's shell works (once 403'd; fall back to Android Studio if so).
