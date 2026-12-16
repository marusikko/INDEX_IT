# INDEX_IT

A personal media library for Android 8.0 and later. Track games, films, books and a custom collection. The app stores entries, ratings, notes and covers on the device.

## Using the library

- Tap **+** to add a title. New entries start as **Completed**. Choose a different status and add a description before saving.
- Tap the count to filter by status, sort or search by title. With **Shelf order** selected, hold a cover to rearrange entries.
- Open a title to rate it or draw a cover. Use two fingers to zoom and pan. The brush on the library screen switches between original and hand-drawn covers.
- Open the profile to change the theme, configure haptics, or export and import ZIP backups. Backups include personal notes and images. Keep them private.

Online title and cover searches send queries to external catalogs including Steam, GOG, Wikipedia, Wikidata and Open Library. Manual entry works offline.

## Build

Open the repository in Android Studio with the Android SDK platform 36.1 and JDK 17 or 21. Gradle downloads dependencies on the first build.

On Windows run `gradlew.bat :app:assembleDebug`. On macOS or Linux run `./gradlew :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Project

Kotlin, Jetpack Compose, Material 3, Navigation Compose and Room. The [data layer](app/src/main/java/dev/folio/data) handles storage, imports, exports and catalog requests. The [UI layer](app/src/main/java/dev/folio/ui) includes the library, entry editor and drawing tools.

Space Grotesk and Space Mono are distributed under the [SIL Open Font License](licenses).

Made by [marusikko](https://github.com/marusikko).
