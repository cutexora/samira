package com.sia.assistant.presentation.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.gson.JsonParser
import com.sia.assistant.R
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.di.SiaApp

/**
 * Logs the user into their own DeepSeek account inside a WebView (the official
 * sign-in page), then grabs the session token from localStorage and hands it
 * to the built-in DeepSeekClient. No API key, no third-party proxy.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar

    private var handledToken = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        findViewById<MaterialToolbar>(R.id.login_toolbar).setNavigationOnClickListener {
            finish()
        }

        webView = findViewById(R.id.login_webview)
        progress = findViewById(R.id.login_progress)

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            userAgentString =
                "Mozilla/5.0 (Linux; Android 13; SM-M336B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onToken(token: String?) {
                runOnUiThread { handleToken(token) }
            }
        }, "SiaLogin")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
                if (view != null) injectTokenProbe(view)
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl("https://chat.deepseek.com/sign_in")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    private fun injectTokenProbe(view: WebView) {
        view.evaluateJavascript(PROBE_JS, null)
    }

    private fun handleToken(token: String?) {
        if (handledToken) return
        val raw = token?.trim().orEmpty()
        if (raw.isEmpty()) return

        val value = runCatching {
            val el = JsonParser.parseString(raw)
            if (el.isJsonObject && el.asJsonObject.has("value")) {
                el.asJsonObject.get("value").asString
            } else {
                raw
            }
        }.getOrDefault(raw).trim()

        if (value.length < 10) return
        handledToken = true

        val app = application as SiaApp
        AppRepository.getInstance(this).saveSetting("deepseek_token", value)
        app.deepSeek.clearSession()

        Toast.makeText(this, R.string.login_success_toast, Toast.LENGTH_SHORT).show()
        setResult(RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val PROBE_JS = """
(function(){
  if (window.__siaTokenProbe) return;
  function pick(){
    try {
      var raw = localStorage.getItem('userToken') || sessionStorage.getItem('userToken');
      if (!raw) return null;
      var tok = raw;
      try { var o = JSON.parse(raw); if (o && o.value) tok = o.value; } catch(e) {}
      tok = (tok || '').trim();
      return tok.length > 10 ? tok : null;
    } catch(e) { return null; }
  }
  function tick(){
    var t = pick();
    if (t) {
      clearInterval(window.__siaTokenProbe);
      window.__siaTokenProbe = null;
      try { SiaLogin.onToken(t); } catch(e) {}
    }
  }
  window.__siaTokenProbe = setInterval(tick, 700);
  tick();
})();
"""
    }
}
