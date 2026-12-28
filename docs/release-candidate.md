# Shiori Standalone .23 release candidate

The candidate is the optimized, test-signed `1.54.01-standalone.23` APK
(`org.shiori.standalone`, version code 84). Android can update an earlier
standalone build when the signing certificate matches.

The APK is 3.04 MB. See the [GitHub prerelease](https://github.com/irtiza-ali/shiori-standalone/releases/tag/v1.54.01-standalone.23)
for the installer and its SHA-256 checksum.

This build includes local library and offline reader improvements, a tag
index, and validation that rejects incomplete or damaged ZIP backups before
a restore starts.

## Verification

All 563 JVM tests and four host SQLite integrity checks passed. An in-place
upgrade on the Android 10 emulator with airplane mode enabled retained the
two test bookmarks and their saved article and advanced Room to schema 10.

Run the JVM regressions and host SQLite checks from the repository root.

```sh
./gradlew :data:testDebugUnitTest :presentation:testStandaloneDebugUnitTest :presentation:testProductionDebugUnitTest
python3 data/src/test/python/test_standalone_integrity.py -v
```

The [standalone validation workflow](https://github.com/irtiza-ali/shiori-standalone/actions/workflows/standalone-validation.yml)
targets Android 8 (API 26), Android 9 (API 28), Android 10 (API 29), and
Android 15 (API 35). Its device suite
exercises Room migrations, local bookmark operations, offline article
scheduling, and backup round trips with 100, 1,000, and 5,000 bookmarks.
Download the XML artifacts from the workflow run for individual results.

For reading and performance checks, use a test profile and a saved long
article. Record at least three cold launches per library size, process PSS
before and after reading, and frame timing during a sustained scroll.
Record the Android version, device or emulator, display settings, article
length, and build version so the measurements can be compared.
