package com.jchuang1977.ceramichex.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.jchuang1977.ceramichex.R

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CaptchaDialog(url: String, close: () -> Unit, complete: (String) -> Unit) {
    val context = LocalContext.current
    val web = remember(url) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val target = request.url
                    if (!request.isForMainFrame) return false
                    if (target.scheme == "ceramichex" && target.host == "captcha") {
                        target.getQueryParameter("token")?.takeIf { it.length in 1..4096 }?.let(complete)
                        return true
                    }
                    return target.scheme != "https" || target.host != Uri.parse(url).host
                }
            }
            loadUrl(url)
        }
    }
    DisposableEffect(web) { onDispose { web.stopLoading(); web.destroy() } }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.ranking_verify)) },
        text = { Column { AndroidView(factory = { web }, modifier = Modifier.heightIn(min = 220.dp)) } },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
}
