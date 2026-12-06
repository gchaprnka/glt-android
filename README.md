# Greg Local Time (Android)

A clock where the sun always sets at the same time (8:00 PM by default). GLT works out each day's
offset from your location's sunset, so evenings feel the same all year round.

- The clock over a sky that follows the sun, with UTC, your local time and today's GLT offset
- Location from GPS, a place picked by name, or typed coordinates
- A daily alarm set in GLT
- Home-screen widgets
- An optional, anonymous public map of where GLT is used ([privacy policy](https://greglocaltime.com/privacy.html))
- A Wear OS app with a watch face complication (Google Play version)

Website: <https://greglocaltime.com>

## Versions

The phone app has two build flavors:

| Flavor | Package | Notes |
|---|---|---|
| `play` | `com.greglocaltime.glt` | Google Play. Sends settings to the Wear OS app (Google Play services). |
| `fdroid` | `com.greglocaltime.glt.fdroid` | No proprietary libraries, so no watch sync. Installs alongside the Play version. |

The public map, in both versions, stores anonymous points in Google Cloud Firestore through its web API.

## Building

Requires JDK 17+ and the Android SDK.

```sh
./gradlew :app:assembleFdroidRelease   # F-Droid flavor
./gradlew :app:bundlePlayRelease       # Google Play bundle
./gradlew test                         # unit tests
```

Release builds are signed only if a git-ignored `keystore.properties` is present; otherwise they're unsigned.

Modules: `:core` (pure Kotlin GLT calculations, shared), `:app` (phone), `:wear` (Wear OS, Play only).

## License

Copyright (C) 2026 Greg Chaprnka

This program is free software: you can redistribute it and/or modify it under the terms of the GNU
General Public License as published by the Free Software Foundation, version 3.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even
the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the [GNU General
Public License](LICENSE) for more details.
