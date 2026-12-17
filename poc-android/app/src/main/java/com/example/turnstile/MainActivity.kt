package com.example.turnstile

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {
    companion object {
        private const val SITE_KEY = "YOUR_TURNSTILE_SITE_KEY"
        private const val API_URL = "http://10.0.2.2:8080/login"
        private const val BASE_URL = "https://localhost"
    }

    private var token = ""
    private var lastPayload: String? = null
    private lateinit var statusText: TextView
    private lateinit var outText: TextView
    private lateinit var replayBtn: Button
    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()

        val userInput = EditText(this).apply { hint = "Username" }
        val passInput = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        statusText = TextView(this)
        outText = TextView(this)

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, (72 * d).toInt()).apply {
                topMargin = (12 * d).toInt()
                bottomMargin = (12 * d).toInt()
            }
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onToken(t: String) = runOnUiThread {
                    token = t
                    statusText.text = "Token ready"
                }

                @JavascriptInterface
                fun onExpired() = runOnUiThread { token = "" }

                @JavascriptInterface
                fun onError(c: String) = runOnUiThread {
                    token = ""
                    statusText.text = "Widget error: $c"
                }
            }, "Turnstile")
        }

        val loginBtn = Button(this).apply {
            text = "Login"
            setOnClickListener {
                val payload = JSONObject()
                    .put("username", userInput.text.toString())
                    .put("password", passInput.text.toString())
                    .put("turnstileToken", token)
                    .toString()
                lastPayload = payload
                replayBtn.isEnabled = token.isNotEmpty()
                token = ""
                send(payload)
                webView.evaluateJavascript("window.resetTs && window.resetTs()", null)
            }
        }

        replayBtn = Button(this).apply {
            text = "Replay last token"
            isEnabled = false
            setOnClickListener { lastPayload?.let(::send) }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(userInput)
            addView(passInput)
            addView(webView)
            addView(loginBtn)
            addView(replayBtn)
            addView(statusText)
            addView(outText)
        }

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit" async defer></script>
            </head>
            <body style="margin:0;padding:2px;box-sizing:border-box;width:100%;background:transparent;overflow:hidden">
              <div id="ts" style="width:100%;box-sizing:border-box"></div>
              <script>
                var wid = null;
                function init() {
                  if (!window.turnstile) return setTimeout(init, 100);
                  wid = window.turnstile.render('#ts', {
                    sitekey: '$SITE_KEY',
                    size: 'flexible',
                    callback: function(t) { Turnstile.onToken(t); },
                    'expired-callback': function() { Turnstile.onExpired(); window.turnstile.reset(wid); },
                    'error-callback': function(c) { Turnstile.onError(String(c)); }
                  });
                }
                window.resetTs = function() { if (window.turnstile && wid !== null) window.turnstile.reset(wid); };
                window.addEventListener('DOMContentLoaded', init);
              </script>
            </body>
            </html>
        """.trimIndent()
        webView.loadDataWithBaseURL(BASE_URL, html, "text/html", "UTF-8", null)
    }

    private fun send(payload: String) {
        Thread {
            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 5000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.readText().orEmpty()
                val msg = runCatching { JSONObject(body).optString("message") }.getOrDefault("")
                runOnUiThread {
                    statusText.text = msg.ifBlank { "HTTP $code" }
                    outText.text = "HTTP $code\n$body"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Request failed"
                    outText.text = e.message.orEmpty()
                }
            }
        }.start()
    }
}
