# In-app browser (android/browser) Map

> Static understanding snapshot, not a decision history.
> See `.agents/decisions/android/browser.md` for the paired decision history.
>
> Verified: 2026-11-26 (implementation, compilation and focused instrumentation checks)

## Responsibilities

`android/browser` owns the tabbed WebView opened by terminal links and the guest browser
launcher. It provides the omnibox, local new-tab page, navigation, tab switcher, find-in-page,
desktop mode, downloads, sharing, external-browser handoff and site-permission prompts.

Root: `BrowserActivity.kt`, `BrowserInput.kt`, `BrowserStartPage.kt`,
`res/layout/browser_activity.xml`, `res/layout/browser_tabs.xml`,
`res/layout/browser_tab_item.xml`, and the browser-specific drawables.

Outside the module: `TerminalLinks` routing (android/terminal), the authenticated loopback
endpoint (android/service), app-wide privacy gates (android/privacy), manifest/build packaging
(android/build), and instrumentation source (android/tests).

## Key types

- `BrowserActivity` — one activity with up to 20 `Tab`s; only the current WebView is attached.
  Each tab owns its WebView, title, URL, desktop-mode flag and loading/renderer state.
- `BrowserInput` — deterministic omnibox parsing: explicit HTTP(S), host-like input with HTTPS,
  or DuckDuckGo search; arbitrary schemes are never navigated directly.
- `BrowserStartPage` — localized offline HTML generated from string resources, with the canonical
  Tuxport prompt, search and quick links.

## Public entry points

- `BrowserActivity.intent(context, url)` — explicit browsable `ACTION_VIEW` intent used by
  `TerminalLinks`; `EXTRA_URL` carries the validated URL.
- `BrowserActivity` is not exported. `singleTask` reuses the activity and `onNewIntent` opens an
  additional tab.
- `BrowserBridge.isWebUrl` remains the shared validation gate for guest and download URLs.

## Data flow / lifecycle

- Creation restores tab metadata from saved instance state or opens the requested URL/new-tab
  page. Recreation reloads each URL; WebView history and form state are not persisted.
- WebViews disable file/content access, file-URL access, universal file access and mixed content.
  JavaScript, DOM storage, Safe Browsing, zoom and first-party cookies are enabled. Third-party
  cookies are off by default and can be enabled from the menu.
- Main-frame HTTP(S) navigates internally. `mailto`, `tel`, `sms`, `geo` and `market` hand off to
  Android; unknown schemes are blocked. SSL errors cancel the load and show a recoverable error.
- Renderer exit removes the dead WebView and offers retry. Retry creates a replacement WebView.
- Camera/microphone requests and geolocation first show a Tuxport confirmation, then Android's
  runtime permission prompt. Denial or privacy lock rejects the request.
- File uploads use `ACTION_GET_CONTENT`; no storage permission is requested. HTTP(S) downloads use
  `DownloadManager` into public Downloads with a system notification.
- The tab bottom sheet supports selection, close buttons and swipe-to-close. The current tab is
  exposed through selected state and a localized state description.
- `onStop` pauses all WebViews; `onStart` resumes the current one. Destruction cancels callbacks,
  dismisses the sheet and destroys live WebViews.

## Dependencies (inbound / outbound)

### Inbound

- `TerminalLinks` and `MainActivity.onOpenUrl` launch validated web URLs.
- `Privacy` protects the activity, dialogs, bottom sheet and final external handoffs.
- Material Components, AndroidX Activity Result/WebKit, Android WebView and DownloadManager.

### Outbound

- Android's browser/file-picker/download/permission handlers for explicit user actions.
- Network destinations chosen by the user or page; Tuxport adds no analytics or remote assets.

## Invariants and gotchas

- No JavaScript bridge is installed. Web content cannot call app/Kotlin/native methods directly.
- Only explicit HTTP(S) URLs enter through the guest bridge; downloads repeat that validation.
- Tab metadata survives recreation, but pages reload. Do not assume WebView `saveState` is a
  stable cross-API persistence mechanism; platform 37 exposes a different signature.
- The local start page is generated from localized resources; do not restore the removed static
  English asset as a second source of copy.
- Browser runtime permissions must remain site-initiated and double-confirmed; update the public
  privacy policy with any permission or data-flow change.

## To verify

- Compile/lint and focused browser tests on API 36; real camera/microphone/location flows,
  downloads, file uploads, popup windows, OAuth, process death and physical-device browsers remain
  unverified.
