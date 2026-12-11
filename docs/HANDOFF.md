# AuxLink — Session Handoff

Paste the prompt below into a new Claude Code session started in
`C:\Users\harsh\Documents\Obsidian\AuxLink` on the Windows PC (Legion) that has the
Huawei P30 Lite attached over USB with USB debugging on.

---

## Prompt

You are continuing **AuxLink**: an Android app that turns a Huawei P30 Lite into a
Bluetooth-to-AUX car receiver. The iPhone streams over Bluetooth to the Huawei, and the Huawei
outputs through its 3.5 mm jack into the car's AUX input. The car's USB port only charges the
Huawei. The Bluetooth name must be `NISSAN MARCH`.

**Repo:** https://github.com/harshbachun/auxlink, branch `claude/trusting-shannon-vtplco`
(read `docs/HANDOFF.md` there for full context). Clone or pull it into this folder and keep
working on that branch.

**Current priority: test the core pipeline on the real phone. Do not work on UI polish.**

### Safety rules (from the owner; these do not change)
- Do NOT unlock the bootloader, root, flash firmware, install Magisk or modules, or modify
  system partitions without the owner's explicit approval.
- Never claim physical-device compatibility without testing it on the phone.
- Read-only `adb` diagnostics and installing or uninstalling the AuxLink APK are fine.

### Step 1: Confirm the device
```
adb devices
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.emui
adb shell getprop ro.build.display.id
```

### Step 2: Non-root A2DP-sink probe (read-only; this decides the whole project)
```
adb shell dumpsys package com.android.bluetooth | findstr /i "sink avrcpcontroller MediaBrowser"
adb shell dumpsys bluetooth_manager
adb shell cmd overlay list | findstr /i bluetooth
adb shell pm path com.android.bluetooth
```
Then pull the Bluetooth APK and inspect its resources. Use the path from `pm path`; on
EMUI 10 it is usually `/system/app/Bluetooth/Bluetooth.apk`.
```
adb pull <path> Bluetooth.apk
```
Inspect it with `aapt2 dump resources Bluetooth.apk` or `aapt dump --values resources`
(Android SDK build-tools), and look for these values:
- `bool/profile_supported_a2dp_sink`: stock AOSP 10 has `false`
- `bool/profile_supported_avrcp_controller`
- `bool/a2dp_sink_automatically_request_audio_focus`

Also check whether the dex contains `com.android.bluetooth.a2dpsink.A2dpSinkService`.

Interpreting the results:
- **Sink service present + flag false** → Bluetooth receiving needs root (a static RRO overlay
  setting `profile_supported_a2dp_sink=true` and `profile_supported_avrcp_controller=true`).
  STOP and report to the owner; do not root.
- **Sink service absent** → Huawei stripped it out, and Bluetooth receiving is impossible on
  this firmware. Propose the AirPlay (Wi-Fi) fallback to the owner.
- **Sink profile already running / SDP advertises 0x110B** → it works without root. Go
  straight to Step 4.

### Step 3: Install and run the app
```
adb install -r dist\AuxLink-0.1.0-debug.apk
adb shell am start -n com.auxlink/.ui.MainActivity
adb logcat -s AuxLink/SVC AuxLink/BT AuxLink/SINK AuxLink/AVRCP AuxLink/AUX AuxLink/PWR AuxLink/PROBE
```
If the install fails with `INSTALL_FAILED_USER_RESTRICTED`, the owner must enable
Developer options → "Install via USB" on the phone.

In the app:
- **White capsule (bottom-left):** plays an L-then-R test tone, which proves the 3.5 mm → AUX
  path.
- **DIAG pill:** shows the sink verdict and probe lines. **SHARE REPORT** exports them. The
  same data is in logcat and in `/data/data/com.auxlink/files/auxlink-events.log`; that file
  needs `run-as`, which works because the APK is debuggable:
  `adb shell run-as com.auxlink cat files/auxlink-events.log`
- **Red PAIR key:** makes the phone discoverable for 5 minutes. **Centre of the wheel:**
  play/pause.

### Step 4: Physical tests (only if the sink works)
Run these with the owner holding the iPhone: discovery and pairing as NISSAN MARCH; audio
streaming; AUX output in the car; USB charging during playback; screen-off playback;
auto-reconnect after Bluetooth off/on on both phones and after a Huawei reboot; and 1 hour of
playback while watching battery temperature (DIAG / PWR log).

Huawei power management: set AuxLink to "Manage manually" (all three switches on) under
Settings → Battery → App launch, and exempt it from battery optimisation (SYSTEM panel →
buttons).

### Report back to the owner
State plainly what was tested on the device and what was not.

---

## Context: what was established in the first session (2026-12-11)

### Findings
- **The reference module does NOT work on this phone as-is.**
  [Sac-94/Android-A2DP-Sink-Magisk](https://github.com/Sac-94/Android-A2DP-Sink-Magisk) only
  sets `bluetooth.profile.a2dp.sink.enabled` / `bluetooth.profile.avrcp.controller.enabled`
  via `resetprop` and uses `cmd overlay fabricate`. The Bluetooth stack only reads those
  sysprops on Android 13+, and `fabricate` only exists from Android 12 on. It was tested only
  on a Nothing Phone (1) running Android 15. The P30 Lite tops out at **EMUI 10 / Android 10**.
- **Android 10 source (verified, LineageOS 17.1 = AOSP 10 `packages/apps/Bluetooth`):**
  - `res/values/config.xml`: `profile_supported_a2dp_sink=false`,
    `profile_supported_avrcp_controller=false`,
    `a2dp_sink_automatically_request_audio_focus=false`.
  - `A2dpSinkStreamHandler` renders audio only while com.android.bluetooth holds audio focus.
    It requests focus on `SNK_PLAY`, or on `SRC_STR_START` / `SRC_PLAY` only if the
    auto-focus flag is set or the device is a TV/IoT device.
  - `avrcpcontroller/BluetoothMediaBrowserService` is **exported**, and `onGetRoot` returns a
    root for any caller. Its session's `onPlay()` calls `onPrepare()` (which requests focus)
    and sends AVRCP PLAY. **So once the sink is enabled, a normal app can start audio by
    connecting a MediaBrowser to it and calling play.** AuxLink does this (`SinkController`).
  - The sink binder's `connect()`, `isA2dpPlaying()` and `getAudioConfig()` have no
    privileged-permission check; AuxLink calls them via reflection.
  - Android 10 does NOT broadcast the sink PLAYING_STATE_CHANGED intent; AuxLink polls
    `isA2dpPlaying` instead.
- **Root on the P30 Lite (Kirin 710) is hard.** These come from a background web-research
  pass and are mostly UNVERIFIED (many sources were blocked):
  - Huawei stopped issuing unlock codes in 2018.
  - PotatoNV says Kirin 710 is incompatible.
  - The reported route is to downgrade to EMUI 9.1, short the testpoint (open the phone),
    unlock with a paid or free Kirin tool, then patch recovery_ramdisk with Magisk. There is
    no working TWRP.
  - The risks are a data wipe and bricking.
- **No non-root A2DP-sink app exists**, because there is no public API for it.
- **The native stack may also need `BTA_AV_SINK_INCLUDED`.** This comes from an old AOSP
  thread and is UNVERIFIED for Android 10, so a resource overlay alone might not be enough.
- **iPhone streaming to an Android sink:** no reports found. Untested.
- **No-root fallback if Bluetooth is impossible:** AirPlay 1 (RAOP) receiver over Wi-Fi.
  `jqssun/android-airplay-server` (GPL-3, UxPlay via JNI) exists. iOS 18 AirPlay-1 support
  status is unconfirmed.

### Architecture (implemented)
Kotlin + Jetpack Compose, minSdk 26, targetSdk 35, package `com.auxlink`. The audio is decoded
and played **inside the system Bluetooth process** (its AudioTrack on STREAM_MUSIC goes to
the wired jack). The app is only a controller, monitor and diagnostics tool:

| File | Role |
|---|---|
| `app/src/main/java/com/auxlink/bt/SinkProbe.kt` | Non-root capability probe: reads com.android.bluetooth resource flags, declared services, binds the hidden A2DP_SINK proxy (profile 11), and reads the adapter's SDP UUIDs (looks for 0x110B) |
| `bt/SinkController.kt` | Keeps BT on, sets the adapter name, tracks the sink connection, focus/play via the stack's media browser (falls back to media keys), reconnects to the last iPhone, discoverable intent |
| `bt/BtConst.kt` | Hidden constants and class names |
| `audio/AuxMonitor.kt` | Wired jack detection, charging, battery temperature, media volume (set on plug-in/connect only, so it never fights the iPhone's volume) |
| `audio/TestTone.kt` | L-then-R 440 Hz tone (transient focus) |
| `audio/LevelMeter.kt` | Visualizer on session 0 for meters/waveform (needs RECORD_AUDIO; may be refused by the ROM) |
| `service/ReceiverService.kt` | Foreground service (connectedDevice) + notification with play/pause |
| `service/BootReceiver.kt` | Auto-start on boot |
| `data/*` | Settings (default name `NISSAN MARCH`), event log (persisted), shared state |
| `ui/**` | Landscape "recorder" UI replicating the owner's reference image. Functional, but never visually checked on a device. **Paused by the owner.** |

### Build
- Prebuilt: `dist/AuxLink-0.1.0-debug.apk`, signed with the committed sideload key
  `keystore/auxlink-sideload.jks` (password `auxlink`; debug-grade, NOT for Play).
- To build locally you need JDK 17+ and the Android SDK (platform 35, build-tools 34/35).
  Set `sdk.dir` in `local.properties`, then run `gradlew.bat assembleDebug`. The APK lands in
  `app/build/outputs/apk/debug/`.

### Not done yet
- Any test on the physical phone.
- A root-path Android-10 RRO overlay module: designed but not built, and it must not be
  installed without the owner's approval.
- An AirPlay fallback (needs the owner's decision).
- A CI workflow, and screenshot verification of the UI.
