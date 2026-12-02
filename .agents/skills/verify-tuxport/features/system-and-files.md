# Manage the Linux system and file access

## Sub-features

- Open Settings from the terminal's **More options** menu.
- View the active distribution and choose a supported system operation.
- Use Android's document picker for imports; grant other apps access to guest files only after the
  explicit Settings confirmation.

## How to get to it (user POV)

1. From the terminal, open **More options → Settings**.
2. On a clean profile, confirm **Alpine Linux 3.24**, **Automatic (root)**, Privacy mode **Off**,
   and **Allow other apps to access files** **Off**.
3. To test file import, place a disposable file in Android **Downloads**, choose it through
   **Import files**, and confirm its saved guest path.
4. Confirm imported contents from the guest shell. Do not enable external file access unless that
   permission path is the feature being tested.

## Driving it with the emulator

Use the isolated AVD from [`../SKILL.md`](../SKILL.md). The focused `MachineTest` cases exercise
store and provider behavior; the explicit Settings and Android picker journey still needs a live
screen capture when those surfaces change.

```sh
ANDROID_SERIAL=emulator-5560 android/gradlew -p android connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.sajadxdp0.tuxport.MachineTest
```

Record the source file and destination visible in the guest, plus the picker/Settings screens when
relevant. Keep all test files inside the disposable AVD.

#### File import

Create a fixture in the evidence directory and place it in Android Downloads:

```sh
printf 'TUXPORT_FILE_IMPORT_OK\n' > "$TUXPORT_VERIFY_EVIDENCE/tuxport-verify-import.txt"
serial="emulator-${TUXPORT_VERIFY_PORT:-5560}"
adb -s "$serial" push "$TUXPORT_VERIFY_EVIDENCE/tuxport-verify-import.txt" /sdcard/Download/tuxport-verify-import.txt
```

In Tuxport, tap **Import files**. In Android Files, choose **Downloads → tuxport-verify-import.txt**.
Confirm Tuxport reports `/root/tuxport-verify-import.txt`; close the confirmation and run
`cat /root/tuxport-verify-import.txt`. The terminal must print `TUXPORT_FILE_IMPORT_OK`.

#### Privacy authentication

For this sub-feature, enroll a disposable device PIN through Android **Settings → Security &
privacy → Set a screen lock → PIN**. In Tuxport Settings, enable Privacy mode and authenticate with
the PIN. Press Home, reopen Tuxport, confirm the system authentication prompt appears, then submit
the PIN and confirm the app resumes. Authenticate again when disabling Privacy mode. Android
secure-window screenshots may be black; inspect the saved accessibility hierarchy and the
top-resumed activity instead. The standard smoke journey must leave privacy and external file
access off.

## Gotchas

- The Files provider's external access is off by default and privacy mode can refuse enabling it.
  Preserve that default during ordinary smoke runs.
- Switching distributions keeps each distro's store; resetting deletes only the selected distro's
  data. Exercise resets only on the dedicated disposable AVD and capture the result before cleanup.
- Network-dependent Debian download coverage requires
  `-Pandroid.testInstrumentationRunnerArguments.network=true` and downloads about 50 MB.
