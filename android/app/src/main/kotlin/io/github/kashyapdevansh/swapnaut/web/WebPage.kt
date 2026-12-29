package io.github.kashyapdevansh.swapnaut.web

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import io.github.kashyapdevansh.swapnaut.core.PageTouch

/* A real website, on a display that exists only as a picture for our window (Chromium's documented way: video keeps working).
   Pinches come in as touches. Everything here on the main thread. */
class WebPage(private val activity: Activity, private val w: Int, private val h: Int, private val home: String, private val start: String, private var desktop: Boolean, private val out: Out) {
    interface Out {
        fun info(title: String, site: String, loading: Boolean)
        fun sign(url: String, icon: Bitmap)
        /** It wants to keep a file on the phone, or have one. False: not now. */
        fun download(url: String, agent: String, about: String?, kind: String?, size: Long)
        fun choose(params: WebChromeClient.FileChooserParams, chosen: ValueCallback<Array<Uri>>): Boolean
    }
    private var display: VirtualDisplay? = null
    private var show: Screen? = null
    private var downAt = 0L
    private var title = ""; private var site = ""; private var loading = true
    private fun tell() = out.info(title, site, loading)

    /** Where to draw. Null: nowhere for now; the page goes on, and shows itself on the next one. */
    fun attach(surface: Surface?) {
        val d = display
        if (d != null) { d.surface = surface; return }
        if (surface == null) return
        val made = activity.getSystemService(DisplayManager::class.java).createVirtualDisplay("Swapnaut page", w, h, DENSITY, surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        if (made == null) { Log.w(TAG, "No virtual display"); return }
        display = made
        show = Screen(activity, made.display).also { it.show(); it.open(start) }
    }

    fun touch(a: PageTouch.Action, x: Double, y: Double, time: Long) {
        val s = show ?: return
        if (a == PageTouch.Action.DOWN) downAt = time
        val what = when (a) { PageTouch.Action.DOWN -> MotionEvent.ACTION_DOWN; PageTouch.Action.MOVE -> MotionEvent.ACTION_MOVE; PageTouch.Action.UP -> MotionEvent.ACTION_UP; PageTouch.Action.CANCEL -> MotionEvent.ACTION_CANCEL }
        val e = MotionEvent.obtain(downAt, time, what, x.toFloat(), y.toFloat(), 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        s.window?.decorView?.dispatchTouchEvent(e)
        e.recycle()
    }

    /** Where it is now, for the next time. */
    val url get() = show?.web?.url?.takeIf { it.startsWith("https://") } ?: start
    val name get() = title
    fun back() { show?.back() }
    fun reload() { show?.web?.reload() }
    val large get() = desktop
    /** As a computer would see it, or a phone. */
    fun asDesktop(on: Boolean) { desktop = on; show?.web?.let { agent(it); it.loadUrl(url) } }
    private fun agent(v: WebView) {
        v.settings.userAgentString = null      // (its own one again)
        val version = Regex("Chrome/[0-9.]+").find(v.settings.userAgentString ?: "")?.value
        if (desktop && version != null) v.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $version Safari/537.36"
        v.settings.useWideViewPort = desktop; v.settings.loadWithOverviewMode = desktop
    }
    fun home() { show?.open(home) }
    /** All it remembers is gone: it begins again. */
    fun forget() { forgetting = true; show?.web?.let { it.stopLoading(); it.clearCache(true); it.loadUrl(home) } }
    private var forgetting = false
    fun pause() { show?.web?.onPause() }
    fun resume() { asleep = false; show?.web?.onResume() }
    /** Not used now: it stands still. But first it may load and draw itself once, or its window would be black. */
    fun sleep() { asleep = true; if (drawn) pause() else show?.web?.onResume() }
    private var asleep = false; private var drawn = false
    private fun drawnSoon(v: WebView, wait: Long) { v.postDelayed({ if (show?.web === v && !drawn) { drawn = true; if (asleep) pause() } }, wait) }
    fun close() { show?.end(); show = null; display?.release(); display = null }

    private inner class Screen(context: Context, d: Display) : Presentation(context, d) {
        private lateinit var box: FrameLayout
        var web: WebView? = null; private set
        private var full: View? = null; private var fullDone: WebChromeClient.CustomViewCallback? = null

        override fun onCreate(state: Bundle?) {
            super.onCreate(state)
            // It gets its touches from us; the keys and the keyboard stay with the app
            window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            box = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
            setContentView(box, ViewGroup.LayoutParams(MATCH, MATCH))
            make()
        }

        @SuppressLint("SetJavaScriptEnabled")   // websites need it; none of them gets a way into the app
        private fun make() {
            drawn = false
            web = WebView(context).also { v ->
                v.settings.apply {
                    javaScriptEnabled = true; domStorageEnabled = true
                    allowFileAccess = false; allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportMultipleWindows(false); setGeolocationEnabled(false)
                }
                agent(v)
                v.setDownloadListener { u, a, about, kind, size -> out.download(u, a, about, kind, size) }
                v.webViewClient = client; v.webChromeClient = chrome
                box.addView(v, 0, FrameLayout.LayoutParams(MATCH, MATCH))
            }
        }

        fun open(url: String) { web?.let { it.loadUrl(url); drawnSoon(it, AT_MOST) } }
        fun back() { if (full != null) leaveFull() else web?.run { if (canGoBack()) goBack() else if (url != null && url != home) loadUrl(home) } }
        fun end() { leaveFull(); web?.destroy(); web = null; dismiss() }

        private fun leaveFull() { val f = full ?: return; full = null; box.removeView(f); web?.visibility = View.VISIBLE; fullDone?.onCustomViewHidden(); fullDone = null }

        private val client = object : WebViewClient() {
            /** Only websites. Links into other apps go nowhere; an unprotected address is asked for the protected way. */
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "https") return false
                if (u.scheme == "http" && r.isForMainFrame) v.loadUrl(u.buildUpon().scheme("https").build().toString())
                return true
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String?, isReload: Boolean) { val s = site(url); if (s != site) title = ""; site = s; tell() }
            override fun onPageFinished(v: WebView, url: String?) { if (forgetting) { forgetting = false; v.clearHistory() } }
            /** The page crashed. Without this the whole app would go with it. */
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "Page gone, crashed: ${d.didCrash()}")
                val url = v.url ?: home
                leaveFull(); box.removeView(v); v.destroy(); make(); open(url)
                return true
            }
        }

        private val chrome = object : WebChromeClient() {
            override fun onShowCustomView(v: View, done: CustomViewCallback) {
                if (full != null) { done.onCustomViewHidden(); return }
                full = v; fullDone = done; web?.visibility = View.INVISIBLE; box.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
            }
            override fun onReceivedIcon(v: WebView, icon: Bitmap?) { val u = v.url; if (icon != null && u != null) out.sign(u, icon) }
            override fun onShowFileChooser(v: WebView, chosen: ValueCallback<Array<Uri>>, params: FileChooserParams) = out.choose(params, chosen)
            override fun onReceivedTitle(v: WebView, t: String?) { title = t ?: ""; tell() }
            override fun onProgressChanged(v: WebView, percent: Int) { val l = percent < 100; if (l != loading) { loading = l; tell(); if (!l) drawnSoon(v, PAINTS) } }
            override fun onHideCustomView() = leaveFull()
        }
    }

    companion object {
        private const val TAG = "Swapnaut"; private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val PAINTS = 2500L; private const val AT_MOST = 25_000L      // after loading; and if that never ends (ms)
        private const val DENSITY = 300       // 1920 pixels are 1024 of a page's units: three videos in a row on YouTube
        fun site(url: String?) = url?.let { android.net.Uri.parse(it).host }?.removePrefix("www.") ?: ""
    }
}
