# F-Droid

The `fdroid` build flavor has no proprietary libraries (no Google Play services, so no watch sync) and its
own package name, `com.greglocaltime.glt.fdroid`, so it installs alongside the Play version.
Store listing text and images: `fastlane/metadata/android/en-US/` (F-Droid reads them from this repo).

## First submission

1. Make https://github.com/gchaprnka/glt-android public.
2. Tag the release and push the tag: `git tag v1.3 && git push origin v1.3`.
3. Fork https://gitlab.com/fdroid/fdroiddata (free GitLab account).
4. Copy `com.greglocaltime.glt.fdroid.yml` to `metadata/` in the fork, commit, and open a merge request
   using the "App inclusion" template. Reviewers may tweak the build recipe.

## Each release after that

1. Bump `versionCode` / `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
3. Tag `v<versionName>` and push the tag. F-Droid's checker finds new tags and builds them
   (usually within a few days).

## Testing the recipe locally

The metadata's `prebuild` steps remove the Wear OS module and the Play flavor's dependencies, then build
`:app:assembleFdroidRelease`. That was verified on a clean copy of the repo (no Google Play services or
Firebase classes in the APK).
