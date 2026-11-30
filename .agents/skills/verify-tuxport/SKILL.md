---
name: verify-tuxport
description: >-
  Launch Tuxport on an isolated Android emulator with ARM execution support, check the live app,
  drive a terminal smoke journey, and retain screenshots and logs. Use before shipping Android
  changes or when verifying terminal, tab, browser, Settings, or Files behavior.
---

# Verify Tuxport on Android

Use a disposable AVD only. The APK packages `arm64-v8a` native code. The helper chooses an
Android 36 Google APIs image matching the host; on x86_64 it requires an ARM native bridge for
the APK. A QEMU arm64 image cannot run on an x86_64 host. Never use a personal device or shared AVD.

## Launch

Requirements: Android SDK command-line tools and emulator, JDK 17+, the repository's Android
build prerequisites from [`android/README.md`](../../../android/README.md), and an Android 36
Google APIs image for the host architecture. On x86_64, the image must provide an ARM native
bridge; otherwise use an arm64 host. The first app launch imports the Alpine rootfs bundled in
the APK; it does not need a rootfs download. The service probes package mirrors after import, so
first shell readiness may take longer than an Activity launch.

From the repository root:

```sh
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
export TUXPORT_VERIFY_EVIDENCE="${TMPDIR:-/tmp}/tuxport-verify-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$TUXPORT_VERIFY_EVIDENCE"
.agents/skills/verify-tuxport/verify-android.sh setup
.agents/skills/verify-tuxport/verify-android.sh start
.agents/skills/verify-tuxport/verify-android.sh install
.agents/skills/verify-tuxport/verify-android.sh launch
```

`setup` creates only the dedicated `tuxport-verify-<uid>` AVD and installs its host-matching
Android 36 system image if absent. `start` wipes that newly created AVD's app data, starts it on
`emulator-5560`, and waits for Android boot. If the AVD name or serial is already in use, stop and
choose a different `TUXPORT_VERIFY_AVD`/`TUXPORT_VERIFY_PORT`; the helper refuses to take over an
existing instance. Wait until the branded startup panel is replaced by the Alpine shell prompt.
An Activity being resumed is not a ready guest.

## Doctor

Run the read-only health check before driving and again after any unexpected result:

```sh
.agents/skills/verify-tuxport/verify-android.sh doctor
```

It requires the owned AVD at the expected serial, API 36, the host-matching ABI (and a configured
ARM native bridge on x86_64), installed Tuxport package, live app process, and a Tuxport activity
as the top-resumed activity (including BrowserActivity and SettingsActivity; the Android file
picker is system-owned, so return to Tuxport before checking again). It prints the installed
version. These checks establish a driveable app process, not guest-shell readiness; confirm the
prompt visually and require the smoke output below. If instrumentation testing removed the app,
run `install` and `launch` before retrying `doctor`.

## Drive

Run the real terminal path through the visible app, not a layout setter or test-only endpoint:

```sh
.agents/skills/verify-tuxport/verify-android.sh doctor
.agents/skills/verify-tuxport/verify-android.sh smoke
```

The helper captures the screen, types `echo TUXPORT_VERIFY_OK` through Android input, presses
Enter, then captures the resulting screen. A passing drive has `TUXPORT_VERIFY_OK` visible in the
terminal after the action. If it is absent, do not call the run successful; inspect the captures,
restore the app to a known prompt, and repeat only after `doctor` passes.

The [feature map](features/README.md) contains user journeys and focused existing instrumentation
checks for the terminal, tabs/search, in-app browser, and Settings/Files. Component tests are
supporting evidence, not a replacement for driving the real user path.

## Evidence

The helper stores `before.png`, `after.png`, `*-window.xml`, and matching Logcat captures under
`$TUXPORT_VERIFY_EVIDENCE` (default: a timestamped directory in `$TMPDIR`). Keep both before and
after states so the action and result are visible. Read the screenshots and relevant log lines;
redact any personal data before sharing artifacts. Evidence is outside the AVD and survives
cleanup.

## Cleanup

After each run, including failed attempts:

```sh
.agents/skills/verify-tuxport/verify-android.sh cleanup
```

Cleanup stops only the emulator whose PID and AVD name were recorded by `setup`/`start`, deletes
that helper-created AVD, and removes its temporary ownership state. It never deletes the evidence
directory. Do not kill emulator processes by name or delete an AVD without the helper's ownership
marker.

## Helpers

`.agents/skills/verify-tuxport/verify-android.sh` is the executable harness. Its supported commands
are `setup`, `start`, `install`, `launch`, `doctor`, `smoke`, `capture <name>`, and `cleanup`; the
commands above show its invocation. It uses only the Android SDK, Gradle, and POSIX utilities.
