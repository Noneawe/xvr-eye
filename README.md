# XVR eye (Android)

Native Android viewer for recorders that speak the XMEye / DVRIP protocol (port 34567). Kotlin, Jetpack Compose, Material 3.
The protocol layer is a port of `xmeye_dvrip.py` from the research project (`../XmEYE-protocol`, see `docs/protocol/COMMAND_INDEX.md`);
only commands marked CONFIRMED there are used.

## Features
- Home page: all saved recorders with the channel count of each (recorders differ: 10 and 8 channels in the tests), whether it is reachable now and
  through which address, plus the phone's current network (Wi-Fi name, mobile data, VPN).
- Several addresses per recorder, each with a rule: always, only on a Wi-Fi network with a given name (SSID), only while a VPN is active, only on mobile
  data. The first address whose rule fits the current network is used, in the order set by the user; if it does not answer the next is tried, and as a
  last resort addresses outside the rules (marked "adres spoza reguły"). A refused login stops the search at once. "Użyj bieżącej sieci" fills in the SSID.
  Android shows the SSID only with the location permission and location switched on; without it a Wi-Fi rule cannot match (the app says so).
- Channel thumbnails: when the channel list opens, each visible card fetches the first key frame of the channel's sub stream and decodes it on the phone
  (a short live session, at most 3 at a time; the recorder's OPSNAP snapshot is unreliable). Pictures are kept in memory only, never on disk; a channel
  that sends nothing (no camera) shows "Brak obrazu" and is not retried for 5 minutes; the refresh button next to "Podgląd wszystkich" reloads them all.
- Channel list read from the login reply; live view 2x2 of sub streams with paging, tap for a full-size main stream (HD/SD).
- Playback by time (`ByTime`): day selector, 24 h timeline from the recorder's per-minute map (recording and motion), tap or drag to seek
  (`Locate`), pause, +-10 s, next recording, speed 0.5x-11x, channel switch that keeps the time, HD/SD.
- Full-size live view (designed with a UX review): no app bar, the picture uses the screen. Always visible: a subtle "Kanał N" label and, while
  recording, a "REC mm:ss" pill (with a speaker icon when sound is recorded). One tap shows the controls on the picture (back, sound for clips, record,
  HD/SD); they hide after 3 s, stay on an error (with "Spróbuj ponownie") and when TalkBack is on. Landscape is immersive (system bars hidden, swipe from
  the edge brings them back); portrait keeps the bars and a 16:9 picture. System back leaves the single-channel view first.
- App lock (settings → "Blokada aplikacji"): biometrics or the phone's PIN/pattern/password (system BiometricPrompt) at start and after 30 s in the background; turning it on or off needs the phone's authentication too. Screenshots stay possible (no FLAG_SECURE), so the recent-apps preview shows the last picture. If the phone later has no screen lock, the app does not lock (no lock-out). Locking returns to the recorder list.
- Theme: Systemowy (follows the phone's light/dark setting, default) / Jasny / Ciemny, chosen in the app settings (gear on the recorder list) and applied at once; the picture views stay black in every theme.
- Zoom into a detail (live full-size view and playback): pinch with two fingers (1x-8x), drag with one finger while zoomed, double tap toggles 1x/2.5x; a "×N · dotknij, aby wrócić" pill resets it. While zoomed the channel swipe is off. The zoom is per channel and resets on a channel change; clips recorded with REC always contain the whole picture.
- Scale button (chip on the picture): Auto / 16:9 / 4:3 / Wypełnij (cover and crop), remembered per recorder and channel.
- Sub-stream aspect: many sub streams are stored 4:3 (704x576) although the picture is 16:9; sub pictures and thumbnails are drawn at the main stream's
  aspect, taken from the channel's encode config (recorders without that config keep the decoded shape).
- Swipe on the picture: left = next channel (+1), right = previous (-1), wrapping around; works in the full-size live view and in playback (in the live
  grid it changes the page). In playback the channel changes at the same time of day (extrapolated between key frames); a channel without a recording at
  that time shows a message and the time is kept for the next swipe.
- Separate REC button in live (full-size view) and in playback: records what is on screen to MP4 in Movies/XMEye, with sound (AAC, from the
  recorder's G.711; a speaker toggle turns it off) and with the stream you watch (HD or SD). While playing fast (5x, 11x) the clip keeps normal
  speed and covers the whole recorded time: 1 minute of recording at 8x gives about 8 minutes of video.
- "Zapisz fragment": saves 30 s to 15 min from the recorder's disk (HD or SD, with or without sound) much faster than real time.
- App settings (gear icon on the home page): default stream for the full-size live view and playback, **SD by default** (HD only when picked in the view);
  sound in saved clips. In playback SD is used only where the recorder keeps a sub-stream recording, otherwise HD; the live grid always uses SD.
- Sub stream (SD): live on every channel; playback, REC and download only on channels where the recorder records a sub stream.
- Hardware H.264 and H.265 decoding (MediaCodec) from the raw DVRIP frame stream; one TCP session per stream.
- "Zarządzanie" tab (per recorder, read-only): model, firmware, clock difference, clients, disks and free space, overwrite mode, per channel the
  name, recording state, main and sub encode settings, sub-stream recording and the weekly record schedule, logged-in users and the device log
  (last 7 days). Serial numbers and client addresses are not read.
- Channel editor ("Edytuj" on a channel card): name, main and sub stream (resolution from the camera's capability masks, FPS, GOP, bitrate, VBR/CBR,
  codec, sub audio), pre-record time, sub-stream recording, picture flip and mirror, and the recorder's own motion detection. Only fields that a real
  test showed the recorder stores are offered (docs/protocol/CONFIG_CHANNEL_WRITE.md). Every save asks for confirmation, reads each field back and shows
  stored / ignored per field, with an "undo". Tested on one channel of one NVR with a stand-alone verification of the final state.
- "Ustawienia" tab (per recorder): a generic editor built from the group the recorder returns (switch, number, text, choice, masked password), for
  System and time (General, Location, TimeZone, AutoMaintain, storage media), network services (NTP, DDNS, alarm mail, FTP, RTSP, UPnP, ONVIF, IP filter),
  ports and addressing (flagged "advanced", needs an extra tick before saving) and system events (disk failure, low space, no disk, network abort, IP
  conflict). Same safety as the channel editor: confirmation, read-back per field, "Cofnij". Groups that hold other systems' passwords or password-recovery
  answers are left out on purpose.
- Accounts and groups: list users and groups with rights, add a user (name, password, group, optionally narrower rights), delete a user (not the
  account in use, not built-in ones), change the password of the account the app logs in with (the stored password is updated). Groups are read-only.
- Live-tested on one NVR (docs/protocol sections 56-59, ACCOUNT_MANAGEMENT.md), everything restored and compared with a copy taken before: channel editor;
  settings editor with General, NTP, DDNS (incl. a masked secret and its undo), date format (choice chips), RTSP client port, mail, FTP, system events, media
  types; add user and delete user; change of an account's own password (works for an administrator, `Ret 107` for an ordinary account); the "advanced"
  confirmation gate (checked on screen). `Ret 150/602/603` are shown as "saved, takes effect after a restart" after a read-back.
- NOT live-tested: saving the advanced groups (ports, DNS, DHCP, IP filter; a write to NetCommon was blocked by the tooling's safety check), UPnP, ONVIF,
  time zone, automatic maintenance (a weekly reboot is scheduled on the test NVR), and changing the password of the owner's own login account.
- Not in the app, on purpose: reboot, shut down, default config, disk format, log delete, camera passwords, edit of users or groups (modify user: what an
  empty password does is UNKNOWN; group changes could lock admins out), device clock set (message 1450 belongs to the destructive family).

## Notes on network rules
Selection logic is `candidates()` in `Network.kt` (unit tested: Wi-Fi name match is case-sensitive, a hidden SSID never matches, a recently failed address
moves behind the others of its group for 30 s). VPN is detected from the phone's networks (`TRANSPORT_VPN`), not from a VPN app name. Not built: one
combined wall of cameras from several recorders, per-network password, automatic discovery of recorders.

## Management backlog (writes not built)
Built: channel name, encode settings, pre-record, sub-stream recording, flip/mirror, NVR motion detection. Protocol support exists but is not in the app:
record schedule and Mask, other camera image settings (ignored by the tested camera), time (`OPTimeSetting`),
accounts (`docs/protocol/ACCOUNT_MANAGEMENT.md`, never run live), network groups (`CONFIG_NETWORK.md`, needs `NetConfig`). Each write replaces a whole
config object (read, change one field, write back, read again to verify). Reboot, shut down, default config, disk format and log delete are
deliberately left out.

## Known limits and backlog (from the UX review, ranked)
1. (done) Timeline zoom: pinch, drag to pan, level chips (whole day, 6 h, 1 h, 15 min), second-accurate tap, window follows the playhead. Open: no two-finger zoom test on a real device yet (adb cannot pinch), no zoom indicator for pinch levels between the chips.
2. No fullscreen or landscape layout for playback and live; add immersive mode and a controls overlay.
3. No motion/event list with jump-to-event; no calendar marking days that have recordings.
4. Download ranges are the four presets; no still-image snapshot; no audio playback (clips have sound, the live and playback views are silent);  PTZ, LAN discovery or "test connection" in the add dialog.
5. TalkBack cannot operate the timeline (needs `progressBarRangeInfo` and a set-progress action).
6. Passwords are stored in plain text in the app sandbox (`allowBackup` is off); move to Keystore-backed storage.
7. Playback speed resets to 1x after a seek-less restart (channel or quality change); the UI shows this honestly.
8. Sub-stream playback works only on channels where the recorder records a sub stream; there is no indicator yet.
9. Third stream is not offered: neither test recorder has one.

## Fixed after a phone test
Switching HD/SD in the full-size live view (or paging the live grid) left the new stream without a picture (stretched, frozen): the SurfaceView was bound to the first
stream only. Now it is keyed to the stream instance. A channel without a camera shows "Brak obrazu z kamery" after 10 s instead of an endless spinner.

## Package id
`applicationId` and the code namespace are `dev.xvreye.app` (sources under `app/src/main/java/dev/xvreye/app`). Data of a build installed under the earlier id
`dev.xmeye.viewer` (saved recorders) is not carried over; enter them again, or copy `shared_prefs/devices.xml` between the two packages on a debug build.

## Languages

In-app language picker (flags, Settings sheet) or system language: English (default), Spanish (incl. Latin America), Portuguese, French, German, Italian, Chinese, Japanese, Polish, Ukrainian, Bulgarian, Romanian, Finnish, Swedish, Norwegian. Android 13+ also offers a per-app language (Settings → Apps → XVR eye → Language, via `locales_config.xml`).
All texts are string resources (`res/values*/strings.xml`); code uses `t(R.string.x, args)` (`I18n.kt`), also in the network layer. Exception: the labels of the generic device-configuration fields in the Settings tab (`lbl_*`) exist only in Polish and English; other languages show English.
