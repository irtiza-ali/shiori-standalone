# Shiori Standalone

Shiori Standalone is a local bookmark library for Android 8.0 (API 26) and
later. It opens directly to your library without a server or login. Bookmarks,
tags, and downloaded articles are stored on your device.

## Install

Build an APK using the steps below, then open the APK on your phone to install
it. You can also browse the
[standalone release notes](https://github.com/irtiza-ali/shiori-standalone/releases).

Shiori Standalone uses application ID `org.shiori.standalone`, so it can be
installed alongside the original Android client. Android lets you update an
existing installation in place when the APK uses the same signing certificate.

## Save and organize bookmarks

Use **Add bookmark** in the library or choose **Save in Shiori Standalone** from
Android’s share menu. You can edit and delete bookmarks, organize them with
tags, and search or filter the library in airplane mode.

## Download and read articles

Shiori Standalone can fill in missing titles and descriptions from public HTTPS
pages and cache a thumbnail or favicon. It saves the link immediately and queues
the fetch until Android reports a network connection. Use **Fetch website
details** on a bookmark to try again. Normalized URLs are checked for duplicates
while ignoring the fragment. You can still save links that Shiori cannot fetch.

Shiori queues an offline article automatically when you save a public HTTPS
bookmark (including from Android's share menu) or change its URL. The bookmark
is saved immediately, and the download waits for a connection. Shiori reuses
the article response for bookmark details and retries temporary failures with
increasing delays. A failed refresh keeps the previous offline copy. Change this
behavior under **Settings → Defaults → Download articles automatically**.

For bookmarks already in your library, open the bookmark and choose
**Download article**. Once the copy is saved, the reader shows the article text
and a thin reading progress bar. Shiori saves your position on this device
and resumes there when you reopen the article. The bookmark card shows the
estimated reading time. Use **Continue reading** in the library to see
unfinished articles in the order you last read them.

Tap the article text to show or hide the reader controls. From there you can
manage tags, find text, share the link, or open the original page. Tap the font
button to open **Reader style** and adjust text size, background,
line spacing, paragraph spacing, margins, and image visibility while the
article stays visible. The controls also show the word count and estimated
reading time. Use the reader’s Back button or Android’s Back gesture to return to the
library.

To refresh or remove a saved copy, tap **Offline copy** on its bookmark card,
or choose **Offline article** from the bookmark’s menu in compact view. You can
also clear all copies under **Settings → Data**. Some sites need a login or
JavaScript to display their text. Use **Open original** if Shiori cannot extract
a readable copy.

In **Settings → Data**, use **Download missing data** to fill missing offline
articles, thumbnails, and titles. **Refresh all bookmark data** queues a
refresh for every supported link. Shiori keeps saved copies during refresh
and preserves existing bookmark titles and notes.

Long-press bookmarks to select them. The selection toolbar's **More selection
actions** menu can download or refresh offline copies, remove tags, fetch
website details, or share the selected URLs as a list.

## Highlights and notes

Select text in a saved offline article and choose **Highlight** or **Note**.
Tap a highlight to change its color, copy the passage, edit its note, or
remove it. The **Notes & Highlights** button in the reader toolbar opens the
list, where you can jump to a passage, add a standalone note, or share or
copy all annotations as Markdown.

Removing an offline copy clears its passage highlights and keeps standalone
notes. Changing the bookmark URL or deleting the bookmark clears its
annotations. JSON includes highlights and notes. A full ZIP includes both
the annotations and the saved article.

## Back up or import your library

Use **Settings → Backup and import** to move your library between devices.

- Export browser-compatible HTML or import a Netscape HTML export from a browser
  or Shiori's `shiori export bookmarks.html` command. Imported browser folders
  become tags. HTML carries bookmark links, titles, dates, descriptions, and tags.
- Export JSON for portable bookmark metadata and tags.
- Export a full ZIP to include offline articles, previously saved article images, available
  bookmark thumbnails, tags, and portable standalone settings, including reader style and highlight color. Store the ZIP
  somewhere you can access from the new device.

Import defaults to **Merge**. Matching links ignore URL fragments. Merge combines
tags and keeps existing titles, notes, images, and saved articles when present.
**Replace** is available for a validated ZIP and requires an extra confirmation.
It replaces the library and restores the portable settings in the backup.

## Build and test

Use JDK 21 and Android SDK Platform 37. The SDK versions are in
[`gradle.properties`](gradle.properties).

```sh
./gradlew :presentation:assembleDebug
```

The debug APK is in `presentation/build/outputs/apk/debug/`.
For a smaller test APK, run `./gradlew :presentation:assembleMinified`.
The optimized APK is in `presentation/build/outputs/apk/minified/`.
It uses the debug signing key and can update a debug build signed with the same
key.

The [release candidate notes](docs/release-candidate.md) list the test build,
the compatibility matrix, and the checks required before a stable release.

```sh
./gradlew :presentation:testDebugUnitTest :data:testDebugUnitTest :model:testDebugUnitTest
python3 data/src/test/python/test_standalone_integrity.py
```

Room v16 stores article annotations alongside bookmarks and reading positions and indexes the Continue reading sort order.
Library search matches bookmark details, tags, saved article text, highlights, and notes.
Selecting multiple tags shows bookmarks that have every selected tag. The library
also has quick filters for unread, saved offline, annotated, and untagged bookmarks.

The upgrade keeps existing offline articles and records their UTF-8 byte sizes for Settings. ZIP backups still use format v1. Backups allow up to 20,000 bookmarks and 24 MiB of bookmark JSON. Full ZIP backups have a separate 48 MiB uncompressed limit.
Restoring an offline article recalculates its word count. Reading positions
are stored on the device.

The host SQLite suite checks upgrade SQL and recovery after a writer exits abruptly.
Run `./gradlew :data:connectedDebugAndroidTest` on a test device to exercise Room,
WorkManager, and library backup and restore on Android.

### Build a signed release

Set these environment variables in your build environment and run
`./gradlew :presentation:assembleRelease`.

- `SHIORI_STANDALONE_KEYSTORE` points to the release keystore on disk.
- `SHIORI_STANDALONE_STORE_PASSWORD`, `SHIORI_STANDALONE_KEY_ALIAS`, and
  `SHIORI_STANDALONE_KEY_PASSWORD` supply the matching signing credentials.

Verify the output in `presentation/build/outputs/apk/standalone/release/` with
Android SDK Build Tools `apksigner verify --print-certs` before publishing. Keep
the release keystore and its credentials in your maintainer's secret storage.
If moving from a debug APK to a separately signed release, export a full ZIP
to a location outside the app, verify the ZIP is readable, then uninstall the debug app,
install the release, and import the ZIP from **Settings → Backup and import**.

## Upstream and license

Shiori Standalone is based on [Shiori Android Client](https://github.com/DesarrolloAntonio/Shiori-Android-Client),
which connects to a self-hosted Shiori server. This project is licensed under
the [Apache License 2.0](LICENSE).
