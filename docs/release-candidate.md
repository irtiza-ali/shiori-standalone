# Shiori Standalone release candidates

## 1.54.01-standalone.24

The optimized, test-signed build uses `org.shiori.standalone` and version code
85. It can update an earlier standalone build signed with the same test key.
See the [GitHub prerelease](https://github.com/irtiza-ali/shiori-standalone/releases/tag/v1.54.01-standalone.24)
for the APK and checksum.

This build completes the standalone architecture cleanup and upgrades Room
to schema 11. The migration preserves bookmark associations and saved article
content. It also recovers legacy tags by name when their old IDs are missing,
including when a generated tag ID collides with one in the legacy data.

The [validation workflow](https://github.com/irtiza-ali/shiori-standalone/actions/workflows/standalone-validation.yml)
runs the migration regression on Android 8, 9, 10, and 15. The results below
apply to the earlier .23 APK.

## 1.54.01-standalone.23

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

The [compatibility run](https://github.com/irtiza-ali/shiori-standalone/actions/runs/52360894325)
passed all nine device tests on each of Android 8.0 (API 26), Android 9
(API 28), Android 10 (API 29), and Android 15 (API 35). The suite exercises
Room migrations, local bookmark operations, offline article scheduling, and
ZIP restore, merge, export, and tag-filtered search with 100, 1,000, and
5,000 bookmarks. The workflow run includes the XML reports.

## Performance and offline reading

The [performance run](https://github.com/irtiza-ali/shiori-standalone/actions/runs/52361758679)
installed the checksum-verified APK on a hosted Android 10 x86_64 emulator
in airplane mode. It measured three process-cold launches per library size
using `am start -W` and sampled process proportional set size (PSS) in the
library after the third launch.

| Bookmarks | Cold launches (ms) | Library PSS (MiB) |
| ---: | --- | ---: |
| 100 | 1,482 / 1,475 / 1,465 | 37.5 |
| 1,000 | 1,137 / 1,496 / 1,124 | 41.4 |
| 5,000 | 1,027 / 1,004 / 994 | 41.8 |

With 5,000 bookmarks, the native reader opened a saved, 189-section article
and stayed open through 24 consecutive swipes. Android reported 1,195
rendered frames, zero janky frames, and a 7 ms 95th-percentile frame time.
Reader PSS was 54.9 MiB before and after scrolling when rounded to one
decimal place (56,194 and 56,257 KiB respectively).

These are emulator measurements from one run. The local software emulator
timed out during profiling. Physical-device performance, including the
Galaxy J8, remains unmeasured for this candidate.
