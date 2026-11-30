# Manage terminal tabs and find output

## Sub-features

- Open, switch, list, and close terminal sessions.
- Search terminal scrollback and move between matches.
- Retain accessible names and current-tab state on the tab controls.

## How to get to it (user POV)

1. Start a shell and use the top bar's **New tab** control.
2. Switch between the numbered tabs and open **Tab list** to choose a session.
3. Run a harmless command with a distinctive word in each tab.
4. Use **More options → Find**, enter one word, and move between matches.
5. Close the extra tab and confirm the remaining shell stays available.

## Driving it with the emulator

Start from the dedicated AVD in [`../SKILL.md`](../SKILL.md). Inspect the `content-desc` values in
the saved `*-window.xml` hierarchy before touch automation; terminal toolbar controls expose
localized descriptions such as **New tab** and **Tab list**. Use the bounds of the matching node,
not a guessed screen coordinate.

Focused instrumentation checks:

```sh
ANDROID_SERIAL=emulator-5560 android/gradlew -p android connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.sajadxdp0.tuxport.TerminalChromeTest
ANDROID_SERIAL=emulator-5560 android/gradlew -p android connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.sajadxdp0.tuxport.TabListTest
```

These tests validate control contracts and session identity. Capture a before/after screen when
checking a real tab or search journey.

## Gotchas

- Tab numbers are positions, not stable session IDs. Confirm a tab by its title/current state, not
  by assuming its number survives a close.
- The tab list overlays the terminal and extra-key row. Close it before interpreting a tap that
  appears not to reach the terminal.
- Search is terminal scrollback search, not Android page search; browser page search is mapped in
  [the browser feature](browser.md).
