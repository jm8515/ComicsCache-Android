# ComicsCache for Android

The Android app for [ComicsCache](https://github.com/jm8515/ComicsCache), the comic, manga and eBook library server and
downloader. It's a native app (Kotlin and Jetpack Compose) for Android 8.0 or newer.

- **Reader:** CBZ, CBR, PDF, EPUB and MOBI. Comics turn by page (left to right or right to left, following the
  series) or scroll as a long strip for webtoons, with pinch and double-tap zoom and fit-to-screen or fit-to-width.
  EPUB and MOBI open in a text reader with a text size slider. Your place is saved to the server as you read, and
  the next book in the series is offered at the end. Reading is full screen: tap the middle of the page to hide
  the menus and the phone's bars. Pages curl over like paper as you swipe (Curl, Flip or Slide under **Page
  turn** in the reader's settings; phones short of memory slide unless you pick a turn).
- **Tablet mode:** on by itself on tablets, and a switch in the reader's settings (and under Your account) turns it
  on or off on any device. Turned sideways, comics show a left and a right page like an open book (the cover and
  double-page scans stay alone), and books show two pages of text side by side. Upright, books turn one page at a
  time instead of scrolling.
- **Bookmarks and highlights:** the ribbon in the reader's top bar bookmarks a comic page or your place in a book. In
  EPUB and MOBI, press and hold a word and drag to highlight a passage in one of four colours, and add a note to it.
  The list beside the ribbon shows what you marked in the open book, and the ribbon on Home (also under Manage and Your account)
  lists all of it, with a search. They are kept on your server, so the web app and desktop show the same ones, and need a
  connection to it and a ComicsCache version that has them. Files opened from the phone itself can't be marked.
- **Offline:** save a book, a series or a whole read list to the phone. Reading offline keeps your place and sends
  it to the server the next time the app can reach it.
- **Files on the phone:** open a CBZ, CBR, PDF, EPUB or MOBI from the phone itself (or with "Open with" from another
  app), with no server at all. Phone CBR files are read by libarchive, which opens RAR4 and RAR5 archives (solid
  ones too); only password-protected CBRs can't be opened. CBR books from your server read normally and are saved
  offline as CBZ.
- **Browsing:** home shelves, libraries, search with filters, series and book pages, collections, read lists and
  story arcs.
- **Themes:** every ComiDex theme, listed under Light and Dark in **Your account**. A new install starts on **Automatic**:
  a light theme by day (Light, from 7:00 AM) and a dark one in the evening and overnight (Noir, from 7:00 PM), by the
  phone's own clock; both themes and both times are yours to set. A theme you pick yourself stays until you choose
  Automatic again. **Match the phone** follows the phone's own light or dark setting instead.
- **Management (admins):** everything the web app's Settings has: libraries (scan, ComicVine matching, ISBN,
  library settings), series and book editing, wanted issues and the download queue (with live progress for the built-in torrent client, and adding a magnet link), the pull list, history,
  download clients, indexers, notifications, users, API keys, jobs, every setting, maintenance (backups, export
  and import, diagnostics, duplicates, missing files), the trash and the logs.

Sign in with your server's address (for example `http://192.168.1.20:8585`), user name and password. The app keeps
only the server's sign-in token, never your password, and stays signed in until you sign out.

## Get the app

Releases have a signed APK: download it on your phone and open it (Android asks you to allow installs from your browser
or file manager). Version 0.1.1 is on the [main repository's release page](https://github.com/jm8515/ComicsCache/releases/tag/v0.1.1);
later ones are on [this one's](https://github.com/jm8515/ComicsCache-Android/releases). The app isn't in any app store yet;
[fdroid/README.md](fdroid/README.md) covers getting it on F-Droid.

Every change also builds a test APK on GitHub Actions. Open a run of the **Android app** workflow and download
**comicscache-android-debug** under Artifacts. It's signed differently, so uninstall the release app before trying it.

## Build it

Install Android Studio, or a JDK 17 and the Android SDK. The CBR reader, libarchive, is a git submodule built from source
with the app; the Android build downloads the NDK (27.3.13750724) and CMake (3.31.5) it needs by itself.

```sh
git clone --recursive https://github.com/jm8515/ComicsCache-Android.git
cd ComicsCache-Android
./gradlew -p core test    # the reader, server client and offline store, on any JVM
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
```

`core`'s tests build libarchive for your computer too, so they need CMake and a C compiler (on Windows, Visual Studio's
C++ tools; on macOS, the Xcode command line tools). On Linux:

```sh
sudo apt install cmake build-essential     # Debian, Ubuntu
sudo dnf install cmake gcc make            # Fedora, RHEL
sudo pacman -S --needed cmake base-devel   # Arch
```

## Layout

- `core/`: server client, page and text formats, offline store and themes, in plain Kotlin with its own tests.
- `app/`: the Compose screens.
- `native/`: libarchive and the small JNI layer that reads CBR files with it.
- `design/tokens.json`: the ComiDex colours, copied from the main repository. Update it with `python3 design/sync.py`.
- `fastlane/` and `fdroid/`: the store listing and the F-Droid recipe.

The app talks to the server's REST API, which is described in the main repository's
[docs/openapi.json](https://github.com/jm8515/ComicsCache/blob/main/docs/openapi.json). Releases: [RELEASING.md](RELEASING.md).

## Licence

Apache 2.0; see [LICENSE](LICENSE) and [NOTICE](NOTICE).
