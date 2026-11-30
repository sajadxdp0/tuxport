# Open web pages in Tuxport

## Sub-features

- Open HTTP(S) links from the terminal in the in-app browser.
- Navigate or search from the address field, use tabs, and find page text.
- Hand unsupported schemes to Android only after explicit user action; downloads and site
  permissions remain user-mediated.

## How to get to it (user POV)

1. From a ready guest shell, run `xdg-open https://example.com` (remote network required), or
   open an HTTP(S) link printed in terminal output.
2. For a deterministic local proof, use the fixture recipe below and run
   `xdg-open http://127.0.0.1:8765/`.
3. Confirm the page opens in Tuxport, not a separate browser.
4. Use the address field, **Tabs**, and **Find in page** controls.
5. Return to the terminal with Android Back.

## Driving it with the emulator

The address field is `browser_address`; stable action IDs include `browser_reload`, `browser_tabs_button`,
`browser_more`, `browser_find_text`, and the find previous/next/close controls. These are visible in
the saved UI hierarchy after the browser opens.

#### Deterministic local page

Start a fixture server on the host and forward its port to the emulator:

```sh
mkdir -p "$TUXPORT_VERIFY_EVIDENCE/site"
printf '%s\n' '<!doctype html><title>Tuxport QA</title><h1>TUXPORT_BROWSER_OK</h1>' > "$TUXPORT_VERIFY_EVIDENCE/site/index.html"
python3 -m http.server 8765 --bind 0.0.0.0 --directory "$TUXPORT_VERIFY_EVIDENCE/site" >"$TUXPORT_VERIFY_EVIDENCE/browser-server.log" 2>&1 &
server_pid=$!
serial="emulator-${TUXPORT_VERIFY_PORT:-5560}"
adb -s "$serial" reverse tcp:8765 tcp:8765
```

From Tuxport, run `xdg-open http://127.0.0.1:8765/`. Confirm `TUXPORT_BROWSER_OK` is visible and
`browser-server.log` contains `GET /` with status 200. Stop only the process started above and
remove the reverse mapping, including after a failed page load:

```sh
kill "$server_pid"
adb -s "$serial" reverse --remove tcp:8765
```

Focused deterministic check:

```sh
ANDROID_SERIAL=emulator-5560 android/gradlew -p android connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.sajadxdp0.tuxport.BrowserInputTest
```

`BrowserInputTest` covers address and search parsing without external network. Exercise loading,
page-find, and tab switching through the live app. A new tab must show a blank address while the
original page remains available in its tab. `BrowserActivityTest` is not a reliable live-session
test seam: `ActivityScenario` cannot reliably tear down the `singleTask` browser activity.

## Gotchas

- The guest browser helper acknowledges Android accepting the browser intent, not successful page
  load, authentication, or availability of the destination.
- Only HTTP(S) is accepted from the guest. File/content access and mixed content are disabled;
  third-party cookies are off by default.
- A remote-page journey requires network. Do not interpret an offline error page as a bridge
  failure; use `BrowserInputTest` for deterministic offline parsing evidence.
- Android debug cleartext traffic is permitted to `127.0.0.1`, not the emulator host alias
  `10.0.2.2`; use `adb reverse` for the local HTTP fixture.
