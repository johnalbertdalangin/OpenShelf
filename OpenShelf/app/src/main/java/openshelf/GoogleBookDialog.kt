package openshelf

import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ph.edu.openshelf.data.BookDiscovery

/** Displays only Google-authorized previews. No scraping or local book export. */
@Composable
internal fun GoogleBookDialog(book: BookDiscovery, close: () -> Unit) {
    val p = LocalPal.current
    val context = LocalContext.current
    var failure by remember(book.id) { mutableStateOf(false) }
    var attempt by remember(book.id) { mutableIntStateOf(0) }
    var externalError by remember(book.id) { mutableStateOf(false) }
    val valid = book.id.matches(Regex("[A-Za-z0-9_-]{1,100}"))
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(p.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                T("Google Books", 20, FontWeight.Bold, mod = Modifier.weight(1f))
                TextButton(onClick = close) { T("Close", 14, color = p.accent) }
            }
            T(book.title, 18, FontWeight.SemiBold)
            if (book.author.isNotBlank()) T(book.author, 14, color = p.muted)
            T(if (book.fullView) "Online reading · Availability controlled by Google" else "Online preview · Available pages only", 13, color = p.muted)
            if (book.embeddable && valid && !failure) {
                key(attempt) {
                    AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.setSupportMultipleWindows(false)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val host = request.url.host.orEmpty().lowercase()
                                    return request.url.scheme != "https" || !(host == "google.com" || host.endsWith(".google.com") || host == "googleusercontent.com" || host.endsWith(".googleusercontent.com"))
                                }
                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) failure = true
                                }
                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    failure = true
                                    return true
                                }
                            }
                            loadDataWithBaseURL("https://appassets.androidplatform.net/", viewerHtml(book.id), "text/html", "UTF-8", null)
                        }
                    }, onReset = null, onRelease = { web -> web.stopLoading(); web.destroy() })
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(if (failure) "Preview could not load. Check your internet connection." else "Google does not offer an embedded preview for this edition.", 15, color = p.muted)
                        if (failure) TextButton(onClick = { attempt++; failure = false }) { T("Retry", 14, color = p.accent) }
                    }
                }
            }
            if (book.embeddable && valid && !failure) TextButton(onClick = { attempt++ }) { T("Reload preview", 14, color = p.accent) }
            if (externalError) T("No browser is available.", 13, color = p.error)
            if (valid) TextButton(onClick = {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://books.google.com/books?id=${Uri.encode(book.id)}"))) }
                catch (_: android.content.ActivityNotFoundException) { externalError = true }
            }) { T("Open on Google Books", 14, color = p.accent) }
        }
    }
}

private fun viewerHtml(id: String): String {
    require(id.matches(Regex("[A-Za-z0-9_-]{1,100}")))
    return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body,#viewer{width:100%;height:100%;margin:0}#message{font:16px sans-serif;padding:16px;box-sizing:border-box}</style></head>
<body><div id="viewer"><div id="message">Loading Google Books preview…</div></div>
<script>var loaded=false;function failed(){if(!loaded)document.getElementById('viewer').textContent='Preview unavailable. This edition may be restricted, or the connection may have failed.';}setTimeout(failed,30000);</script>
<script src="https://www.google.com/books/jsapi.js" onerror="failed()"></script>
<script>try{google.books.load();google.books.setOnLoadCallback(function(){var el=document.getElementById('viewer');el.textContent='';var viewer=new google.books.DefaultViewer(el);viewer.load('$id',failed,function(){loaded=true;});});}catch(e){failed();}</script></body></html>"""
}
