package com.vvtool.vitremote

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat

class AppPilotActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var errorOverlay: View
    private lateinit var errorText: TextView
    private lateinit var outerLayout: LinearLayout
    private var loadTimedOut = false
    private var currentUrl = ""
    private var retryCount = 0
    private var adminUrl = ""
    private var hideNavigation = false
    
    private val handler = Handler(Looper.getMainLooper())
    
    private val loadTimeout = Runnable {
        if (::web.isInitialized && web.progress < 100) {
            loadTimedOut = true
            this@AppPilotActivity.progress.visibility = View.GONE
            showError("This website is taking too long to respond. Check the connection and tap to retry.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Load URL from Firebase or use empty (Admin will push URL later)
        adminUrl = ""
        
        hideNavigation = intent.getBooleanExtra("hide_navigation", false)
        
        outerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                6.dpToPx()
            )
            max = 100
        }
        outerLayout.addView(progress)
        
        web = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                1f
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                allowFileAccess = false
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                if (Build.VERSION.SDK_INT >= 21) {
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                }
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    loadTimedOut = false
                    currentUrl = url ?: ""
                    this@AppPilotActivity.progress.visibility = View.VISIBLE
                    this@AppPilotActivity.progress.progress = 0
                    errorOverlay.visibility = View.GONE
                    handler.removeCallbacks(loadTimeout)
                    handler.postDelayed(loadTimeout, 15_000L)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    handler.removeCallbacks(loadTimeout)
                    this@AppPilotActivity.progress.visibility = View.GONE
                    currentUrl = url ?: ""
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        return false
                    }
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        startActivity(intent)
                    } catch (e: Exception) {}
                    return true
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    handler?.proceed()
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    val statusCode = errorResponse?.statusCode ?: return
                    if (statusCode == 503) {
                        if (retryCount < 3) {
                            retryCount++
                            view?.reload()
                        }
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    val errorCode = error?.errorCode ?: return
                    if (errorCode == WebViewClient.ERROR_HOST_LOOKUP ||
                        errorCode == WebViewClient.ERROR_CONNECT ||
                        errorCode == WebViewClient.ERROR_TIMEOUT) {
                        showError("Could not load the website. Check your connection and tap to retry.")
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    this@AppPilotActivity.progress.progress = newProgress
                    if (newProgress >= 100) {
                        handler.removeCallbacks(loadTimeout)
                        this@AppPilotActivity.progress.visibility = View.GONE
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.grant(request.resources)
                }
            }
        }
        outerLayout.addView(web)
        
        errorText = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            gravity = android.view.Gravity.CENTER
            text = "Error loading page. Tap to retry."
            setTextColor(android.graphics.Color.parseColor("#888888"))
            textSize = 16f
        }
        errorOverlay = errorText
        errorOverlay.setOnClickListener { retryLoad() }
        errorOverlay.visibility = View.GONE
        outerLayout.addView(errorOverlay)
        
        setContentView(outerLayout)
        
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) {
                    web.goBack()
                } else {
                    finish()
                }
            }
        })
        
        if (adminUrl.isNotBlank()) {
            web.loadUrl(adminUrl)
        }
    }

    private fun showError(message: String) {
        errorText.text = message
        errorOverlay.visibility = View.VISIBLE
        this@AppPilotActivity.progress.visibility = View.GONE
    }

    private fun retryLoad() {
        retryCount = 0
        errorOverlay.visibility = View.GONE
        if (currentUrl.isNotBlank()) {
            web.loadUrl(currentUrl)
        } else if (adminUrl.isNotBlank()) {
            web.loadUrl(adminUrl)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()
}