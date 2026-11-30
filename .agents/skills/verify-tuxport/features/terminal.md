# Start Linux and run a command

## Sub-features

- First-run import of the bundled Alpine Linux system.
- Branded startup progress and an actionable failure state.
- A usable interactive shell with terminal output and keyboard input.

## How to get to it (user POV)

1. Launch Tuxport from the Android launcher.
2. Wait for the startup panel to yield to the Alpine shell prompt.
3. Enter a harmless command such as `echo TUXPORT_VERIFY_OK` and press Enter.
4. Confirm the command's output appears in the terminal.

## Driving it with the emulator

Use the `Launch` and `Doctor` sections in [`../SKILL.md`](../SKILL.md), then run:

```sh
.agents/skills/verify-tuxport/verify-android.sh doctor
.agents/skills/verify-tuxport/verify-android.sh smoke
```

Inspect `before.png` and `after.png` in `$TUXPORT_VERIFY_EVIDENCE`. The latter must show
`TUXPORT_VERIFY_OK` below the prompt. `StartupStateTest` checks loading/error actions without a
guest; `MachineTest` checks kernel and guest-shell behavior. Neither substitutes for the visible
smoke journey.

## Gotchas

- The first launch imports Alpine before a shell exists. Do not treat a resumed Activity or a black
  terminal surface as readiness.
- This APK contains only `arm64-v8a`; the helper requires an arm64 AVD or an x86_64 AVD with
  functioning ARM translation.
- Keep the smoke command side-effect-free. First boot may probe package mirrors, but the test
  command itself needs no external network.
