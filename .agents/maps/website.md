# website Map

> Static understanding snapshot, not a decision history.
> See `.agents/decisions/website.md` for the paired decision history (not yet created).
>
> Verified: 2026-11-17 (three source-research concerns and nine independently checked claims; static checks passed, external release and visual checks remain below)
>
> Maintained: 2026-11-21 (targeted verification only since the full mapping; latest change: compact vertical rhythm, unified 42rem column and tighter chrome on both pages)

## Responsibilities

`website/` owns Tuxport's minimal homepage, English privacy-policy page and maintenance
and local-preview instructions. Android modules own the behavior described by the
policy; changing this page does not change permission enforcement or data handling.

## Key types

No runtime classes or application state. `dist/index.html` contains the homepage and
`dist/privacy.html` contains the policy, each with inline CSS; `README.md` explains
preview, content maintenance and publication. `dist/favicon.svg` is a directly maintained
asset adapted from Android's canonical `ic_tuxport_prompt` and colors, and
`dist/fonts/tuxport-mono.woff2` is the app's terminal typeface (JetBrains Mono, OFL beside it)
subset for the site's glyphs, rebuilt with the README's pyftsubset command. Both pages share
inline design tokens from the app's Neon Terminal palette (`values/colors.xml`: base `#0d1117`,
cyan primary `#00e5ff`, magenta secondary `#ff4081`; text `#e6edf3`; the homepage's fact panel
and the policy's code chips use a `#161b22` surface tone) plus modern plain CSS: custom properties,
`color-mix()` hairlines, `clamp()` fluid type and spacing, and grid/flex layout, still with no
JavaScript or remote assets. Both headers are flat on the base color with a full-bleed hairline
and the inner column row, and the mono stack puts `JetBrainsMono Nerd Font` first so machines
with it use their own copy, falling back to the bundled subset. The homepage is one left-aligned
fluid column with no layout breakpoints: the prompt mark as its only visual, a short headline
with two actions, and the `dl` fact table (distribution, requirements, support — the license
row is deliberately absent) as a highlighted surface panel whose labels carry the magenta
secondary, with the cyan primary driving hovers, focus and selection; the footer is the single
colophon line "© 2026 tuxport". The policy page adds a site header linking home and keeps its
ten sections verbatim.

## Public entry points

- `dist/index.html`, opened directly or served as the static site's index; its
  hero carries the app's own favicon as the prompt mark, the page's only
  visual.
- `dist/privacy.html`, reached through the homepage's relative Privacy Policy link or
  opened directly.
- Both pages reference the local `favicon.svg` with an SVG icon link and share the
  app's dark palette: an ink-dark base with one cyan accent and quiet hairlines.
- The site is published to GitHub Pages by the Website workflow, served at
  `https://sajadxdp0.github.io/tuxport/`.
- Android Settings About opens `https://sajadxdp0.github.io/tuxport/privacy.html`
  through its shared Custom Tabs link action; the entry is implemented in `android/setup`.
- The privacy page names Sajad as the maintainer and points support requests to
  `https://github.com/sajadxdp0/tuxport/issues`.

## Data flow / lifecycle

The browser renders each document with a local SVG favicon and a locally bundled wordmark
font, without JavaScript, forms or remote assets. The homepage contains the app name, a one-sentence description and
the policy link. Content changes require editing the corresponding HTML. Preview
uses Python's standard HTTP server bound to loopback with `website/dist/` as its
document root; production hosting is outside this module. The public files live
directly in the Git-tracked `dist/` directory, with no build or copy step. Pages
Direct Upload takes that directory; Git integration uses root `website`, output
`dist` and build command `exit 0`. The maintenance README stays outside the site root.
The current project uses Direct Upload via Wrangler with production branch `main`;
local edits require another deployment and are not automatically published from Git.

The favicon mirrors Android's canonical prompt mark: the terminal prompt as solid white geometry
(a mitered chevron and an underscore bar) on a `#0d1117` rounded tile, with a fixed `26 25 56 56`
viewBox that removes adaptive-icon padding. Android derives its launcher, themed icon,
notification and Files-provider marks from the same 24 dp vector; maintainers edit the SVG
directly, with no generation step.

The ten policy sections cover local processing, diagnostics and support, network destinations,
Android permissions, security, retention/deletion, choices, changes and contact. The policy
distinguishes automatic mirror probes, local diagnostics, user-directed sharing, guest-program
traffic, and in-app browser page requests/cookies/downloads plus site-initiated runtime permissions.

## Dependencies (inbound / outbound)

### Inbound

- `android/build`: source/merged permissions, dependencies and backup exclusions.
- `android/setup`: mirrors, system downloads, repository protocols and Settings.
- `android/service`: diagnostics, terminal restoration and background execution.
- `android/privacy`, `android/documents`, `android/file-import`, `android/terminal`:
  authentication, file grants, selected imports and clipboard interactions.
- Maintainer-supplied developer identity/contact and actual support-mail handling.
- `android/terminal`: the canonical prompt vector and `values/colors.xml` are the design sources
  for favicon geometry and colors, with no automatic synchronization.

### Outbound

- Browser HTML/CSS support and system fonts; mail handler on contact-link activation.
- A separately configured static host determines public availability and server logs.
- Google Play's User Data and Data safety requirements inform publication; the README
  links the official guidance reviewed for this version.

## Invariants and gotchas

- Keep the English language attribute and one main heading per page, and the policy's
  section label references. Both pages share a 42rem column (the homepage's lede keeps a
  34rem measure) with no layout breakpoints; the homepage's rhythm is deliberately compact
  (the hero, actions and fact panel sit close on a 4px grid) while the policy keeps its airy
  1.85 line-height for reading; both use fluid narrow-screen spacing, long-word wrapping
  (fact values break anywhere) and visible link focus; the policy has print adjustments.
- Keep `dist/` in Git: it contains maintained source files. The one generated file is
  `fonts/tuxport-mono.woff2`, rebuilt from `android/app/src/main/assets/fonts/JetBrainsMono.ttf`
  with the README's pyftsubset command whenever the pages' glyphs change; keep
  `fonts/OFL.txt` beside it and the `@font-face` family name distinct from "JetBrains Mono"
  (the licence's reserved name).
- The public contact link is the project's GitHub issues URL and no email address
  appears on either page, so Cloudflare's default email obfuscation has nothing to
  rewrite; if an email link is ever added, wrap it in `email_off` comments to keep
  Cloudflare from injecting a decoding script.
- Use site-relative links for internal navigation: the Pages project site serves the
  pages under `/tuxport/`, so the brand links use `./` rather than `/`, which would
  escape to the user-site root.
- Link colors sit under the hover rule on purpose: the base anchor floor is `:where(a)`
  (author rules beat the UA link blue at any specificity) and the local muted/faint link
  colors use `:where()` wrappers that win the floor by source order, so `a:hover` wins on
  every link; a bare `.selector a { color: ... }` rule placed after `a:hover` silently
  kills the accent hover there.
- Review `dist/favicon.svg` after Android launcher changes and update it directly as
  needed; check the fixed crop and appearance at small sizes when geometry changes.
- Review dependency-added permissions in the merged release manifest, including
  biometric permissions. Do not infer the complete list from the source manifest.
- Local diagnostic capture is automatic; external diagnostic sharing is user-directed.
  Local terminal restoration data is separate from diagnostic exports.
- Normal service shutdown clears saved terminal state unless restoration from an earlier
  killed run has not succeeded; the policy preserves this retention exception.
- Built-in mirror probes and image downloads use HTTPS, but the current default Debian
  package sources use HTTP. Do not promise encryption for all guest traffic.
- Support retention is purpose-based policy wording, not a code-enforced timer:
  resolve the request and related follow-up, then delete unless legally required.
- A policy page does not establish public hosting, Play Console declarations or
  Google Play approval. Recheck behavior and dates against the final release.

## Confirmed bugs / technical debt

None currently recorded.

## Open questions

- What request logging and retention apply to the Cloudflare-hosted site?
- What are the mirror operators' retention and IP-address processing practices for the
  release's Data safety declarations?

## To verify

- Production HTTP access without sign-in was checked from the deployment environment;
  accessibility from other regions, the Play Console policy URL and final Data safety
  declarations have not been verified.
- The existing merged release manifest was inspected, not rebuilt. Verify the final
  release artifact and its SDK behavior against the policy before submission.
- HTML structure, permission coverage and local HTTP delivery passed checks earlier;
  permission coverage was not rechecked against the merged manifest for this rebuild.
  The rebuilt pages passed tag-balance, DOM-structure, no-script/no-remote-asset,
  long-word-wrap and no-overflow checks in headless Chromium at 320–1280px, the
  policy's print emulation rendered white with the site header hidden, and Tab
  traversal revealed the skip link and drew the accent focus outline on every
  tabbable link of both pages. Visual appearance at those widths, the bundled
  wordmark subset's rendering in browsers other than Chromium (it loads and
  parses there; machines without JetBrainsMono Nerd Font fetch the subset,
  machines with it use their own copy), and other browsers' favicon rendering
  (last inspected for the earlier transparent mark, not the current
  white-on-tile prompt) remain unverified.
