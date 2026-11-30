package openshelf

import android.net.Uri
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import ph.edu.openshelf.data.EpubSpine
import java.io.File

@Composable
internal fun EpubView(file: File, path: String, body: String, s: S, mod: Modifier) {
    val dark = s.readTheme == "Dark"
    val paper = if (dark) "#171815" else if (s.readTheme == "Light") "#ffffff" else "#fbf6ea"
    val ink = if (dark) "#f4f2ea" else "#2b2a24"
    val family = when(s.readFont) {
        "Arial", "Verdana" -> "sans-serif"
        "Courier New" -> "monospace"
        else -> "serif"
    }
    val base = "https://epub.invalid/" + Uri.encode(path, "/")
    val html = remember(body, paper, family, s.lineSpacing) {
        """<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src https://epub.invalid data:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
        <style>body{margin:8px;background:$paper;color:$ink;font:16px/${s.lineSpacing} $family;overflow-wrap:anywhere}body *{font-family:inherit!important;max-width:100%!important}p,span,div,li{font-size:inherit!important}img,svg{max-width:100%;height:auto}pre{white-space:pre-wrap}</style>$body"""
    }
    val zoom = (100 * s.size / 16f * LocalDensity.current.fontScale).toInt()
    AndroidView(modifier = mod, factory = { ctx ->
        WebView(ctx).apply {
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptEnabled = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val uri = request.url
                    val name = uri.path.orEmpty().removePrefix("/")
                    val mime = when (name.substringAfterLast('.').lowercase()) {
                        "jpg", "jpeg" -> "image/jpeg"
                        "png" -> "image/png"
                        "webp" -> "image/webp"
                        "gif" -> "image/gif"
                        "svg" -> "image/svg+xml"
                        else -> null
                    }
                    val bytes = if (uri.host == "epub.invalid" && uri.scheme == "https" && mime != null)
                        runCatching { EpubSpine.image(file, name) }.getOrNull() else null
                    return WebResourceResponse(mime ?: "text/plain", null, (bytes ?: byteArrayOf()).inputStream())
                }
            }
        }
    }, onReset = null, onRelease = { it.destroy() }, update = { web ->
        web.settings.textZoom = zoom
        val page = base to html
        if (web.tag != page) {
            web.tag = page
            web.loadDataWithBaseURL(base, html, "text/html", "UTF-8", null)
        }
    })
}
