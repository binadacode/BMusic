<div align="center">
    <img src="./app/src/main/ic_launcher-playstore.png" width="128" height="128" style="display: block; margin: 0 auto"/>
    <h1>ViMusic</h1>
    <p>An Android application for streaming music from YouTube Music</p>
</div>

---

<p align="center">
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="30%" />

  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="30%" />
</p>

## Features
- Play (almost) any song or video from YouTube Music
- Background playback
- Cache audio chunks for offline playback
- Search for songs, albums, artists videos and playlists
- Bookmark artists and albums
- Import playlists
- Fetch, display and edit songs lyrics or synchronized lyrics
- Local playlist management
- Reorder songs in playlist or queue
- Light/Dark/Dynamic theme
- Skip silence
- Sleep timer
- Audio normalization
- Android Auto
- Persistent queue
- Open YouTube/YouTube Music links (`watch`, `playlist`, `channel`)
- ...

## Installation

[<img src="https://github.com/machiav3lli/oandbackupx/blob/034b226cea5c1b30eb4f6a6f313e4dadcbb0ece4/badge_github.png"
    alt="Get it on GitHub"
    height="80">](https://github.com/vfsfitvnm/ViMusic/releases/latest)
[<img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png"
     alt="Get it on IzzyOnDroid"
     height="80">](https://apt.izzysoft.de/fdroid/index/apk/it.vfsfitvnm.vimusic)
[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
     alt="Get it on F-Droid"
     height="80">](https://f-droid.org/packages/it.vfsfitvnm.vimusic/)

### Build & Run from Source

#### Prerequisites
- **JDK 17** (`java -version` should report 17.x)
- **Android SDK** with `adb` (Android Platform Tools) in your `PATH`
- An Android phone with **USB debugging** enabled (or a running Android emulator)

#### 1. Verify Device Connection
Plug in your phone, unlock it, accept the USB debugging prompt if shown, and confirm ADB sees it as `device`:

```powershell
adb devices
```

If nothing appears (or Gradle fails with `No connected devices!`), try restarting ADB and re-plugging the USB cable:

```powershell
adb kill-server; adb start-server; adb devices
```

#### 2. Build & Install Release APK

**One command (build + install directly to connected phone):**
```powershell
# Windows (PowerShell)
.\gradlew.bat :app:installRelease

# macOS / Linux
./gradlew :app:installRelease
```

**Or build the APK first (works without a phone plugged in), then install later via `adb`:**
```powershell
# 1. Build app/build/outputs/apk/release/app-release.apk
.\gradlew.bat :app:assembleRelease

# 2. Install or update in place (keeps your playlists & settings)
adb install -r app\build\outputs\apk\release\app-release.apk
```

#### 3. Launch & Debug Commands

```powershell
# Launch ViMusic on the connected phone
adb shell am start -n it.vfsfitvnm.vimusic/.MainActivity

# Build & install Debug APK instead of Release
.\gradlew.bat :app:installDebug

# Run InnerTube network/player unit tests
.\gradlew.bat :innertube:test

# Stream live playback logs from the phone
adb logcat -s PlayerService ExoPlayerImplInternal
```

#### 4. Run Android Auto (Desktop Head Unit)

Requires **Android Auto Desktop Head Unit Emulator** installed via Android Studio SDK Manager (`extras/google/auto/desktop-head-unit.exe`), a connected phone with USB debugging enabled, and **Settings → Other → Android Auto** turned on inside ViMusic.

**Single command (Windows PowerShell):**
```powershell
# Launch Android Auto Desktop Head Unit (checks Head Unit Server, forwards tcp:5277, and starts DHU)
.\dhu.ps1
```

**Optional flags:**
```powershell
# Build & install Debug APK first, then launch Android Auto DHU
.\dhu.ps1 -Build

# Target a specific device when multiple ADB devices are connected
.\dhu.ps1 -Device <serial>
```

> If the phone's Head Unit Server isn't running yet, `.\dhu.ps1` automatically opens Android Auto Settings on your phone and waits for you to tap the **⋮ menu → Start head unit server**.

## Acknowledgments
- [**YouTube-Internal-Clients**](https://github.com/zerodytrash/YouTube-Internal-Clients): A python script that discovers hidden YouTube API clients. Just a research project.
- [**ionicons**](https://github.com/ionic-team/ionicons): Premium hand-crafted icons built by Ionic, for Ionic apps and web apps everywhere.

<a href="https://www.flaticon.com/authors/ilham-fitrotul-hayat" title="music icons">App icon based on icon created by Ilham Fitrotul Hayat - Flaticon</a>

## Disclaimer
This project and its contents are not affiliated with, funded, authorized, endorsed by, or in any way associated with YouTube, Google LLC or any of its affiliates and subsidiaries.

Any trademark, service mark, trade name, or other intellectual property rights used in this project are owned by the respective owners.
