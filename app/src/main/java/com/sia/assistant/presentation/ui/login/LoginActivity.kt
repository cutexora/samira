package com.sia.assistant.presentation.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.sia.assistant.R
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.di.SiaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Logs the user into their own DeepSeek account inside a WebView (the official
 * sign-in page), waits until the page actually stores a token, verifies that
 * token against DeepSeek (/users/current), and only then hands it to the
 * built-in DeepSeekClient. No API key, no third-party proxy.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar

    private var handledToken = false
    private var validating = false
    private val rejectedTokens = mutableSetOf<String>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        findViewById<MaterialToolbar>(R.id.login_toolbar).setNavigationOnClickListener {
            finish()
        }

        webView = findViewById(R.id.login_webview)
        progress = findViewById(R.id.login_progress)

        // Fresh login session: wipe any old WebView cookies / localStorage / cache
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            webView.clearCache(true)
        }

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
        if (handledToken || validating) return
        val clean = token?.trim().orEmpty()
        if (clean.isEmpty() || clean.length < 10) return
        if (rejectedTokens.contains(clean)) return

        validating = true
        val app = application as SiaApp

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { app.deepSeek.checkToken(clean) }
            validating = false
            when (result) {
                true -> {
                    handledToken = true
                    val repo = AppRepository.getInstance(this@LoginActivity)
                    repo.saveSetting("deepseek_token", clean)
                    app.deepSeek.clearSession()
                    val name = withContext(Dispatchers.IO) { app.deepSeek.fetchProfileName() }
                    if (!name.isNullOrBlank()) repo.saveSetting("deepseek_user_name", name)
                    Toast.makeText(this@LoginActivity, R.string.login_success_toast, Toast.LENGTH_SHORT).show()
                    setResult(RESULT_OK)
                    finish()
                }
                false -> {
                    // Not a real logged-in token — discard it, clean storage, keep waiting for actual sign-in
                    rejectedTokens.add(clean)
                    webView.evaluateJavascript(
                        "try{localStorage.removeItem('userToken');sessionStorage.removeItem('userToken');}catch(e){}",
                        null
                    )
                }
                null -> {
                    // Network hiccup — let the probe try again with the same token shortly
                    webView.evaluateJavascript(
                        "window.__siaLastRec=null; if(window.__siaProbeTick) window.__siaProbeTick();",
                        null
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val PROBE_JS = """
(function(){
  if (window.__siaProbeOn) { window.__siaProbeTick && window.__siaProbeTick(); return; }
  window.__siaProbeOn = true;
  window.__siaLastRec = null;
  function pick(){
    try {
      var raw = localStorage.getItem('userToken') || sessionStorage.getItem('userToken');
      if (!raw) return null;
      var parsed;
      try { parsed = JSON.parse(raw); } catch(e) { return null; }
      var tok = '';
      if (typeof parsed === 'string') tok = parsed;
      else if (parsed && typeof parsed.value === 'string') tok = parsed.value;
      tok = (tok || '').trim();
      return tok.length > 10 ? tok : null;
    } catch(e) { return null; }
  }
  window.__siaProbeTick = function(){
    var t = pick();
    if (t && t !== window.__siaLastRec) {
      window.__siaLastRec = t;
      try { SiaLogin.onToken(t); } catch(e) {}
    }
  };
  setInterval(window.__siaProbeTick, 600);
  window.__siaProbeTick();
})();
"""
    }
}
