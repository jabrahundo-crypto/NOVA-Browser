package com.novabrowser.android

import android.webkit.WebView

data class BrowserTab(
    val webView: WebView,
    val isPrivate: Boolean,
    var title: String = "New tab",
    var url: String = ""
)
