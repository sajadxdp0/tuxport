# In-app browser (android/browser) Decisions

> Snapshot of current consensus. Evolution: `git log --grep="MODULE: android/browser"`

## Active

### D1: Terminal web links use a private in-app browser
- **What**: `TerminalLinks` opens HTTP(S) in `BrowserActivity`; the activity is not exported and guest requests still require a focused terminal. Users can explicitly hand a page to their default browser.
- **Why**: A Custom Tab handoff loses tabs, downloads, find and session continuity. Keeping browsing inside the app matches the terminal workflow and branded navigation.
- **Tradeoffs**: WebView security and lifecycle are now app responsibilities; external browsers may have specialized compatibility or password managers.
- **Watch out**: Verify OAuth, popup windows, downloads, uploads and browser-specific sites on real devices.
- **Source**: android/browser implementation in this change

### D2: Browser persistence saves tabs, not WebView internals
- **What**: Saved instance state stores tab identity, title, URL, desktop mode and current index; recreation reloads each URL.
- **Why**: Platform 37 changed WebView state APIs, and serialized WebView internals are not a stable contract across Android versions or process death.
- **Tradeoffs**: Form contents, scroll position and back/forward history are lost on recreation.
- **Watch out**: Revisit only with measured user need and version-specific tests.
- **Source**: android/browser implementation in this change

### D3: Browser permissions and content access fail closed
- **What**: File/content access, file-URL bridges, universal access and mixed content are disabled; third-party cookies default off; site camera/microphone/location access requires Tuxport confirmation plus Android permission; unknown URL schemes are blocked.
- **Why**: Web content is untrusted, and the browser must not inherit guest filesystem or app capabilities.
- **Tradeoffs**: Some sites requiring third-party cookies or mixed content need the explicit cookie setting or another browser.
- **Watch out**: Keep the privacy policy and manifest permissions synchronized with this decision.
- **Source**: android/browser implementation in this change
