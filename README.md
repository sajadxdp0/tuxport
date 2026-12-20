<p align="center">
  <img src="docs/logo.svg" width="72" alt="Tuxport logo">
</p>

<h1 align="center">Tuxport</h1>

<p align="center">
  A Linux terminal for Android.<br>
  Alpine Linux is bundled with the app. No root access required.
</p>

<p align="center">
  <a href="https://github.com/sajadxdp0/tuxport/releases"><strong>Download</strong></a>
</p>

<p align="center">
  <img src="docs/screenshots/terminal.png" width="270" alt="Tuxport running an Alpine Linux shell on Android">
</p>

## What Tuxport does

Tuxport runs a complete Linux command line on an unrooted Android phone or
tablet. Alpine Linux 3.24 ships inside the APK, so the first launch opens a
root shell without setup, downloads or a rooted device. Debian is available
from Settings. Termux is offered when the Android host exposes ARM64 Bionic;
selecting it downloads a verified bootstrap and installs packages from the
official Termux repository with `pkg`.

Inside the terminal, the environment is a normal Linux system:

- `apk` installs packages from the Alpine repositories, over the phone's
  network.
- `pkg` installs Termux packages from the official Termux repository; use
  `pkg update`, `pkg search <package>`, and `pkg install <package>`.
- Unmodified ARM64 binaries run as they are: Python, Node.js, Go, Rust,
  tmux, Vim and the OpenCode CLI.
- Programs keep running while the screen is off, and notifications report
  finished commands, bells and listening ports.
- The terminal is Ghostty's libghostty-vt, with tabs, an extra keys row,
  scrollback find and safe paste confirmation.
- Import files or a whole folder from Android into the current distro's home
  directory. Tuxport uses Android's file picker for the items you choose; it
  does not request broad all-files access.
- A privacy lock requires biometrics to reopen the app, and a diagnostic log
  exporter helps with problems.
- Check for updates in Settings downloads a newer release's package,
  and Android's installer takes it from there.

The execution mode is selectable. The default translates guest instructions
into native code for speed. An interpreter mode runs every instruction step
by step and exists for troubleshooting.

## How it works

Tuxport executes unmodified ARM64 Linux binaries inside the Android app
process. A CPU engine translates ARM64 instructions into ARM64 code and
interprets the instructions it does not translate. A user-space kernel
implements the Linux system calls, and the terminal runs on Ghostty's
libghostty-vt.

## Requirements

Android 11 or later on a 64-bit ARM device.

## Development

Requirements: JDK 17 or later, the Android SDK with platform 37 and NDK
29.0.14206865, Rust through rustup (`rust-toolchain.toml` pins the version),
`cargo install cargo-ndk --locked`, and Zig 0.17.x on `PATH` or as `zig.path`
in `android/local.properties`.

From the repository root:

```sh
scripts/fetch-rootfs      # Alpine minirootfs and the bundled packages
scripts/fetch-ghostty     # libghostty-vt source and its Zig packages

cd android
./gradlew installDebug                # build and install on a device
./gradlew assembleRelease             # release APK with R8 shrinking
./gradlew connectedDebugAndroidTest   # instrumentation tests on a device
```

Release signing: create a keystore and point the build at it through
`android/local.properties` (gitignored):

```properties
signing.storeFile=/absolute/path/tuxport-release.keystore
signing.storePassword=...
signing.keyAlias=tuxport
signing.keyPassword=...
```

Without these entries the release build falls back to the debug key, so
builds on machines without the keystore keep working. Keep the keystore
and its password private and backed up: it is what future releases must
be signed with to install over this one.

The Rust workspace tests need an ARM64 Linux host or container.
`scripts/dev cargo test --workspace` runs them in the project container.
On an x86 host the container runs emulated: expect everything to be slow,
and network-heavy flows (mirror probes, `npm`, the differential suite's
package installs) to stall; use real ARM64 hardware or CI for those.

`scripts/fetch-rootfs` from the repository root brings in the Alpine
minirootfs and the bundled packages. `scripts/difftest <case>` reruns one
differential case; the `Difftest` workflow does it on a runner.

Two of the checks are environment-sensitive. The kernel's
`resets_and_dead_listeners_do_not_spin` test is timing-based and can fail
once on a loaded runner, passing on rerun. The differential suite in
`Full tests` compares sysctl state with the host kernel, which changes
with runner image updates, so a nightly failure there is worth a rerun
of the single case first; `Difftest` above does that on demand.

## Documentation

- [Architecture overview](docs/design/README.md) and the
  [module index](.agents/MODULES.md) for navigating the source.
- [Module maps](.agents/maps) for current behavior and tests.
- Coding agents should start with [AGENTS.md](AGENTS.md).

## License

Tuxport is Copyright (C) 2026 Sajad, licensed under the
[GNU Affero General Public License, version 3 or later](LICENSE).

Bundled third-party software keeps its own licenses: libghostty-vt and its
dependencies, JetBrains Mono, and the Alpine Linux packages. Read them in
Settings, under Open source licenses.
