package com.bbs.ai.browser

import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

/**
 * Controlador do navegador automatizável da BBS IA (WebView).
 *
 * Regras de segurança: senhas nunca são preenchidas nem guardadas;
 * CAPTCHA/autenticação nunca são contornados; com o app fechado,
 * etapas de navegador pausam a missão e notificam.
 */
object BrowserController {

    @Volatile
    private var webView: WebView? = null

    @Volatile
    var currentUrl: String = ""
        private set

    @Volatile
    var pageTitle: String = ""
        private set

    internal fun attach(view: WebView) {
        webView = view
    }

    internal fun detach(view: WebView) {
        if (webView === view) webView = null
    }

    internal fun updatePage(url: String, title: String) {
        currentUrl = url
        pageTitle = title
    }

    fun isOpen(): Boolean = webView != null

    /** Carrega um endereço e espera a página terminar (limite de tempo). */
    suspend fun loadUrl(url: String): Boolean {
        val view = webView ?: return false
        val loaded = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView?, finishedUrl: String?) {
                    super.onPageFinished(v, finishedUrl)
                    if (!loaded.isCompleted) loaded.complete(true)
                }
            }
            view.loadUrl(url)
        }
        return withTimeoutOrNull(30_000) { loaded.await() } ?: false
    }

    /** Executa JavaScript na página e devolve o resultado como texto. */
    suspend fun evalJs(script: String): String? {
        val view = webView ?: return null
        val result = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            view.evaluateJavascript(script) { raw ->
                val value = try {
                    if (raw == null || raw == "null") null
                    else JSONTokener(raw).nextValue()?.toString()
                } catch (e: Exception) {
                    raw
                }
                if (!result.isCompleted) result.complete(value)
            }
        }
        return withTimeoutOrNull(15_000) { result.await() }
    }

    suspend fun goBack(): Boolean {
        val view = webView ?: return false
        return withContext(Dispatchers.Main) {
            if (view.canGoBack()) {
                view.goBack()
                true
            } else {
                false
            }
        }
    }
}

/** Scripts usados pelas ferramentas do navegador (puros, testáveis). */
object BrowserScripts {

    fun extractText(): String = """
        (function() {
          var text = document.body ? document.body.innerText : '';
          return (document.title || '') + '\n' + location.href + '\n\n' + text;
        })()
    """.trimIndent()

    fun clickByTextOrSelector(target: String): String {
        val escaped = jsString(target)
        return """
        (function() {
          var target = $escaped;
          var el = null;
          try { el = document.querySelector(target); } catch (e) { el = null; }
          if (!el) {
            var candidates = document.querySelectorAll('a, button, input[type=submit], input[type=button], [role=button]');
            var wanted = target.trim().toLowerCase();
            for (var i = 0; i < candidates.length; i++) {
              var label = (candidates[i].innerText || candidates[i].value || '').trim().toLowerCase();
              if (label === wanted || label.indexOf(wanted) >= 0) { el = candidates[i]; break; }
            }
          }
          if (!el) return 'NAO_ENCONTRADO';
          el.scrollIntoView({block: 'center'});
          el.click();
          return 'CLICADO: ' + (el.innerText || el.value || el.tagName || '').trim().slice(0, 120);
        })()
        """.trimIndent()
    }

    fun fillField(target: String, value: String): String {
        val escapedTarget = jsString(target)
        val escapedValue = jsString(value)
        return """
        (function() {
          var target = $escapedTarget;
          var value = $escapedValue;
          var el = null;
          try { el = document.querySelector(target); } catch (e) { el = null; }
          if (!el) {
            var fields = document.querySelectorAll('input, textarea, select');
            var wanted = target.trim().toLowerCase();
            for (var i = 0; i < fields.length; i++) {
              var hint = ((fields[i].placeholder || '') + ' ' + (fields[i].name || '') + ' ' +
                (fields[i].id || '') + ' ' + (fields[i].getAttribute('aria-label') || '')).toLowerCase();
              if (hint.indexOf(wanted) >= 0) { el = fields[i]; break; }
            }
          }
          if (!el) return 'NAO_ENCONTRADO';
          if ((el.type || '').toLowerCase() === 'password') return 'SENHA_RECUSADA';
          el.focus();
          el.value = value;
          el.dispatchEvent(new Event('input', {bubbles: true}));
          el.dispatchEvent(new Event('change', {bubbles: true}));
          return 'PREENCHIDO';
        })()
        """.trimIndent()
    }

    /** Detecta sinais de CAPTCHA/verificação humana na página. */
    fun detectCaptcha(): String = """
        (function() {
          var html = document.documentElement.innerHTML.toLowerCase();
          var text = (document.body ? document.body.innerText : '').toLowerCase();
          if (html.indexOf('recaptcha') >= 0 || html.indexOf('hcaptcha') >= 0 ||
              html.indexOf('turnstile') >= 0 ||
              text.indexOf('não sou um robô') >= 0 ||
              text.indexOf('confirme que você é humano') >= 0 ||
              text.indexOf('verifique que você é humano') >= 0) {
            return 'CAPTCHA';
          }
          return 'OK';
        })()
    """.trimIndent()

    /** Escapa um texto para virar literal de string JavaScript seguro. */
    fun jsString(value: String): String {
        val builder = StringBuilder("\"")
        for (char in value) {
            when (char) {
                '"' -> builder.append("\\\"")
                '\\' -> builder.append("\\\\")
                '\n' -> builder.append("\\n")
                '\r' -> builder.append("\\r")
                '\t' -> builder.append("\\t")
                '<' -> builder.append("\\u003C")
                else -> builder.append(char)
            }
        }
        return builder.append("\"").toString()
    }
}


/** Constantes de navegação do navegador da BBS IA. */
object BrowserNav {
    const val EXTRA_URL = "url"
    const val ACTIVITY_CLASS = "com.bbs.ai.browser.BrowserActivity"
}
