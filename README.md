# XVR eye

**An independent Android client for XMEye / DVRIP network video recorders (NVR and DVR).**
Live view, playback with a zoomable timeline, clip recording and download, recorder management, and 15 interface languages — in a native Kotlin / Jetpack Compose app with Material 3 design.

> Unofficial. Not affiliated with, or endorsed by, the makers of XMEye, Xiongmai or any recorder vendor.

| Recorders | Channels | Live grid | Full-screen live |
|:--:|:--:|:--:|:--:|
| <img src="docs/screenshots/recorders.png" width="200"> | <img src="docs/screenshots/channels.png" width="200"> | <img src="docs/screenshots/live-grid.png" width="200"> | <img src="docs/screenshots/live-fullscreen.png" width="300"> |

| Playback | Status | Settings | Languages |
|:--:|:--:|:--:|:--:|
| <img src="docs/screenshots/playback.png" width="200"> | <img src="docs/screenshots/status.png" width="200"> | <img src="docs/screenshots/settings.png" width="200"> | <img src="docs/screenshots/app-settings.png" width="200"> |

<sub>Screenshots are from a real NVR. All camera pictures are replaced with a test card, and recorder names, addresses, model, firmware and channel names are blurred.</sub>

## Features

**Viewing**
- Several recorders on one home page, each with several addresses and a rule per address: always, on a named Wi-Fi network, while a VPN is active, or on mobile data. The first address whose rule matches the current network is used; if it does not answer, the next one is tried.
- Channel cards with live thumbnails, a 2×2 live grid with paging, and a full-screen live view with an on-picture control overlay (immersive in landscape).
- Main (HD) and sub (SD) streams, SD by default to save bandwidth. Sub-stream pictures are stretched to the main stream's aspect ratio automatically; a scale button offers Auto / 16:9 / 4:3 / Fill.
- Hardware H.264 and H.265 decoding.
- Pinch-to-zoom (1–8×), pan, and double-tap zoom in live view and playback.
- Swipe left/right to switch channels.

**Playback and recording**
- Playback by time: day selector, 24-hour timeline built from the recorder's per-minute recording and motion map, tap or drag to seek, timeline zoom (whole day / 6 h / 1 h / 15 min), ±10 s, next recording, 0.5×–11× speed, channel switch that keeps the time.
- **REC** button in live view and playback: records what you watch to MP4 in `Movies/XMEye`, with sound (AAC transcoded from the recorder's G.711). Clips made while playing fast keep normal speed and cover the whole recorded time.
- **Save clip**: downloads 30 s – 15 min from the recorder's disk, much faster than real time.

**Management (with guard rails)**
- Read-only status: model, firmware, clock difference, disks and free space, per-channel encoding and recording schedule, logged-in users, event log.
- Channel editor: name, main/sub stream (resolution, FPS, GOP, bitrate, VBR/CBR, codec, audio), pre-record, sub-stream recording, flip/mirror, motion detection.
- Generic settings editor for system, time, network services (NTP, DDNS, mail, FTP, RTSP, …) and system events.
- Accounts: list users and groups, add or delete a user, change the password of the account the app uses.
- Every write asks for confirmation, is read back from the recorder, and reports stored / ignored per field, with an **Undo**.
- Deliberately **not** in the app: reboot, shutdown, factory reset, disk format, log deletion, camera passwords, and editing of existing users or groups.

**App**
- 15 languages with an in-app picker: English, Español (including Latin America), Português, Français, Deutsch, Italiano, 中文, 日本語, Polski, Українська, Български, Română, Suomi, Svenska, Norsk. Android 13+ also offers a per-app language.
- Light, dark or system theme.
- App lock with biometrics or the phone's PIN / pattern / password.
- Screenshots are allowed (no `FLAG_SECURE`).

## Install

Download the APK from the [Releases](../../releases) page and install it on a device with Android 8.0 (API 26) or newer. The APK is signed with a debug key, so Android will ask you to allow installing from an unknown source.

## Build

```sh
# JDK 17 and the Android SDK are required
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew testDebugUnitTest assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Stack: Kotlin, Jetpack Compose + Material 3, MediaCodec / MediaMuxer, AndroidX Biometric. There is no third-party networking library: the DVRIP client (TCP, port 34567) is part of the app.

## Compatibility and honesty

- Tested against one 10-channel NVR and one 8-channel DVR (different firmware generations). Other XMEye-compatible recorders should work but are untested; please open an issue with details.
- Only protocol commands that were confirmed against real recorders are used.
- Saving the "advanced" network groups (ports, DNS, DHCP, IP filter) is implemented but was not live-tested.
- Recorder passwords are stored in plain text inside the app's private storage (`allowBackup` is off). Move them to the Android Keystore before wider use.
- The app sends nothing anywhere except to the recorders you add. No analytics, no accounts, no cloud.
- Location permission is requested only to read the Wi-Fi network name (Android hides it otherwise), so an address can be chosen by network. The location itself is never read or stored.
- The labels of the generic configuration fields in the Settings tab are translated into Polish and English only; other languages show English.

More technical notes, the UX backlog and live-test history are in [`docs/DEVELOPMENT_NOTES.md`](docs/DEVELOPMENT_NOTES.md).

## License

XVR eye is free software under the [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0). You may use, study, modify and share it, but any
version you distribute, or offer to users over a network, must be released under the same license with its complete source code. It cannot be
incorporated into closed-source projects.
