<p align="center">
  <img src="docs/logo.svg" width="72" alt="Tuxport logo">
</p>

<h1 align="center">Tuxport</h1>

<p align="center">
  ARM64 Linux environments in an Android terminal. No root required.
</p>

<p align="center">
  <a href="https://github.com/sajadxdp0/tuxport/releases/latest">
    <img src="https://img.shields.io/github/v/release/sajadxdp0/tuxport?label=Download%20the%20latest%20APK&amp;style=for-the-badge&amp;logo=android&amp;logoColor=white&amp;color=3ddc84" alt="Download the latest APK">
  </a>
  &nbsp;·&nbsp;
  <a href="https://github.com/sajadxdp0/tuxport/issues">Report an issue</a>
</p>

<p align="center">
  <a href="https://github.com/sajadxdp0/tuxport/actions/workflows/android.yml"><img src="https://github.com/sajadxdp0/tuxport/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build status"></a>
  <a href="https://github.com/sajadxdp0/tuxport/actions/workflows/ci.yml"><img src="https://github.com/sajadxdp0/tuxport/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI status"></a>

  <a href="https://github.com/sajadxdp0/tuxport/blob/main/LICENSE"><img src="https://img.shields.io/github/license/sajadxdp0/tuxport" alt="AGPL-3.0-or-later license"></a>
</p>


Tuxport runs ARM64 Linux command-line environments on Android 11 and later. Alpine Linux is bundled with the app and ready on first launch. Debian and Termux are available as optional downloads in Settings.

## Features

- **Linux package managers:** use `apk` in Alpine, `apt` in Debian, or `pkg` with Termux's official repositories.
- **ARM64 Linux tools:** run standard Linux binaries and development tools, including Python, Node.js, Go, Rust, tmux, and Vim.
- **A capable terminal:** tabs, scrollback search, an extra-keys row, and safe-paste confirmation, powered by Ghostty's `libghostty-vt`.
- **Background sessions:** commands can continue while the screen is off; notifications report completed commands and listening ports.
- **Local files:** import selected files or folders through Android's system picker. Tuxport does not request all-files storage access.
- **Privacy and diagnostics:** optional biometric lock and diagnostic-log export.

## Screenshots

<table>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/screenshots/terminal.png" width="260" alt="Alpine Linux terminal session in Tuxport">
      <br><strong>Alpine terminal</strong><br>
      <sub>Bundled Alpine, tabs, and the extra-keys row.</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/screenshots/import-dialog.png" width="260" alt="Tuxport Android import dialog with file and folder options">
      <br><strong>Android file import</strong><br>
      <sub>Import selected files or a folder through Android's picker.</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/screenshots/debian-package-install.png" width="260" alt="Debian 13 installing the hello package and printing Hello, world! in Tuxport">
      <br><strong>Debian package install</strong><br>
      <sub>Install <code>hello</code> with <code>apt</code> and run it.</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/screenshots/termux-package-install.png" width="260" alt="Termux installing the tree package with pkg and printing its version in Tuxport">
      <br><strong>Termux package install</strong><br>
      <sub>Install <code>tree</code> with <code>pkg</code> and run <code>tree --version</code>.</sub>
    </td>
  </tr>
</table>

## Install and use

Download the ARM64 APK from the [latest GitHub release](https://github.com/sajadxdp0/tuxport/releases/latest). Tuxport does not require a rooted device.

Launch the app to open Alpine. Choose Debian or Termux from Settings if you need another environment. Install packages with the manager for the selected distro:

```sh
# Alpine
apk update
apk add python3

# Debian
apt update
apt install python3

# Termux
pkg update
pkg install python
```

Tuxport uses Android's Storage Access Framework for file import. Android grants access only to the items you select; there is no broad storage permission to enable.

## How it works

Tuxport runs Linux programs inside the Android app process. Its CPU engine translates guest ARM64 instructions, a user-space kernel implements Linux system calls, and `libghostty-vt` renders the terminal. The fast translation engine is the default; an interpreter mode is available for troubleshooting.

## Development

See the [Android development guide](android/README.md) for toolchain requirements, signing, build variants, and device tests. After installing the prerequisites, fetch the bundled sources and build from the repository root:

```sh
scripts/fetch-rootfs
scripts/fetch-ghostty

cd android
./gradlew assembleDebug lintDebug
./gradlew connectedDebugAndroidTest
```

The [architecture overview](docs/design/README.md) describes the kernel, execution engine, and project structure.

## License

Tuxport is licensed under the [GNU Affero General Public License v3.0 or later](LICENSE). Bundled third-party components retain their own licenses, available in the app under **Open source licenses**.
