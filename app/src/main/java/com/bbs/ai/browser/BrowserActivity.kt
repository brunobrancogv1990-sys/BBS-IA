package com.bbs.ai.browser

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bbs.ai.domain.missions.ExecutionContext
import com.bbs.ai.ui.theme.BbsAiTheme

/**
 * Tela do navegador da BBS IA: a navegação acontece visível, com o
 * Bruno acompanhando e podendo fechar quando quiser.
 */
class BrowserActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ExecutionContext.registerActivity(this)
        val startUrl = intent?.getStringExtra(BrowserNav.EXTRA_URL).orEmpty()
        setContent {
            BbsAiTheme {
                BrowserScreen(startUrl = startUrl, onClose = { finish() })
            }
        }
    }

    override fun onDestroy() {
        ExecutionContext.unregisterActivity(this)
        super.onDestroy()
    }

}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserScreen(startUrl: String, onClose: () -> Unit) {
    var address by remember { mutableStateOf(startUrl) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { BrowserController.detach(it) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Text(
                text = address.ifBlank { "Navegador da BBS IA" },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
                maxLines = 2
            )
            OutlinedButton(onClick = { webView?.let { if (it.canGoBack()) it.goBack() } }) {
                Text("Voltar")
            }
            Button(onClick = onClose) { Text("Fechar") }
        }
        Text(
            text = "A BBS IA navega aqui com você vendo. Senhas e CAPTCHA são sempre com você.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
        )
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.loadsImagesAutomatically = true
                    settings.userAgentString =
                        "Mozilla/5.0 (Linux; Android 15; Xiaomi 12S) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
                    CookieManager.getInstance().setAcceptCookie(true)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            address = url.orEmpty()
                            BrowserController.updatePage(url.orEmpty(), view?.title.orEmpty())
                        }
                    }
                    BrowserController.attach(this)
                    webView = this
                    if (startUrl.isNotBlank()) loadUrl(startUrl)
                }
            }
        )
    }
}
