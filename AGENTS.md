# Shiori Standalone

Shiori Standalone (`org.shiori.standalone`) opens directly into the local
bookmark library. Room v14 stores bookmarks, tags, saved articles, reading positions, and annotations.
Preferences DataStore stores app settings. WorkManager retrieves website
details and offline articles over public HTTPS.

## Modules

- `:presentation` contains Compose screens, navigation, ViewModels, and Koin setup.
- `:data` contains the local library, Room migrations, preferences, backups, and workers.
- `:model` and `:common` contain shared models and result types.

Use Kotlin, Compose, Koin, and the existing coroutine and Room patterns.
Keep library changes transactional and preserve bookmark, thumbnail, and
article ownership. Keep ZIP v1 compatible and preserve existing Room
migration paths. Export schema changes to `data/schemas`.

## Build and verification

Use JDK 21 and the SDK specified in `gradle.properties`.

```sh
./gradlew :presentation:assembleDebug :presentation:assembleMinified
./gradlew :data:testDebugUnitTest :model:testDebugUnitTest :presentation:testDebugUnitTest
./gradlew :presentation:lintDebug
python3 data/src/test/python/test_standalone_integrity.py
```

The minified build uses the Android debug key. See the README for release
signing. Update the standalone version code and revision in
`gradle.properties` when preparing a new release.
