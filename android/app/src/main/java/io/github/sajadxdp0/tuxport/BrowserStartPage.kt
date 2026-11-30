package io.github.sajadxdp0.tuxport

import android.content.Context
import androidx.core.text.htmlEncode

/** The offline new-tab page, kept local and localized like the rest of the app. */
internal object BrowserStartPage {
    const val URL = "https://tuxport.local/start"

    fun html(context: Context): String {
        fun text(id: Int) = context.getString(id).htmlEncode()
        return """
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1">
  <meta name="color-scheme" content="dark light">
  <title>${text(R.string.app_name)}</title>
  <style>
    :root { color-scheme: dark; --bg:#0d1117; --surface:#161b22; --text:#e6edf3; --muted:#8b949e; --line:#30363d; --cyan:#00e5ff; }
    @media (prefers-color-scheme: light) { :root { color-scheme: light; --bg:#f6f8fa; --surface:#fff; --text:#24292f; --muted:#57606a; --line:#d0d7de; --cyan:#007f8f; } }
    * { box-sizing:border-box; }
    body { margin:0; min-height:100vh; display:grid; place-items:center; background:var(--bg); color:var(--text); font:16px/1.5 system-ui,sans-serif; padding:32px 20px; }
    main { width:min(100%,560px); }
    .mark { width:72px; height:72px; display:block; margin-bottom:24px; }
    h1 { font-size:30px; letter-spacing:-.03em; margin:0 0 6px; }
    p { color:var(--muted); margin:0 0 26px; }
    form { display:flex; gap:8px; padding:8px; border:1px solid var(--line); border-radius:18px; background:var(--surface); box-shadow:0 12px 40px #0002; }
    input { min-width:0; flex:1; border:0; outline:0; background:transparent; color:var(--text); font:inherit; padding:10px 12px; }
    button { border:0; border-radius:12px; padding:10px 16px; background:var(--cyan); color:#061014; font:600 15px system-ui,sans-serif; }
    .links { display:flex; flex-wrap:wrap; gap:10px; margin-top:22px; }
    .links a { color:var(--text); text-decoration:none; border:1px solid var(--line); border-radius:12px; padding:10px 14px; background:var(--surface); }
    .links a:focus-visible, button:focus-visible, input:focus-visible { outline:3px solid var(--cyan); outline-offset:3px; }
    footer { margin-top:30px; color:var(--muted); font-size:13px; }
  </style>
</head>
<body>
<main>
  <svg class="mark" viewBox="0 0 72 72" role="img" aria-label="${text(R.string.app_name)}">
    <rect x="1" y="1" width="70" height="70" rx="16" fill="#0d1117" stroke="#30363d"/>
    <path d="M18 23 L36 36 L18 49" fill="none" stroke="#fff" stroke-width="8" stroke-linecap="butt" stroke-linejoin="miter"/>
    <path d="M42 41 H58 V50 H42 Z" fill="#fff"/>
  </svg>
  <h1>${text(R.string.app_name)}</h1>
  <p>${text(R.string.browser_start_tagline)}</p>
  <form action="https://duckduckgo.com/" method="get" role="search">
    <input name="q" type="search" placeholder="${text(R.string.browser_start_search)}" aria-label="${text(R.string.browser_start_search)}" autocomplete="off">
    <button type="submit">${text(R.string.browser_start_search_action)}</button>
  </form>
  <nav class="links" aria-label="${text(R.string.browser_quick_links)}">
    <a href="https://github.com/sajadxdp0/tuxport">${text(R.string.browser_start_github)}</a>
    <a href="https://wiki.alpinelinux.org/">${text(R.string.browser_start_alpine)}</a>
    <a href="https://duckduckgo.com/">${text(R.string.browser_start_duckduckgo)}</a>
  </nav>
  <footer>${text(R.string.browser_start_footer)}</footer>
</main>
</body>
</html>
        """.trimIndent()
    }
}
