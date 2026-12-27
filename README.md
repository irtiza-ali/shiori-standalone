<h1 align="center">
  <img src="images/page_keeper_logo.png" width="120" alt="Shiori">
  <br>Shiori<br>
</h1>

<p align="center">
  <a href="https://github.com/DesarrolloAntonio/Shiori-Android-Client/actions">
    <img src="https://github.com/DesarrolloAntonio/Shiori-Android-Client/actions/workflows/ci.yml/badge.svg" alt="GitHub Actions">
  </a>
  <a href="https://github.com/DesarrolloAntonio/Shiori-Android-Client/blob/master/LICENSE">
    <img src="https://img.shields.io/github/license/DesarrolloAntonio/Shiori-Android-Client" alt="License">
  </a>
  <a href="https://github.com/DesarrolloAntonio/Shiori-Android-Client/releases">
    <img src="https://img.shields.io/github/v/release/DesarrolloAntonio/Shiori-Android-Client" alt="Release">
  </a>
  <a href="https://github.com/DesarrolloAntonio/Shiori-Android-Client/issues">
    <img src="https://img.shields.io/github/issues/DesarrolloAntonio/Shiori-Android-Client" alt="Issues">
  </a>
 <a href="https://github.com/DesarrolloAntonio/Shiori-Android-Client/commits">
    <img src="https://img.shields.io/github/commit-activity/m/DesarrolloAntonio/Shiori-Android-Client" alt="Commit Activity">
  </a>
</p>

<div align="center">
  <h3>
    <a href="#shiori-standalone">Standalone</a>
    <span> | </span>
    <a href="#description">Description</a>
    <span> | </span>
    <a href="#screenshots">Screenshots</a>
    <span> | </span>
    <a href="#features">Features</a>
    <span> | </span>
    <a href="#requirements">Requirements</a>
    <span> | </span>
    <a href="#built-with">Built With</a>
    <span> | </span>
    <a href="#building">Building</a>
    <span> | </span>
    <a href="#download">Download</a>
    <span> | </span>
    <a href="#license">License</a>
  </h3>
</div>

## Description

**Shiori Standalone** is an Android bookmark library for Android 8.0 and later.
It stores bookmarks, tags, and downloaded articles on your phone. The library
opens without an account or server, and you can move it to another device with
a ZIP backup. See [standalone setup and builds](#shiori-standalone).

The original Android client connects to [Shiori](https://github.com/go-shiori/shiori), the self-hosted bookmark
manager. It talks to a server you run yourself: there is no account to sign up for and no service
behind the app, only your own.

The whole library is kept on the device, so the list, the tags and any article you have already
saved are there with no connection at all. What you change while offline — adding, editing,
deleting, asking the server for a fresh copy of a page — is queued and sent when the server can be
reached again.

## Screenshots

### Phone

| | | | |
|:-:|:-:|:-:|:-:|
| <img src="images/screenshots/phone-feed.png" alt="The bookmark list" width="160"> | <img src="images/screenshots/phone-compact.png" alt="The bookmark list in compact view" width="160"> | <img src="images/screenshots/phone-tags.png" alt="Tag management" width="160"> | <img src="images/screenshots/phone-editor.png" alt="Editing a bookmark" width="160"> |
| Bookmarks | Compact | Tags | Editor |
| <img src="images/screenshots/phone-feed-dark.png" alt="The bookmark list in dark mode" width="160"> | <img src="images/screenshots/phone-compact-dark.png" alt="Compact view in dark mode" width="160"> | <img src="images/screenshots/phone-settings.png" alt="Settings" width="160"> | <img src="images/screenshots/phone-settings-dark.png" alt="Settings in dark mode" width="160"> |
| Bookmarks, dark | Compact, dark | Settings | Settings, dark |

### Tablet and foldable

The list is a staggered grid that takes as many columns as the window can hold: one on a phone,
two on an unfolded foldable, three on a tablet.

| | |
|:-:|:-:|
| <img src="images/screenshots/tablet.png" alt="Tablet" width="400"> | <img src="images/screenshots/tablet-dark.png" alt="Tablet in dark mode" width="400"> |
| Tablet | Tablet, dark mode |
| <img src="images/screenshots/foldable.png" alt="Unfolded foldable" width="400"> | <img src="images/screenshots/foldable-dark.png" alt="Unfolded foldable in dark mode" width="400"> |
| Unfolded foldable | Unfolded foldable, dark mode |

## Features

- **Save from any app.** Shiori registers as a share target, so a page reaches your library from
  the browser's Share menu without opening the app.
- **Read offline.** Articles are stored as readable text, stripped of the site around them, and
  stay available with no connection.
- **Works offline, syncs later.** Changes made without a connection are queued and replayed against
  the server once it answers again.
- **Search** titles, excerpts and URLs, on the device, so it also answers offline.
- **Tags.** Filter the list by tag, rename or delete tags, or hide one tag from the list entirely.
- **Batch actions.** Select several bookmarks to tag, re-cache or delete them in one go.
- **EPUB.** Download the ebook the server made of a page, and pass it on to a reader app.
- **Adaptive layout.** The list is a staggered grid that takes as many columns as the window can
  hold, and on a large screen it can put the article beside the list instead of over it.
- **Material 3** with dynamic colour, light and dark.

## Requirements

- **A Shiori server** you can reach, **1.7 or newer**. Sign-in uses its `/api/v1/auth` API, and
  logout falls back to the pre-1.8 route when the newer one is not there.
- **Android 8.0** (API 26) or newer.

The app asks for the server's address on first launch. Anything the server cannot do, it cannot do
either: it is a client, not a second copy of Shiori.

## Built With

- **[Jetpack Compose](https://developer.android.com/jetpack/compose)** and **Material 3** for the
  whole UI — there are no XML layouts
- **[Room](https://developer.android.com/jetpack/androidx/releases/room)** and **Paging 3** for the
  local copy of the library, which is what the list is actually read from
- **[WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager)** to
  replay offline changes once the server answers again
- **[Retrofit](https://square.github.io/retrofit/)** and **OkHttp** for the API
- **[Koin](https://insert-koin.io/)** for dependency injection
- **[Coil](https://coil-kt.github.io/coil/)** for thumbnails
- **DataStore** for settings and the session
- **Coroutines** and **Flow** throughout

Laid out in six Gradle modules — `presentation`, `domain`, `data`, `network`, `model`, `common` —
so the UI cannot reach the network without going through a use case first.

## Building

```bash
./gradlew :presentation:assembleProductionDebug
```

Debug builds need nothing beyond a JDK 21 toolchain. Release builds are signed, and read the
keystore from `KEYSTORE_PATH`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and
`RELEASE_KEY_PASSWORD`.

Tests:

```bash
./gradlew test
```

## Download

Shiori is available for download on various platforms:

<p>
  <a href="https://github.com/DesarrolloAntonio/Shiori-Android-Client/releases/latest">
    <img src="images/badge_github.png" alt="Get it on GitHub" height="80">
  </a>
  <a href="https://play.google.com/store/apps/details?id=com.desarrollodroide.pagekeeper">
    <img src="https://play.google.com/intl/en_us/badges/images/generic/en-play-badge.png" alt="Get Shiori on Google Play" height="80">
  </a>
  <a href="https://apt.izzysoft.de/fdroid/index/apk/com.desarrollodroide.pagekeeper">
    <img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png" alt="Get Shiori on IzzyOnDroid" height="80">
  </a>
  <a href="https://f-droid.org/en/packages/com.desarrollodroide.pagekeeper">
    <img src="images/badge_fdroid.png" alt="Get it on F-Droid" height="80">
  </a>
</p>

## License
This project is licensed under the Apache License - see the [LICENSE](LICENSE) file for details.


### Shiori Standalone

The standalone flavor opens directly to the bookmark library and stores bookmarks and tags on the device. It accepts links from the Android share menu and supports local search and tag filters. Install it alongside the server client under the application ID `org.shiori.standalone`.

Build the debug APK with JDK 21 and Android SDK Platform 37:

```sh
./gradlew :presentation:assembleStandaloneDebug
```

The APK is in `presentation/build/outputs/apk/standalone/debug/`. For a smaller
test APK, use the optimized build described below. Both test builds can
upgrade an earlier standalone APK signed with the same test key.

Shiori Standalone can fill in missing titles and descriptions from public HTTPS
pages and cache a thumbnail or favicon. It saves the link immediately and queues
the fetch until Android reports a network connection. Use **Fetch website
details** on a bookmark to try again. Normalized URLs are checked for duplicates
while ignoring the fragment; links that cannot be fetched can still be saved.

Shiori queues an offline article automatically when you save a public HTTPS
bookmark (including from Android's share menu) or change its URL. The bookmark
is saved immediately, and the download waits for a connection. Change this
behavior under **Settings → Defaults → Download articles automatically**.

For bookmarks already in your library, open the bookmark and choose
**Download article**. Once it shows **Available offline**, you can read the
saved text and any embedded images without a connection. The title scrolls
with the article. Use **Refresh copy** or **Remove copy** in the reader, or
clear all copies under **Settings → Data**. Some sites need a login or
JavaScript to display their text. Use **Original** when Shiori cannot extract
a readable copy.

Use **Settings → Backup and import** to move your library between devices.

- Export browser-compatible HTML or import a Netscape HTML export from a browser
  or Shiori's `shiori export bookmarks.html` command. Imported browser folders
  become tags. HTML carries bookmark links, titles, dates, descriptions, and tags.
- Export JSON for portable bookmark metadata and tags.
- Export a full ZIP to include offline articles, embedded article images, available
  bookmark thumbnails, tags, and portable standalone settings. Store the ZIP
  somewhere you can access from the new device.

Import defaults to **Merge**. Matching links ignore URL fragments. Merge combines
tags and keeps existing titles, notes, images, and saved articles when present.
**Replace** is available for a validated ZIP and requires an extra confirmation.
It replaces the library and restores the portable settings in the backup.

### Build a standalone release

Use JDK 21 and the Android SDK versions in `gradle.properties`. To test the
optimized build with your existing developer signing key, run
`./gradlew :presentation:assembleStandaloneMinified`. For distribution, set
these environment variables in your build environment and run
`./gradlew :presentation:assembleStandaloneRelease`.

The optimized test APK is in `presentation/build/outputs/apk/standalone/minified/`.
It uses the test signing key and can be installed over a matching debug build.

- `SHIORI_STANDALONE_KEYSTORE` points to the release keystore on disk.
- `SHIORI_STANDALONE_STORE_PASSWORD`, `SHIORI_STANDALONE_KEY_ALIAS`, and
  `SHIORI_STANDALONE_KEY_PASSWORD` supply the matching signing credentials.

Verify the output in `presentation/build/outputs/apk/standalone/release/` with
Android SDK Build Tools `apksigner verify --print-certs` before publishing. Keep
the release keystore and its credentials in your maintainer's secret storage.
Android requires the same signing certificate for in-place updates. If moving
from a debug APK to a separately signed release, export a full ZIP to a location
outside the app, verify the ZIP is readable, then uninstall the debug app,
install the release, and import the ZIP from **Settings → Backup and import**.
