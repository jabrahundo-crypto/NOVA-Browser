package com.novabrowser.android

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.SafeBrowsingResponse
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URL

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("nova_browser", Context.MODE_PRIVATE) }
    private val tabs = mutableListOf<BrowserTab>()
    private var currentIndex = -1
    private lateinit var root: LinearLayout
    private lateinit var contentFrame: FrameLayout
    private lateinit var addressField: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var tabCount: TextView
    private lateinit var homeView: View
    private var fullScreenView: View? = null
    private var fullScreenCallback: WebChromeClient.CustomViewCallback? = null
    private var videoActionButton: TextView? = null
    private var detectedVideo: DetectedVideo? = null

    private data class DetectedVideo(
        val url: String,
        val title: String,
        val mimeType: String,
        val referer: String,
        val headers: Map<String, String>
    )

    private val videoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openPlayer(uri.toString(), "Local video")
    }

    private inner class VideoBridge(private val sourceWebView: WebView) {
        @JavascriptInterface
        fun onVideoFound(url: String?, title: String?, mimeType: String?) {
            val candidate = url?.trim().orEmpty()
            val mime = mimeType?.trim().orEmpty()
            if (!isExternalVideoUrl(candidate, mime)) return
            runOnUiThread {
                if (isFinishing || currentTab()?.webView !== sourceWebView) return@runOnUiThread
                val pageUrl = sourceWebView.url.orEmpty()
                val headers = buildVideoHeaders(
                    candidate,
                    pageUrl,
                    sourceWebView.settings.userAgentString.orEmpty(),
                    emptyMap()
                )
                showVideoAction(
                    DetectedVideo(
                        candidate,
                        title?.takeIf { it.isNotBlank() } ?: "Video",
                        mime,
                        pageUrl,
                        headers
                    )
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 14, 19)
        window.navigationBarColor = Color.rgb(11, 14, 19)
        buildUi()
        newTab(false)
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color("#0B0E13"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        val logo = TextView(this).apply {
            text = "N"
            textSize = 20f
            setTextColor(color("#0B0E13"))
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = rounded("#65E6C2", 14)
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)))
        val brand = TextView(this).apply {
            text = "NOVA"
            textSize = 17f
            letterSpacing = 0.14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color("#F3F5F8"))
            setPadding(dp(10), 0, 0, 0)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        val shield = TextView(this).apply {
            text = "◈  SHIELDS"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color("#65E6C2"))
            background = rounded("#163D36", 18)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setOnClickListener { showSettings() }
        }
        header.addView(shield)
        root.addView(header)

        val addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), dp(10))
        }
        addressField = EditText(this).apply {
            isSingleLine = true
            textSize = 14f
            setTextColor(color("#F3F5F8"))
            setHintTextColor(color("#8993A4"))
            hint = "Search or enter website"
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            background = rounded("#1A202B", 16)
            setPadding(dp(15), dp(11), dp(12), dp(11))
            setSelectAllOnFocus(false)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    loadAddress(text?.toString().orEmpty())
                    true
                } else false
            }
        }
        addressRow.addView(addressField, LinearLayout.LayoutParams(0, dp(48), 1f))
        val go = TextView(this).apply {
            text = "↵"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(color("#0B0E13"))
            background = rounded("#65E6C2", 14)
            setOnClickListener { loadAddress(addressField.text?.toString().orEmpty()) }
        }
        val goParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) }
        addressRow.addView(go, goParams)
        root.addView(addressRow)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(color("#65E6C2"))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(color("#151A23"))
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(2)))

        contentFrame = FrameLayout(this).apply { setBackgroundColor(color("#0B0E13")) }
        root.addView(contentFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        homeView = createHomeView()

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(8))
            setBackgroundColor(color("#10151D"))
        }
        addBottomButton(bottom, "‹", "Back") { currentTab()?.webView?.let { if (it.canGoBack()) it.goBack() } }
        addBottomButton(bottom, "›", "Forward") { currentTab()?.webView?.let { if (it.canGoForward()) it.goForward() } }
        addBottomButton(bottom, "⌂", "Home") { showHome() }
        tabCount = TextView(this).apply {
            text = "1"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(color("#F3F5F8"))
            background = rounded("#252D39", 12)
            setOnClickListener { showTabs() }
        }
        bottom.addView(tabCount, LinearLayout.LayoutParams(dp(42), dp(38)).apply { marginStart = dp(4); marginEnd = dp(4) })
        addBottomButton(bottom, "☰", "Menu") { showMenu() }
        root.addView(bottom)

        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
    }

    private fun createHomeView(): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(34), dp(22), dp(28))
        }
        val eyebrow = label("YOUR SPACE. YOUR WEB.", 11f, "#65E6C2", true)
        eyebrow.letterSpacing = 0.16f
        box.addView(eyebrow)
        val title = label("A calmer way\nto explore.", 31f, "#F3F5F8", true)
        title.setPadding(0, dp(12), 0, dp(10))
        box.addView(title)
        box.addView(label("Search freely. Keep control of your browsing.", 14f, "#98A2B3", false))

        val searchCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#151A23", 22)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val cardTitle = label("Private by design", 16f, "#F3F5F8", true)
        searchCard.addView(cardTitle)
        val cardDesc = label("NOVA Shields can block common ad and tracker requests on supported pages.", 13f, "#98A2B3", false)
        cardDesc.setPadding(0, dp(7), 0, dp(14))
        searchCard.addView(cardDesc)
        val status = label(if (prefs.getBoolean("shields", true)) "SHIELDS ARE ON  •  BASIC FILTER" else "SHIELDS ARE OFF", 11f, "#65E6C2", true)
        searchCard.addView(status)
        val params = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) }
        box.addView(searchCard, params)

        val quickTitle = label("QUICK ACCESS", 11f, "#98A2B3", true)
        quickTitle.letterSpacing = 0.12f
        quickTitle.setPadding(0, dp(30), 0, dp(12))
        box.addView(quickTitle)
        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addQuickButton(quick, "Google") { loadUrl("https://www.google.com") }
        addQuickButton(quick, "YouTube") { loadUrl("https://m.youtube.com") }
        addQuickButton(quick, "Wikipedia") { loadUrl("https://www.wikipedia.org") }
        box.addView(quick)

        val note = label("Tip: open the menu for bookmarks, history, downloads and video files.", 12f, "#778294", false)
        note.setPadding(0, dp(28), 0, 0)
        box.addView(note)
        scroll.addView(box)
        return scroll
    }

    private fun addQuickButton(parent: LinearLayout, title: String, action: () -> Unit) {
        val button = TextView(this).apply {
            text = title
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(color("#E6EAF0"))
            background = rounded("#1B222D", 14)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            setOnClickListener { action() }
        }
        parent.addView(button, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(7) })
    }

    private fun addBottomButton(parent: LinearLayout, symbol: String, description: String, action: () -> Unit) {
        val button = TextView(this).apply {
            text = symbol
            contentDescription = description
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(color("#D9DEE7"))
            setOnClickListener { action() }
        }
        parent.addView(button, LinearLayout.LayoutParams(0, dp(40), 1f))
    }

    private fun newTab(privateMode: Boolean) {
        val web = WebView(this)
        configureWebView(web, privateMode)
        tabs.add(BrowserTab(web, privateMode))
        currentIndex = tabs.lastIndex
        setCurrentTab()
        updateTabCount()
        if (privateMode) toast("Private tab opened — history is not saved")
    }

    private fun configureWebView(web: WebView, privateMode: Boolean) {
        web.setBackgroundColor(color("#0B0E13"))
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = true
            safeBrowsingEnabled = true
            cacheMode = if (privateMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }
        web.addJavascriptInterface(VideoBridge(web), "NovaVideoBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                val mime = detectMediaMime(url, request.requestHeaders) ?: guessVideoMime(url)
                if (isExternalVideoUrl(url, mime)) {
                    val video = createDetectedVideo(
                        view,
                        url,
                        request.url.lastPathSegment ?: view.title ?: "Video",
                        mime,
                        request.requestHeaders
                    )
                    showVideoOptions(video)
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                // Observe real media network requests (including HLS/DASH manifests). This catches
                // streams whose <video> element only exposes a blob: URL to JavaScript.
                val url = request.url.toString()
                val requestHeaders = HashMap(request.requestHeaders)
                val mediaMime = detectMediaMime(url, requestHeaders)
                if (!request.isForMainFrame &&
                    request.method.equals("GET", ignoreCase = true) &&
                    mediaMime != null
                ) {
                    runOnUiThread {
                        if (!isFinishing && currentTab()?.webView === view) {
                            val pageTitle = view.title?.takeIf { it.isNotBlank() } ?: "Video"
                            val video = createDetectedVideo(
                                view,
                                url,
                                pageTitle,
                                mediaMime,
                                requestHeaders
                            )
                            showVideoAction(video)
                        }
                    }
                }

                if (!prefs.getBoolean("shields", true)) return null
                val host = request.url.host?.lowercase().orEmpty()
                if (host.isNotBlank() && BLOCKED_HOSTS.any { host == it || host.endsWith(".$it") }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                progressBar.visibility = View.VISIBLE
                if (currentTab()?.webView === view) hideVideoAction()
                if (currentTab()?.webView === view) {
                    addressField.setText(url.orEmpty())
                    if (contentFrame.childCount == 0 || contentFrame.getChildAt(0) !== view) {
                        contentFrame.removeAllViews()
                        contentFrame.addView(view, FrameLayout.LayoutParams(-1, -1))
                    }
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progressBar.progress = 0
                progressBar.visibility = View.GONE
                val tab = tabs.firstOrNull { it.webView === view } ?: return
                tab.url = url.orEmpty()
                tab.title = view.title?.takeIf { it.isNotBlank() } ?: tab.url
                if (!tab.isPrivate && tab.url.startsWith("http")) saveHistory(tab.title, tab.url)
                if (currentTab()?.webView === view) {
                    addressField.setText(tab.url)
                    injectVideoDetector(view)
                }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (currentTab()?.webView === view) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                tabs.firstOrNull { it.webView === view }?.title = title ?: "New tab"
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (fullScreenView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                fullScreenView = view
                fullScreenCallback = callback
                root.visibility = View.GONE
                setContentView(view)
                window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
            }

            override fun onHideCustomView() {
                exitWebFullscreen()
            }
        }
        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val filename = android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(Uri.parse(url)).apply {
                    setTitle(filename)
                    setDescription("Downloading with NOVA Browser")
                    setMimeType(mimeType)
                    addRequestHeader("User-Agent", userAgent)
                    CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                }
                val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
                manager.enqueue(request)
                toast("Download started: $filename")
            } catch (e: Exception) {
                toast("Could not start download")
            }
        })
    }

    private fun setCurrentTab() {
        if (tabs.isEmpty()) return
        hideVideoAction()
        currentIndex = currentIndex.coerceIn(0, tabs.lastIndex)
        val tab = tabs[currentIndex]
        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
        contentFrame.removeAllViews()
        if (tab.webView.url.isNullOrBlank() || tab.webView.url == "about:blank") {
            contentFrame.addView(homeView, FrameLayout.LayoutParams(-1, -1))
            addressField.setText("")
        } else {
            contentFrame.addView(tab.webView, FrameLayout.LayoutParams(-1, -1))
            addressField.setText(tab.webView.url)
        }
        updateTabCount()
    }

    private fun currentTab(): BrowserTab? = tabs.getOrNull(currentIndex)

    private fun loadAddress(raw: String) {
        val value = raw.trim()
        if (value.isBlank()) return
        val target = when {
            value.contains(" ") -> "https://www.google.com/search?q=" + Uri.encode(value)
            value.startsWith("https://") || value.startsWith("http://") -> value
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://www.google.com/search?q=" + Uri.encode(value)
        }
        loadUrl(target)
    }

    private fun loadUrl(url: String) {
        val tab = currentTab() ?: return
        hideVideoAction()
        contentFrame.removeAllViews()
        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
        contentFrame.addView(tab.webView, FrameLayout.LayoutParams(-1, -1))
        tab.webView.loadUrl(url)
    }

    private fun showHome() {
        val tab = currentTab() ?: return
        hideVideoAction()
        tab.webView.stopLoading()
        tab.webView.loadUrl("about:blank")
        tab.url = ""
        tab.title = if (tab.isPrivate) "Private tab" else "New tab"
        contentFrame.removeAllViews()
        contentFrame.addView(homeView, FrameLayout.LayoutParams(-1, -1))
        addressField.setText("")
    }

    private fun showMenu() {
        val items = arrayOf(
            "New tab",
            "New private tab",
            "Bookmarks",
            "History",
            "Downloads",
            "Open video file",
            "Add bookmark",
            "Share page",
            "Settings",
            "About NOVA"
        )
        AlertDialog.Builder(this)
            .setTitle("NOVA Menu")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> newTab(false)
                    1 -> newTab(true)
                    2 -> showSavedList("Bookmarks", "bookmarks")
                    3 -> showSavedList("History", "history")
                    4 -> showDownloads()
                    5 -> videoPicker.launch(arrayOf("video/*"))
                    6 -> addBookmark()
                    7 -> sharePage()
                    8 -> showSettings()
                    9 -> showAbout()
                }
            }
            .show()
    }

    private fun showTabs() {
        if (tabs.isEmpty()) return
        val names = tabs.mapIndexed { index, tab ->
            val mode = if (tab.isPrivate) "Private · " else ""
            "${index + 1}. $mode${tab.title.ifBlank { "New tab" }}"
        }.toMutableList().apply { add("+  New tab") }
        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(names.toTypedArray()) { _, which ->
                if (which == tabs.size) newTab(false) else {
                    currentIndex = which
                    setCurrentTab()
                }
            }
            .setNeutralButton("Close current tab") { _, _ -> closeCurrentTab() }
            .show()
    }

    private fun closeCurrentTab() {
        if (tabs.isEmpty()) return
        hideVideoAction()
        val removed = tabs.removeAt(currentIndex)
        if (removed.isPrivate) {
            removed.webView.clearHistory()
            removed.webView.clearCache(true)
            removed.webView.destroy()
        } else removed.webView.destroy()
        if (tabs.isEmpty()) {
            currentIndex = -1
            newTab(false)
        } else {
            currentIndex = (currentIndex - 1).coerceAtLeast(0)
            setCurrentTab()
        }
        updateTabCount()
    }

    private fun addBookmark() {
        val tab = currentTab() ?: return
        val url = tab.webView.url ?: return
        if (!url.startsWith("http")) {
            toast("Open a website first")
            return
        }
        val array = JSONArray(prefs.getString("bookmarks", "[]"))
        val item = JSONObject().put("title", tab.title).put("url", url)
        val exists = (0 until array.length()).any { array.optJSONObject(it)?.optString("url") == url }
        if (!exists) array.put(item)
        prefs.edit().putString("bookmarks", array.toString()).apply()
        toast(if (exists) "Already bookmarked" else "Bookmark saved")
    }

    private fun saveHistory(title: String, url: String) {
        val array = JSONArray(prefs.getString("history", "[]"))
        val next = JSONArray()
        next.put(JSONObject().put("title", title).put("url", url).put("time", System.currentTimeMillis()))
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optString("url") != url && next.length() < 99) next.put(item)
        }
        prefs.edit().putString("history", next.toString()).apply()
    }

    private fun showSavedList(title: String, key: String) {
        val array = JSONArray(prefs.getString(key, "[]"))
        if (array.length() == 0) {
            AlertDialog.Builder(this).setTitle(title).setMessage("Nothing here yet.").setPositiveButton("OK", null).show()
            return
        }
        val labels = Array(array.length()) { i ->
            val item = array.optJSONObject(i)
            (item?.optString("title")?.takeIf { it.isNotBlank() } ?: item?.optString("url") ?: "Saved page")
        }
        AlertDialog.Builder(this).setTitle(title).setItems(labels) { _, which ->
            val url = array.optJSONObject(which)?.optString("url").orEmpty()
            if (url.startsWith("http")) loadUrl(url)
        }.setNeutralButton("Clear") { _, _ ->
            prefs.edit().putString(key, "[]").apply()
            toast("$title cleared")
        }.show()
    }

    private fun showDownloads() {
        val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query())
        val rows = mutableListOf<Pair<String, Long>>()
        cursor?.use {
            val titleCol = it.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val idCol = it.getColumnIndex(DownloadManager.COLUMN_ID)
            while (it.moveToNext()) {
                rows.add((if (titleCol >= 0) it.getString(titleCol) else "Downloaded file") to if (idCol >= 0) it.getLong(idCol) else -1L)
            }
        }
        if (rows.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Downloads").setMessage("No downloads yet. Files are saved in your Downloads folder.").setPositiveButton("OK", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Downloads").setItems(rows.map { it.first }.toTypedArray()) { _, which ->
            val id = rows[which].second
            try {
                val uri = manager.getUriForDownloadedFile(id)
                if (uri != null) {
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, contentResolver.getType(uri) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } else toast("File is not ready yet")
            } catch (_: Exception) { toast("File is not ready yet") }
        }.show()
    }

    private fun showSettings() {
        val enabled = prefs.getBoolean("shields", true)
        val options = arrayOf(
            "Ad & tracker blocking: ${if (enabled) "ON" else "OFF"}",
            "Clear browsing data",
            "Privacy notes"
        )
        AlertDialog.Builder(this).setTitle("Settings").setItems(options) { _, which ->
            when (which) {
                0 -> {
                    prefs.edit().putBoolean("shields", !enabled).apply()
                    toast("Shields ${if (!enabled) "enabled" else "disabled"}")
                    setCurrentTab()
                }
                1 -> AlertDialog.Builder(this)
                    .setTitle("Clear browsing data?")
                    .setMessage("This clears saved history, cookies, cache and website data.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear") { _, _ -> clearBrowsingData() }
                    .show()
                2 -> showPrivacyNotes()
            }
        }.show()
    }

    private fun clearBrowsingData() {
        prefs.edit().putString("history", "[]").apply()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        tabs.forEach {
            it.webView.clearCache(true)
            it.webView.clearHistory()
            it.webView.clearFormData()
        }
        toast("Browsing data cleared")
    }

    private fun showPrivacyNotes() {
        AlertDialog.Builder(this)
            .setTitle("NOVA privacy")
            .setMessage("NOVA uses Android System WebView. Shields currently use a small built-in blocklist, not Brave's full filter engine. Private tabs avoid saving browsing history and disable the normal cache, but this first version does not yet provide a fully separate cookie store. Your internet provider and websites can still see network activity.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("NOVA Browser 0.1.0")
            .setMessage("A privacy-minded Android browser with a built-in video player. This is an early development build.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun sharePage() {
        val tab = currentTab() ?: return
        val url = tab.webView.url ?: return
        if (!url.startsWith("http")) return
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Share page"))
    }

    private fun openPlayer(uri: String, title: String) {
        startActivity(Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_URI, uri)
            .putExtra(PlayerActivity.EXTRA_TITLE, title))
    }

    private fun openPlayer(video: DetectedVideo) {
        val headerPairs = ArrayList<String>()
        video.headers.forEach { (name, value) ->
            headerPairs.add(name)
            headerPairs.add(value)
        }
        startActivity(Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_URI, video.url)
            .putExtra(PlayerActivity.EXTRA_TITLE, video.title)
            .putExtra(PlayerActivity.EXTRA_MIME_TYPE, video.mimeType)
            .putStringArrayListExtra(PlayerActivity.EXTRA_HEADERS, headerPairs))
    }

    private fun showVideoAction(video: DetectedVideo) {
        val existing = detectedVideo
        if (existing?.url == video.url && videoActionButton?.parent === contentFrame) return
        hideVideoAction()
        detectedVideo = video
        val button = TextView(this).apply {
            text = "▶  Open in MX Player"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(color("#0B0E13"))
            background = rounded("#65E6C2", 22)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            elevation = dp(8).toFloat()
            setOnClickListener { showVideoOptions(video) }
        }
        val params = FrameLayout.LayoutParams(-2, dp(48), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(16), dp(16))
        }
        contentFrame.addView(button, params)
        videoActionButton = button
    }

    private fun hideVideoAction() {
        videoActionButton?.let { button ->
            (button.parent as? ViewGroup)?.removeView(button)
        }
        videoActionButton = null
        detectedVideo = null
    }

    private fun showVideoOptions(video: DetectedVideo) {
        if (!isExternalVideoUrl(video.url, video.mimeType)) {
            toast("This video link cannot be opened in an external player")
            return
        }

        val optionsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
        }
        optionsPanel.addView(TextView(this).apply {
            text = video.title
            textSize = 14f
            setTextColor(color("#D9DEE7"))
            setPadding(0, 0, 0, dp(12))
        })

        var dialog: AlertDialog? = null
        fun addOption(label: String, action: () -> Unit) {
            val option = TextView(this).apply {
                text = label
                textSize = 15f
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(color("#65E6C2"))
                background = rounded("#1A202B", 12)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setOnClickListener {
                    dialog?.dismiss()
                    action()
                }
            }
            optionsPanel.addView(option, LinearLayout.LayoutParams(-1, dp(48)).apply {
                bottomMargin = dp(8)
            })
        }

        addOption("▶  Open in MX Player") { openInMxPlayer(video) }
        addOption("▶  Play in NOVA Player") { openPlayer(video) }
        addOption("Choose another player") { openWithChooser(video) }

        dialog = AlertDialog.Builder(this)
            .setTitle("Video detected")
            .setView(optionsPanel)
            .setNegativeButton("Cancel", null)
            .create()
        dialog?.show()
    }

    private fun buildExternalPlayerIntent(video: DetectedVideo): Intent {
        val mime = video.mimeType.takeIf { it.isNotBlank() } ?: guessVideoMime(video.url)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(video.url), mime)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("title", video.title)
            .putExtra("return_result", true)
            .putExtra("secure_uri", true)

        // MX Player's documented contract expects alternating header-name/header-value strings.
        val headerPairs = ArrayList<String>()
        video.headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) {
                headerPairs.add(name)
                headerPairs.add(value)
            }
        }
        if (headerPairs.isNotEmpty()) intent.putExtra("headers", headerPairs.toTypedArray())
        return intent
    }

    private fun openInMxPlayer(video: DetectedVideo) {
        val mxApps = listOf(
            "com.mxtech.videoplayer.ad" to "com.mxtech.videoplayer.ad.ActivityScreen",
            "com.mxtech.videoplayer.pro" to "com.mxtech.videoplayer.ActivityScreen"
        )
        var lastError: Exception? = null

        // MX Player requires its playback Activity for HTTP(S) streams.
        for ((packageName, activityName) in mxApps) {
            try {
                val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
                if (launchIntent == null) continue

                val intent = buildExternalPlayerIntent(video).apply {
                    setClassName(packageName, activityName)
                    setPackage(packageName)
                }
                startActivity(intent)
                return
            } catch (error: Exception) {
                lastError = error
            }
        }

        val detail = if (lastError != null) {
            "NOVA Browser could not start the MX Player playback screen. Check that MX Player is installed and updated."
        } else {
            "MX Player was not found. Install or enable MX Player, then try again."
        }
        AlertDialog.Builder(this)
            .setTitle("MX Player unavailable")
            .setMessage(detail)
            .setPositiveButton("Choose another player") { _, _ -> openWithChooser(video) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openWithChooser(video: DetectedVideo) {
        val intent = buildExternalPlayerIntent(video)
        try {
            startActivity(Intent.createChooser(intent, "Open video with"))
        } catch (_: ActivityNotFoundException) {
            toast("No compatible external player found. Opening in NOVA Player.")
            openPlayer(video.url, video.title)
        }
    }

    private fun injectVideoDetector(web: WebView) {
        val script = """
            (function() {
              if (window.__novaVideoDetectorInstalled) return;
              window.__novaVideoDetectorInstalled = true;

              function mimeForUrl(url) {
                if (/\.m3u8(?:$|[?#])/i.test(url)) return "application/x-mpegURL";
                if (/\.mpd(?:$|[?#])/i.test(url)) return "application/dash+xml";
                if (/\.webm(?:$|[?#])/i.test(url)) return "video/webm";
                if (/\.mkv(?:$|[?#])/i.test(url)) return "video/x-matroska";
                if (/\.(mp4|m4v)(?:$|[?#])/i.test(url)) return "video/mp4";
                if (/\.mov(?:$|[?#])/i.test(url)) return "video/quicktime";
                return "video/*";
              }

              function reportUrl(rawUrl, mime) {
                try {
                  if (!rawUrl) return;
                  var absolute = new URL(rawUrl, document.baseURI).href;
                  if (!/^https?:\/\//i.test(absolute)) return;
                  if (!/\.(m3u8|mpd|mp4|m4v|webm|mkv|mov)(?:$|[?#])/i.test(absolute)) return;
                  if (window.NovaVideoBridge && typeof window.NovaVideoBridge.onVideoFound === "function") {
                    window.NovaVideoBridge.onVideoFound(absolute, document.title || "Video", mime || mimeForUrl(absolute));
                  }
                } catch (error) { }
              }

              function report(video) {
                try {
                  var source = video.currentSrc || video.src || "";
                  var sourceNode = video.querySelector("source[src]");
                  if ((!source || source.indexOf("blob:") === 0) && sourceNode) {
                    source = sourceNode.src || sourceNode.getAttribute("src") || source;
                  }
                  if (source.indexOf("http://") !== 0 && source.indexOf("https://") !== 0) return;
                  var type = video.getAttribute("type") || (sourceNode && sourceNode.type) || mimeForUrl(source);
                  if (window.NovaVideoBridge && typeof window.NovaVideoBridge.onVideoFound === "function") {
                    window.NovaVideoBridge.onVideoFound(source, document.title || "Video", type);
                  }
                } catch (error) { }
              }

              function scan() {
                document.querySelectorAll("video").forEach(function(video) {
                  report(video);
                  if (!video.__novaListeners) {
                    video.__novaListeners = true;
                    ["play", "loadedmetadata", "canplay", "emptied"].forEach(function(name) {
                      video.addEventListener(name, function() { report(video); }, { passive: true });
                    });
                  }
                });
              }

              // Capture manifest URLs used by JavaScript-based HLS/DASH players.
              if (window.fetch) {
                var originalFetch = window.fetch;
                window.fetch = function(input) {
                  var raw = typeof input === "string" ? input : (input && input.url);
                  reportUrl(raw);
                  return originalFetch.apply(this, arguments);
                };
              }
              var originalOpen = XMLHttpRequest.prototype.open;
              XMLHttpRequest.prototype.open = function(method, url) {
                reportUrl(url);
                return originalOpen.apply(this, arguments);
              };

              if (document.documentElement) {
                new MutationObserver(scan).observe(document.documentElement, {
                  childList: true, subtree: true, attributes: true, attributeFilter: ["src"]
                });
              }
              document.addEventListener("play", function(event) {
                if (event.target && event.target.tagName === "VIDEO") report(event.target);
              }, true);
              scan();
            })();
        """.trimIndent()
        web.evaluateJavascript(script, null)
    }

    private fun createDetectedVideo(
        web: WebView,
        url: String,
        title: String,
        mimeType: String,
        requestHeaders: Map<String, String>
    ): DetectedVideo {
        val pageUrl = requestHeaders.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: web.url.orEmpty()
        val headers = buildVideoHeaders(
            url,
            pageUrl,
            web.settings.userAgentString.orEmpty(),
            requestHeaders
        )
        return DetectedVideo(url, title, mimeType, pageUrl, headers)
    }

    private fun buildVideoHeaders(
        mediaUrl: String,
        pageUrl: String,
        userAgent: String,
        requestHeaders: Map<String, String>
    ): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val blocked = setOf(
            "host", "connection", "content-length", "transfer-encoding",
            "accept-encoding", "keep-alive", "proxy-authorization", "proxy-connection",
            // A browser's byte-range request must not be replayed by MX Player as its initial request.
            "range", "if-range", "if-modified-since", "if-none-match", "cache-control", "pragma"
        )
        requestHeaders.forEach { (name, value) ->
            val lower = name.lowercase()
            if (name.isNotBlank() && value.isNotBlank() &&
                lower !in blocked && !lower.startsWith("sec-")
            ) {
                result[name] = value
            }
        }

        if (result.keys.none { it.equals("User-Agent", true) } && userAgent.isNotBlank()) {
            result["User-Agent"] = userAgent
        }
        if (pageUrl.startsWith("http://") || pageUrl.startsWith("https://")) {
            if (result.keys.none { it.equals("Referer", true) }) result["Referer"] = pageUrl
            val pageUri = Uri.parse(pageUrl)
            if (pageUri.authority != null && result.keys.none { it.equals("Origin", true) }) {
                result["Origin"] = "${pageUri.scheme}://${pageUri.authority}"
            }
        }

        val cookie = try { CookieManager.getInstance().getCookie(mediaUrl) } catch (_: Exception) { null }
        if (!cookie.isNullOrBlank()) result["Cookie"] = cookie
        if (result.keys.none { it.equals("Accept", true) }) result["Accept"] = "*/*"
        return result
    }

    private fun detectMediaMime(url: String, headers: Map<String, String> = emptyMap()): String? {
        val uri = try { Uri.parse(url) } catch (_: Exception) { return null }
        if (uri.scheme != "http" && uri.scheme != "https") return null
        val path = uri.path?.lowercase().orEmpty()
        return when {
            path.endsWith(".m3u8") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            path.endsWith(".mp4") || path.endsWith(".m4v") -> "video/mp4"
            path.endsWith(".webm") -> "video/webm"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".mov") -> "video/quicktime"
            path.endsWith(".mp3") -> "audio/mpeg"
            path.endsWith(".avi") -> "video/x-msvideo"
            path.endsWith(".flv") -> "video/x-flv"
            path.endsWith(".3gp") -> "video/3gpp"
            path.endsWith(".wmv") -> "video/x-ms-wmv"
            else -> {
                val accept = headers.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty()
                val fetchDest = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", true) }?.value.orEmpty()
                when {
                    accept.contains("video/", true) -> "video/*"
                    fetchDest.equals("video", true) -> "video/*"
                    else -> null
                }
            }
        }
    }

    private fun isExternalVideoUrl(url: String, mimeType: String): Boolean {
        if (url.isBlank() || url.length > 4096) return false
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        if (uri.scheme != "http" && uri.scheme != "https") return false
        val mime = mimeType.lowercase()
        return detectMediaMime(url) != null ||
            mime.startsWith("video/") ||
            mime.contains("mpegurl") ||
            mime.contains("dash+xml")
    }

    private fun guessVideoMime(url: String): String {
        return detectMediaMime(url) ?: "video/*"
    }

    private fun isDirectVideo(url: String): Boolean = detectMediaMime(url) != null

    private fun exitWebFullscreen() {
        fullScreenView ?: return
        fullScreenView = null
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        setContentView(root)
        root.visibility = View.VISIBLE
        fullScreenCallback?.onCustomViewHidden()
        fullScreenCallback = null
    }

    private fun updateTabCount() { if (::tabCount.isInitialized) tabCount.text = tabs.size.toString() }

    override fun onBackPressed() {
        if (fullScreenView != null) {
            exitWebFullscreen()
            return
        }
        val web = currentTab()?.webView
        if (web?.canGoBack() == true) web.goBack() else if (web?.url?.startsWith("http") == true) showHome() else if (tabs.size > 1) closeCurrentTab() else super.onBackPressed()
    }

    override fun onDestroy() {
        tabs.forEach {
            (it.webView.parent as? ViewGroup)?.removeView(it.webView)
            it.webView.destroy()
        }
        tabs.clear()
        super.onDestroy()
    }

    private fun label(text: String, size: Float, hex: String, bold: Boolean): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color(hex))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(hex: String, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color(hex))
        cornerRadius = dp(radius).toFloat()
    }

    private fun color(hex: String): Int = Color.parseColor(hex)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    companion object {
        private val BLOCKED_HOSTS = setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adservice.google.com",
            "adnxs.com",
            "taboola.com",
            "outbrain.com",
            "scorecardresearch.com",
            "hotjar.com"
        )
    }
}
