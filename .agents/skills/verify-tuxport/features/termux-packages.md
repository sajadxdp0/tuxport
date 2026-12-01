# Install Termux packages

## Sub-features

- Choose the Termux distribution on an ARM64 Android host; its pinned bootstrap is downloaded only when selected.
- Use the official Termux package repository through `pkg` as the unprivileged `termux` account.
- Update indexes, search for packages, install them, and run the installed executables.
- The welcome text explains `pkg update`, `pkg search`, `pkg install`, and `pkg help`.

## How to get to it (user POV)

1. Open **More options → Settings → System → Linux distribution** and select **Termux**.
2. Wait for the verified bootstrap download/import and the terminal prompt.
3. At the `termux` prompt, run `pkg update`, then `pkg search hello` and `pkg install hello`.
4. Run `hello`; the observable result is `Hello, world!`. The automatic login is the Termux user (uid 1000); package installation as root is rejected by `pkg`.

## Driving it with the emulator

Use the isolated emulator and evidence rules in [`../SKILL.md`](../SKILL.md). On an ARM64 AVD, drive Settings → Linux distribution → Termux, wait until the guest shell is ready, then enter the commands above through the terminal. Capture the distro selection, the terminal commands, the installed package output and the `hello` result. Verify `id -u` is `1000` and that `PREFIX=/data/data/com.termux/files/usr`.

The focused instrumentation journey installs and executes a real Termux package:

```sh
ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5560}" android/gradlew -p android connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.sajadxdp0.tuxport.MachineTest#termuxPkgInstallsExecutablePackages \
  -Pandroid.testInstrumentationRunnerArguments.network=true \
  -Pandroid.testInstrumentationRunnerArguments.termux=true
```

On an x86_64 AVD, stage ARM64 Bionic files from a matching Android 16 ARM64 device into the
app's private files directory. The system `libc++.so` must come from that same Android
runtime; the NDK `libc++_shared.so` does not satisfy the `liblog.so` ABI. The AVD's
`linkerconfig/ld.config.txt` is generated at boot, so pull it from the test AVD itself.

For a native ARM64 Android device, do not stage a fixture; the app copies its own Bionic
runtime. The x86_64 fixture path is for the emulator only: API 36's `libndk_translation`
aborts in `ExecRegionAnonymousFactory::Create` during the `apt update` workload, even on
an 8 GB AVD. Use native ARM64 hardware for end-to-end package-install verification.

```sh
serial="${ANDROID_SERIAL:-emulator-5560}"
fixture="${TUXPORT_BIONIC_FIXTURE:?set this to the extracted Bionic fixture root}"
arm64_serial="${TUXPORT_ARM64_DEVICE:?set this to a connected ARM64 Android 16 device}"
for path in \
  apex/com.android.runtime/bin/linker64 \
  apex/com.android.runtime/lib64/bionic/libc.so \
  apex/com.android.runtime/lib64/bionic/libdl.so \
  apex/com.android.runtime/lib64/bionic/libm.so \
  system/lib64/liblog.so \
  system/lib64/libc++.so; do
  destination="$fixture/$path"
  mkdir -p "$(dirname "$destination")"
  adb -s "$arm64_serial" pull "/$path" "$destination"
done
mkdir -p "$fixture/linkerconfig"
adb -s "$serial" pull /linkerconfig/ld.config.txt "$fixture/linkerconfig/ld.config.txt"
adb -s "$serial" push "$fixture" /data/local/tmp/termux-bionic
adb -s "$serial" shell chmod -R a+rX /data/local/tmp/termux-bionic
adb -s "$serial" shell run-as io.github.sajadxdp0.tuxport mkdir -p files/termux-bionic
adb -s "$serial" shell run-as io.github.sajadxdp0.tuxport cp -R \
  /data/local/tmp/termux-bionic/. files/termux-bionic/
```

The instrumentation case reads staged Bionic files from the target app's private files directory.
Clean up the fixture and AVD after the run.

The integration test asserts the Termux uid, prefix, `pkg` help, repository update, package installation and executable output. Keep the AVD and test store disposable; the test removes its temporary store in `finally`.

## Gotchas

- Termux is offered only when the Android host exposes an ARM64 Bionic linker. The app APK and pinned bootstrap are ARM64; an x86_64 AVD needs a matching ARM64 Bionic fixture for the instrumentation test.
- A 2 GB x86_64 AVD also hits Tuxport's app-memory limit and OOM-kills guest `apt`. Four GB avoids that limit, but not the translation-layer abort above.
- The ~33 MB bootstrap is fetched on demand and is not bundled in the APK. Package index updates and package installs need network access.
- `pkg` refuses uid 0. Choose the `termux` account or automatic login; root remains available for system administration but is not the package-install account.
- Do not point the package manager at Alpine or Debian repositories; Termux packages use the official Termux apt repository.
