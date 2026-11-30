package io.github.sajadxdp0.tuxport

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.view.menu.MenuBuilder
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.DynamicColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** A private, tabbed WebView browser for terminal links and guest browser requests. */
class BrowserActivity : AppCompatActivity() {
    private class Tab(val id: Long) {
        lateinit var web: WebView
        var title = ""
        var url = BrowserStartPage.URL
        var desktop = false
        var loading = false
        var rendererGone = false
    }

    private val tabs = mutableListOf<Tab>()
    private var current = 0
    private var nextTabId = 1L
    private var sheet: BottomSheetDialog? = null
    private var errorUrl = BrowserStartPage.URL
    private var defaultUserAgent: String? = null
    private var pendingPermission: PermissionRequest? = null
    private var pendingGeolocation: GeolocationPermissions.Callback? = null
    private var pendingGeolocationOrigin = ""
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private lateinit var root: View
    private lateinit var container: FrameLayout
    private lateinit var address: EditText
    private lateinit var reload: ImageButton
    private lateinit var progress: View
    private lateinit var findBar: View
    private lateinit var findText: EditText
    private lateinit var findCount: TextView
    private lateinit var error: View
    private lateinit var errorMessage: TextView
    private lateinit var back: ImageButton
    private lateinit var forward: ImageButton
    private lateinit var tabCount: TextView
    private lateinit var tabButton: View

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val request = pendingPermission
        pendingPermission = null
        if (request != null && !Privacy.locked(this) && grants.values.all { it }) request.grant(request.resources)
        else request?.deny()
    }

    private val geolocationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val callback = pendingGeolocation
        val origin = pendingGeolocationOrigin
        pendingGeolocation = null
        pendingGeolocationOrigin = ""
        callback?.invoke(origin, granted && !Privacy.locked(this), false)
    }

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileCallback
        fileCallback = null
        if (callback == null || Privacy.locked(this) || result.resultCode != RESULT_OK) {
            callback?.onReceiveValue(null)
            return@registerForActivityResult
        }
        val data = result.data
        val clip = data?.clipData
        val uris = when {
            clip != null -> List(clip.itemCount) { clip.getItemAt(it).uri }.toTypedArray()
            data?.data != null -> arrayOf(data.data!!)
            else -> null
        }
        callback.onReceiveValue(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.browser_activity)
        bindViews()
        applyInsets()
        bindControls()
        if (savedInstanceState?.containsKey(STATE_TABS) == true) restoreTabs(savedInstanceState) else openInitial(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!navigateBack()) finish()
            }
        })
    }

    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = intent.getStringExtra(EXTRA_URL)
        if (url != null && BrowserBridge.isWebUrl(url)) openNewTab(url) else openInitial(intent)
    }

    private fun bindViews() {
        root = findViewById(R.id.browser_root)
        container = findViewById(R.id.browser_web_container)
        address = findViewById(R.id.browser_address)
        reload = findViewById(R.id.browser_reload)
        progress = findViewById(R.id.browser_progress)
        findBar = findViewById(R.id.browser_find)
        findText = findViewById(R.id.browser_find_text)
        findCount = findViewById(R.id.browser_find_count)
        error = findViewById(R.id.browser_error)
        errorMessage = findViewById(R.id.browser_error_message)
        back = findViewById(R.id.browser_back)
        forward = findViewById(R.id.browser_forward)
        tabCount = findViewById(R.id.browser_tab_count)
        tabButton = findViewById(R.id.browser_tabs_button)
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    private fun bindControls() {
        address.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false
            navigate(address.text.toString())
            true
        }
        address.setOnFocusChangeListener { view, focused -> if (focused) (view as EditText).selectAll() }
        tap(reload) { if (currentTab()?.loading == true) currentTab()?.web?.stopLoading() else currentTab()?.web?.reload() }
        tap(back) { navigateBack(webOnly = true) }
        tap(forward) { currentTab()?.web?.takeIf { it.canGoForward() }?.goForward() }
        tap(findViewById(R.id.browser_home)) { currentTab()?.let(::loadStartPage) }
        tap(tabButton) { showTabs() }
        tap(findViewById(R.id.browser_more)) { view -> showMenu(view) }
        tap(findViewById(R.id.browser_find_previous)) { currentTab()?.web?.findNext(false) }
        tap(findViewById(R.id.browser_find_next)) { currentTab()?.web?.findNext(true) }
        tap(findViewById(R.id.browser_find_close)) { closeFind() }
        tap(findViewById(R.id.browser_error_retry)) { retry() }
        tap(findViewById(R.id.browser_error_external)) { openExternal(errorUrl) }
        findText.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty()
            if (query.isEmpty()) {
                currentTab()?.web?.clearMatches()
                findCount.text = ""
            } else {
                currentTab()?.web?.findAllAsync(query)
            }
        }
        findText.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            currentTab()?.web?.findNext(true)
            true
        }
    }

    private fun openInitial(intent: Intent) {
        val url = intent.getStringExtra(EXTRA_URL)
        if (url != null && BrowserBridge.isWebUrl(url)) openNewTab(url) else openNewTab()
    }

    private fun restoreTabs(state: Bundle) {
        val restored = if (Build.VERSION.SDK_INT >= 33) {
            state.getParcelableArrayList(STATE_TABS, Bundle::class.java)
        } else {
            @Suppress("DEPRECATION") state.getParcelableArrayList(STATE_TABS)
        }.orEmpty()
        restored.forEach { saved ->
            val tab = Tab(saved.getLong(STATE_ID, nextTabId++))
            nextTabId = maxOf(nextTabId, tab.id + 1)
            tab.title = saved.getString(STATE_TITLE).orEmpty()
            tab.url = saved.getString(STATE_URL, BrowserStartPage.URL)
            tab.desktop = saved.getBoolean(STATE_DESKTOP)
            tab.web = createWebView(tab)
            if (tab.url == BrowserStartPage.URL) loadStartPage(tab) else tab.web.loadUrl(tab.url)
            tabs += tab
        }
        current = state.getInt(STATE_CURRENT, 0).coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        if (tabs.isEmpty()) openNewTab() else attachCurrent()
    }

    private fun openNewTab(url: String = BrowserStartPage.URL, load: Boolean = true) {
        if (tabs.size >= MAX_TABS) {
            toast(R.string.browser_tab_limit)
            return
        }
        val tab = Tab(nextTabId++)
        tab.url = url
        tab.web = createWebView(tab)
        tabs += tab
        current = tabs.lastIndex
        attachCurrent()
        if (load) {
            if (url == BrowserStartPage.URL) loadStartPage(tab) else tab.web.loadUrl(url)
        }
        sheet?.dismiss()
    }

    @Suppress("DEPRECATION")
    private fun createWebView(tab: Tab): WebView {
        val defaultAgent = defaultUserAgent ?: WebSettings.getDefaultUserAgent(this).also { defaultUserAgent = it }
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
            isFocusable = true
            isFocusableInTouchMode = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, thirdPartyCookies())
            settings.apply {
                // Browser content is untrusted; no JavaScript bridge is installed and file access is disabled below.
                @SuppressLint("SetJavaScriptEnabled")
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                allowFileAccessFromFileURLs = false
                allowUniversalAccessFromFileURLs = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = false
                mediaPlaybackRequiresUserGesture = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                userAgentString = if (tab.desktop) defaultAgent.replace("Mobile", "") else defaultAgent
                if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                    WebSettingsCompat.setSafeBrowsingEnabled(this, true)
                }
            }
            setFindListener { activeMatch, _, _ ->
                if (tab === currentTab()) findCount.text = if (activeMatch >= 0) (activeMatch + 1).toString() else "0"
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (request.isForMainFrame) {
                        return when {
                            scheme == "http" || scheme == "https" -> false
                            scheme in EXTERNAL_SCHEMES -> {
                                launchExternal(uri)
                                true
                            }
                            else -> {
                                toast(R.string.browser_unsupported_link)
                                true
                            }
                        }
                    }
                    return scheme != "http" && scheme != "https"
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    if (request.url.toString() == BrowserStartPage.URL) {
                        WebResourceResponse("text/html", "UTF-8", BrowserStartPage.html(this@BrowserActivity).byteInputStream())
                    } else null

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    tab.url = url
                    tab.loading = true
                    if (tab === currentTab()) {
                        error.visibility = View.GONE
                        container.visibility = View.VISIBLE
                        updateChrome()
                    }
                }

                override fun onPageFinished(view: WebView, url: String) {
                    tab.url = url
                    tab.title = view.title.orEmpty()
                    tab.loading = false
                    updateChrome()
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                    tab.url = url
                    updateChrome()
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame && tab === currentTab()) showError(tab.url, R.string.browser_error_message)
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (request.isForMainFrame && response.statusCode >= 400 && tab === currentTab()) {
                        showError(tab.url, R.string.browser_error_message)
                    }
                }

                override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: SslError) {
                    handler.cancel()
                    if (tab === currentTab()) showError(tab.url, R.string.browser_ssl_error)
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    container.removeView(view)
                    view.destroy()
                    tab.rendererGone = true
                    tab.loading = false
                    if (tab === currentTab()) showError(tab.url, R.string.browser_renderer_error)
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    tab.loading = newProgress < 100
                    if (tab === currentTab()) {
                        this@BrowserActivity.progress.visibility = if (tab.loading) View.VISIBLE else View.GONE
                        this@BrowserActivity.reload.setImageResource(if (tab.loading) R.drawable.ic_stop else R.drawable.ic_refresh)
                        this@BrowserActivity.reload.contentDescription = getString(if (tab.loading) R.string.browser_stop else R.string.browser_reload)
                    }
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    tab.title = title.orEmpty()
                    sheet?.let(::updateSheet)
                }

                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    fileCallback?.onReceiveValue(null)
                    if (Privacy.locked(this@BrowserActivity)) {
                        callback.onReceiveValue(null)
                        return true
                    }
                    fileCallback = callback
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = params.acceptTypes.firstOrNull() ?: "*/*"
                        if (params.acceptTypes.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, params.acceptTypes)
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                    }
                    return try {
                        fileChooser.launch(intent)
                        true
                    } catch (_: ActivityNotFoundException) {
                        fileCallback = null
                        callback.onReceiveValue(null)
                        false
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    pendingPermission?.deny()
                    val required = request.resources.mapNotNull(::permissionFor).distinct().toTypedArray()
                    if (required.isEmpty() || Privacy.locked(this@BrowserActivity)) {
                        request.deny()
                        return
                    }
                    MaterialAlertDialogBuilder(this@BrowserActivity)
                        .setTitle(R.string.browser_permission_title)
                        .setMessage(getString(R.string.browser_permission_message, request.origin.toString()))
                        .setPositiveButton(R.string.allow) { _, _ ->
                            if (Privacy.locked(this@BrowserActivity)) request.deny() else {
                                pendingPermission = request
                                permissionLauncher.launch(required)
                            }
                        }
                        .setNegativeButton(R.string.deny) { _, _ -> request.deny() }
                        .showPrivate()
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest) {
                    if (pendingPermission === request) pendingPermission = null
                    request.deny()
                }

                override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                    onGeolocation(origin, callback)
                }

                override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                    if (!isUserGesture || tabs.size >= MAX_TABS) return false
                    openNewTab("about:blank", load = false)
                    val result = android.os.Message.obtain()
                    val transport = result.obj as WebView.WebViewTransport
                    currentTab()?.web?.let(transport::setWebView)
                    result.sendToTarget()
                    return true
                }

                override fun onCloseWindow(window: WebView) {
                    val index = tabs.indexOfFirst { it.web === window }
                    if (index >= 0 && tabs.size > 1) closeTab(index)
                }
            }
            setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                download(url, userAgent, contentDisposition, mimeType)
            })
        }
    }

    private fun attachCurrent() {
        container.removeAllViews()
        val tab = currentTab() ?: return
        if (tab.rendererGone) recreateWebView(tab)
        if (tab.web.parent !== container) container.addView(tab.web)
        tab.web.onResume()
        error.visibility = View.GONE
        container.visibility = View.VISIBLE
        closeFind()
        updateChrome(forceAddress = true)
    }

    private fun recreateWebView(tab: Tab) {
        tab.web = createWebView(tab)
        tab.rendererGone = false
        if (tab.url == BrowserStartPage.URL) loadStartPage(tab) else tab.web.loadUrl(tab.url)
    }

    private fun currentTab(): Tab? = tabs.getOrNull(current)

    private fun updateChrome(forceAddress: Boolean = false) {
        val tab = currentTab() ?: return
        if (forceAddress || !address.hasFocus()) address.setText(if (tab.url == BrowserStartPage.URL || tab.url == "about:blank") "" else tab.url)
        val secure = tab.url.startsWith("https://") && tab.url != BrowserStartPage.URL
        val icon = when {
            tab.url == BrowserStartPage.URL -> R.drawable.ic_tuxport_prompt
            secure -> R.drawable.ic_lock
            tab.url.startsWith("http://") -> R.drawable.ic_info
            else -> R.drawable.ic_search
        }
        address.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        address.stateDescription = getString(
            when {
                tab.url == BrowserStartPage.URL -> R.string.browser_start_page
                secure -> R.string.browser_secure_connection
                tab.url.startsWith("http://") -> R.string.browser_insecure_connection
                else -> R.string.browser_address_hint
            },
        )
        back.isEnabled = tab.web.canGoBack()
        forward.isEnabled = tab.web.canGoForward()
        back.alpha = if (back.isEnabled) 1f else 0.38f
        forward.alpha = if (forward.isEnabled) 1f else 0.38f
        progress.visibility = if (tab.loading) View.VISIBLE else View.GONE
        reload.setImageResource(if (tab.loading) R.drawable.ic_stop else R.drawable.ic_refresh)
        reload.contentDescription = getString(if (tab.loading) R.string.browser_stop else R.string.browser_reload)
        tabCount.text = if (tabs.size <= 99) tabs.size.toString() else "99+"
        tabButton.contentDescription = resources.getQuantityString(R.plurals.browser_tabs_count, tabs.size, tabs.size)
    }

    private fun navigate(input: String) {
        val tab = currentTab() ?: return
        val url = BrowserInput.resolve(input) ?: run {
            toast(R.string.browser_invalid_address)
            return
        }
        closeFind()
        address.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
        error.visibility = View.GONE
        container.visibility = View.VISIBLE
        tab.web.loadUrl(url)
    }

    private fun navigateBack(webOnly: Boolean = false): Boolean {
        if (findBar.isVisible) {
            closeFind()
            return true
        }
        sheet?.takeIf { it.isShowing }?.let {
            it.dismiss()
            return true
        }
        val web = currentTab()?.web
        if (web?.canGoBack() == true) {
            web.goBack()
            return true
        }
        if (!webOnly && tabs.size > 1) {
            closeTab(current)
            return true
        }
        return false
    }

    private fun loadStartPage(tab: Tab) {
        closeFind()
        tab.url = BrowserStartPage.URL
        tab.title = getString(R.string.app_name)
        tab.web.loadDataWithBaseURL(BrowserStartPage.URL, BrowserStartPage.html(this), "text/html", "UTF-8", null)
        updateChrome()
    }

    private fun showError(url: String, message: Int) {
        errorUrl = url
        errorMessage.setText(message)
        container.visibility = View.GONE
        error.visibility = View.VISIBLE
        progress.visibility = View.GONE
        currentTab()?.loading = false
    }

    private fun retry() {
        val tab = currentTab() ?: return
        error.visibility = View.GONE
        container.visibility = View.VISIBLE
        if (tab.rendererGone) {
            recreateWebView(tab)
            return
        }
        if (errorUrl == BrowserStartPage.URL) loadStartPage(tab) else tab.web.reload()
    }

    @SuppressLint("RestrictedApi") // AppCompat PopupMenu exposes no public icon-visibility switch.
    private fun showMenu(anchor: View) {
        val tab = currentTab() ?: return
        val menu = PopupMenu(this, anchor, Gravity.END, 0, R.style.Widget_Tuxport_MorePopup)
        val items = menu.menu as MenuBuilder
        items.setOptionalIconsVisible(true)
        fun icon(id: Int) = ContextCompat.getDrawable(this, id)?.apply {
            setTint(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
        }
        items.add(0, ID_NEW_TAB, 0, R.string.browser_new_tab).icon = icon(R.drawable.ic_add)
        items.add(0, ID_SHARE, 1, R.string.browser_share).icon = icon(R.drawable.ic_share)
        items.add(0, ID_FIND, 2, R.string.browser_find).icon = icon(R.drawable.ic_find)
        items.add(0, ID_DESKTOP, 3, if (tab.desktop) R.string.browser_mobile_site else R.string.browser_desktop_site)
            .icon = icon(R.drawable.ic_desktop)
        items.add(0, ID_DOWNLOADS, 4, R.string.browser_downloads).icon = icon(R.drawable.ic_download)
        items.add(0, ID_EXTERNAL, 5, R.string.browser_open_external).apply {
            icon = icon(R.drawable.ic_open_in_new)
            isEnabled = tab.url != BrowserStartPage.URL && BrowserBridge.isWebUrl(tab.url)
        }
        items.add(0, ID_COOKIES, 6, R.string.browser_third_party_cookies).apply {
            isCheckable = true
            isChecked = thirdPartyCookies()
        }
        items.add(0, ID_CLOSE_TAB, 7, R.string.browser_close_tab).icon = icon(R.drawable.ic_close)
        menu.setOnMenuItemClickListener { item ->
            anchor.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!Privacy.locked(this)) {
                when (item.itemId) {
                    ID_NEW_TAB -> openNewTab()
                    ID_SHARE -> share(tab)
                    ID_FIND -> showFind()
                    ID_DESKTOP -> {
                        tab.desktop = !tab.desktop
                        tab.web.settings.userAgentString = if (tab.desktop) defaultUserAgent?.replace("Mobile", "") else defaultUserAgent
                        tab.web.reload()
                    }
                    ID_DOWNLOADS -> showDownloads()
                    ID_EXTERNAL -> openExternal(tab.url)
                    ID_COOKIES -> {
                        getPreferences(MODE_PRIVATE).edit { putBoolean(PREF_THIRD_PARTY_COOKIES, !thirdPartyCookies()) }
                        tabs.forEach { CookieManager.getInstance().setAcceptThirdPartyCookies(it.web, thirdPartyCookies()) }
                    }
                    ID_CLOSE_TAB -> closeTab(current)
                }
            }
            true
        }
        menu.show()
    }

    private fun share(tab: Tab) {
        if (Privacy.locked(this)) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, tab.title.ifEmpty { BrowserInput.host(tab.url) })
            putExtra(Intent.EXTRA_TEXT, tab.url)
        }
        startActivity(Intent.createChooser(send, getString(R.string.browser_share)))
    }

    private fun showFind() {
        findBar.visibility = View.VISIBLE
        findText.requestFocus()
        findText.selectAll()
        findText.post { getSystemService(InputMethodManager::class.java).showSoftInput(findText, 0) }
        if (findText.text.isNotEmpty()) currentTab()?.web?.findAllAsync(findText.text.toString())
    }

    private fun closeFind() {
        if (findBar.visibility != View.VISIBLE) return
        currentTab()?.web?.clearMatches()
        findText.setText("")
        findCount.text = ""
        findBar.visibility = View.GONE
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(findText.windowToken, 0)
    }

    private fun showDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (_: ActivityNotFoundException) {
            toast(R.string.link_no_app)
        }
    }

    private fun download(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        if (Privacy.locked(this)) return
        if (!BrowserBridge.isWebUrl(url)) {
            toast(R.string.browser_download_unsupported)
            return
        }
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(url.toUri()).apply {
                setTitle(name)
                setDescription(BrowserInput.host(url))
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
            }
            getSystemService(DownloadManager::class.java).enqueue(request)
            toast(R.string.browser_download_started)
        } catch (_: IllegalArgumentException) {
            toast(R.string.browser_download_failed)
        } catch (_: SecurityException) {
            toast(R.string.browser_download_failed)
        }
    }

    private fun showTabs() {
        val dialog = BottomSheetDialog(this)
        val content = layoutInflater.inflate(R.layout.browser_tabs, root as ViewGroup, false)
        dialog.setContentView(content)
        dialog.behavior.skipCollapsed = true
        Privacy.protect(dialog)
        val list = content.findViewById<RecyclerView>(R.id.browser_tab_list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = TabsAdapter()
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(recyclerView: RecyclerView, view: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false
            override fun onSwiped(view: RecyclerView.ViewHolder, direction: Int) = closeTab(view.bindingAdapterPosition)
        }).attachToRecyclerView(list)
        content.findViewById<View>(R.id.browser_new_tab).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!Privacy.locked(this)) openNewTab()
        }
        sheet = dialog
        updateSheet(dialog)
        dialog.setOnDismissListener { if (sheet === dialog) sheet = null }
        dialog.show()
    }

    @SuppressLint("NotifyDataSetChanged") // At most 20 tabs; selection/title changes must update every visible row.
    private fun updateSheet(dialog: BottomSheetDialog) {
        val list = dialog.findViewById<RecyclerView>(R.id.browser_tab_list)
        list?.adapter?.notifyDataSetChanged()
        if (current >= 0) (list?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(current, 0)
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        if (tabs.size == 1) {
            finish()
            return
        }
        val tab = tabs.removeAt(index)
        if (!tab.rendererGone) tab.web.destroy()
        if (index < current) current-- else if (index == current) current = current.coerceAtMost(tabs.lastIndex)
        attachCurrent()
        sheet?.let(::updateSheet)
    }

    private inner class TabsAdapter : RecyclerView.Adapter<TabsAdapter.Holder>() {
        init { setHasStableIds(true) }

        inner class Holder(view: android.view.View) : RecyclerView.ViewHolder(view) {
            val number: TextView = view.findViewById(R.id.browser_tab_number)
            val title: TextView = view.findViewById(R.id.browser_tab_title)
            val host: TextView = view.findViewById(R.id.browser_tab_host)
            val close: View = view.findViewById(R.id.browser_tab_close)
        }

        override fun getItemCount() = tabs.size
        override fun getItemId(position: Int) = tabs[position].id
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(layoutInflater.inflate(R.layout.browser_tab_item, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val tab = tabs[position]
            val selected = position == current
            val title = tab.title.ifEmpty {
                if (tab.url == BrowserStartPage.URL) getString(R.string.app_name) else BrowserInput.host(tab.url)
            }
            val host = if (tab.url == BrowserStartPage.URL) getString(R.string.browser_start_page) else BrowserInput.host(tab.url)
            holder.number.text = "%d".format(java.util.Locale.getDefault(), position + 1)
            holder.title.text = title
            holder.host.text = host
            holder.itemView.isSelected = selected
            holder.itemView.stateDescription = if (selected) getString(R.string.tab_current) else null
            holder.itemView.contentDescription = getString(R.string.browser_tab_description, title, host)
            holder.itemView.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                val index = holder.bindingAdapterPosition
                if (index in tabs.indices) {
                    current = index
                    attachCurrent()
                    sheet?.dismiss()
                }
            }
            holder.close.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                closeTab(holder.bindingAdapterPosition)
            }
            holder.close.contentDescription = getString(R.string.browser_close_tab_description, title)
        }
    }

    private fun openExternal(url: String) {
        val uri = url.toUri()
        if (uri.scheme == "http" || uri.scheme == "https") launchExternal(uri)
    }

    private fun launchExternal(uri: Uri) {
        if (Privacy.locked(this)) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            toast(R.string.link_no_app)
        }
    }

    private fun permissionFor(resource: String): String? = when (resource) {
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
        else -> null
    }

    private fun onGeolocation(origin: String, callback: GeolocationPermissions.Callback) {
        pendingGeolocation?.invoke(pendingGeolocationOrigin, false, false)
        if (Privacy.locked(this)) {
            callback.invoke(origin, false, false)
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.browser_permission_title)
            .setMessage(getString(R.string.browser_permission_message, origin))
            .setPositiveButton(R.string.allow) { _, _ ->
                if (Privacy.locked(this)) {
                    callback.invoke(origin, false, false)
                } else {
                    pendingGeolocation = callback
                    pendingGeolocationOrigin = origin
                    geolocationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                }
            }
            .setNegativeButton(R.string.deny) { _, _ -> callback.invoke(origin, false, false) }
            .showPrivate()
    }

    private fun thirdPartyCookies() = getPreferences(MODE_PRIVATE).getBoolean(PREF_THIRD_PARTY_COOKIES, false)

    private fun tap(view: View, action: (View) -> Unit) {
        view.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!Privacy.locked(this)) action(it)
        }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onStart() {
        super.onStart()
        currentTab()?.web?.onResume()
    }

    override fun onStop() {
        tabs.forEach { it.web.onPause() }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val saved = tabs.map { tab ->
            Bundle().apply {
                putLong(STATE_ID, tab.id)
                putString(STATE_TITLE, tab.title)
                putString(STATE_URL, tab.url)
                putBoolean(STATE_DESKTOP, tab.desktop)
            }
        }
        outState.putParcelableArrayList(STATE_TABS, ArrayList(saved))
        outState.putInt(STATE_CURRENT, current)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        pendingPermission?.deny()
        pendingPermission = null
        pendingGeolocation?.invoke(pendingGeolocationOrigin, false, false)
        pendingGeolocation = null
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        sheet?.dismiss()
        tabs.forEach { if (!it.rendererGone) it.web.destroy() }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "url"
        private const val STATE_TABS = "browser.tabs"
        private const val STATE_CURRENT = "browser.current"
        private const val STATE_ID = "id"
        private const val STATE_TITLE = "title"
        private const val STATE_URL = "url"
        private const val STATE_DESKTOP = "desktop"
        private const val PREF_THIRD_PARTY_COOKIES = "browser.third_party_cookies"
        private const val MAX_TABS = 20
        private const val ID_NEW_TAB = 1
        private const val ID_SHARE = 2
        private const val ID_FIND = 3
        private const val ID_DESKTOP = 4
        private const val ID_DOWNLOADS = 5
        private const val ID_EXTERNAL = 6
        private const val ID_COOKIES = 7
        private const val ID_CLOSE_TAB = 8
        private val EXTERNAL_SCHEMES = setOf("mailto", "tel", "sms", "geo", "market")

        fun intent(context: android.content.Context, url: String) = Intent(context, BrowserActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = url.toUri()
            addCategory(Intent.CATEGORY_BROWSABLE)
            putExtra(EXTRA_URL, url)
        }
    }
}
