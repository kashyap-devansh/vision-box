package io.github.kashyapdevansh.swapnaut.web

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Field
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.PageTouch
import org.json.JSONObject
import org.json.JSONTokener

/* A real website, on a display that exists only as a picture for our window (Chromium's documented way: video keeps working).
   Pinches come in as touches. Everything here on the main thread. */
class WebPage(private val activity: Activity, private val w: Int, private val h: Int, private val home: String, private val start: String, private var desktop: Boolean, private val letters: Int, private val out: Out) : Page {
    interface Out {
        fun info(title: String, site: String, loading: Boolean)
        fun sign(url: String, icon: Bitmap)
        /** It wants to keep a file on the phone, or have one. False: not now. */
        fun download(url: String, agent: String, about: String?, kind: String?, size: Long)
        fun choose(params: WebChromeClient.FileChooserParams, chosen: ValueCallback<Array<Uri>>): Boolean
        /** The text box in use, after n edits; null: none any more. tapped: the user just touched it. */
        fun field(f: Field?, n: Int, tapped: Boolean)
        /** A video large enough to be watched is running, or has stopped. */
        fun playing(on: Boolean)
        /** There's no place to draw it. */
        fun nowhere()
    }
    private var display: VirtualDisplay? = null
    private var show: Screen? = null
    private var downAt = 0L
    private var title = ""; private var site = ""; private var loading = true
    private fun tell() = out.info(title, site, loading)

    /** Where to draw. Null: nowhere for now; the page goes on, and shows itself on the next one. */
    override fun attach(surface: Surface?) {
        val d = display
        if (d != null) { d.surface = surface; return }
        if (surface == null) return
        val made = activity.getSystemService(DisplayManager::class.java).createVirtualDisplay("Swapnaut page", w, h, DENSITY, surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        if (made == null) { Log.w(TAG, "No virtual display"); loading = false; tell(); out.nowhere(); return }
        display = made
        show = Screen(activity, made.display).also { it.show(); it.open(start) }
        if (!asleep) look()
    }

    override fun touch(a: PageTouch.Action, x: Double, y: Double, time: Long) {
        val s = show ?: return
        if (a == PageTouch.Action.DOWN) downAt = time
        val what = when (a) { PageTouch.Action.DOWN -> MotionEvent.ACTION_DOWN; PageTouch.Action.MOVE -> MotionEvent.ACTION_MOVE; PageTouch.Action.UP -> MotionEvent.ACTION_UP; PageTouch.Action.CANCEL -> MotionEvent.ACTION_CANCEL }
        val e = MotionEvent.obtain(downAt, time, what, x.toFloat(), y.toFloat(), 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        s.window?.decorView?.dispatchTouchEvent(e)
        e.recycle()
        if (a == PageTouch.Action.DOWN) slid = false else if (a == PageTouch.Action.MOVE) slid = true
        if (a == PageTouch.Action.UP && !slid) { main.removeCallbacksAndMessages(null); for (wait in AFTER_TAP) main.postDelayed({ if (!answered) ask(true) }, wait); answered = false; if (typing) watch() }
    }

    // Typing. Whether a text box is in use the browser knows, for every part of the page. Our own keyboard sends the letters
    // through the page's own editing, as Android's would: so Hindi and undo work. No page gets a way into the app: we ask, it answers
    private val main = Handler(Looper.getMainLooper())
    private var slid = false; private var answered = true; private var typing = false; private var sent = 0; private var blind = 0
    private fun ask(tapped: Boolean) {
        val v = show?.web ?: return
        if (!v.onCheckIsTextEditor()) { if (typing && !tapped) { typing = false; out.field(null, sent, false) }; return }
        if (tapped) { answered = true; if (!typing) { sent = 0; blind = 0 } }
        run(v, 0, "", tapped)
    }
    private fun run(v: WebView, away: Int, text: String, tapped: Boolean) {
        val n = sent
        v.evaluateJavascript(EDIT + "($away,${JSONObject.quote(text)})") { r ->
            if (show?.web !== v) return@evaluateJavascript
            val o = try { JSONTokener(r ?: "").nextValue() as? JSONObject } catch (_: org.json.JSONException) { null } ?: return@evaluateJavascript
            // (a box in a part of the page from another website: nobody may look into it, so it's treated like a password)
            val f = if (o.has("frame")) { if (away > 0 || text.isNotEmpty()) byKeys(v, away, text); Field("\u2022".repeat(blind), "", true) }
                else Field(if (o.optBoolean("p")) "\u2022".repeat(o.optInt("n").coerceIn(0, 200)) else o.optString("b"), if (o.optBoolean("p")) "" else o.optString("a"), o.optBoolean("p"), GO[o.optString("g")] ?: Field.Go.GO)
            if (tapped && !typing) { typing = true; watch() }
            if (typing) out.field(f, n, tapped)
        }
    }
    private fun watch() { main.postDelayed({ if (typing) { ask(false); watch() } }, LOOK) }
    private fun byKeys(v: WebView, away: Int, text: String) {
        repeat(away) { key(v, KeyEvent.KEYCODE_DEL) }; blind = maxOf(0, blind - away) + text.length
        KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())?.forEach { v.dispatchKeyEvent(it) }
    }
    private fun key(v: WebView, code: Int) { val t = SystemClock.uptimeMillis(); v.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); v.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0)) }
    override fun type(e: Keyboard.Edit, n: Int) { sent = n; show?.web?.let { run(it, e.away, e.text, false) } }
    /** After all that was typed. */
    override fun enter() { val v = show?.web ?: return; v.evaluateJavascript("0") { if (show?.web === v) key(v, KeyEvent.KEYCODE_ENTER) } }
    /** The keyboard is gone. leave: the box too. */
    override fun typed(leave: Boolean) { typing = false; answered = true; main.removeCallbacksAndMessages(null); if (leave) show?.web?.evaluateJavascript("document.activeElement&&document.activeElement.blur()", null) }

    // Does a video play? The page is asked once a second. (Small ones, and those without sound in a list of videos, don't count.)
    private val eyes = Handler(Looper.getMainLooper()); private var plays = false
    private fun plays(on: Boolean) { if (on != plays) { plays = on; out.playing(on) } }
    private fun look() {
        eyes.removeCallbacksAndMessages(null); val s = show ?: return; val v = s.web ?: return
        // (full screen from a part of the page that's another website: it can't be asked, but it can be heard)
        v.evaluateJavascript(PLAYS) { r -> if (show?.web === v && !still) plays(r == "1" || s.isFull && activity.getSystemService(AudioManager::class.java).isMusicActive) }
        clear(v); eyes.postDelayed(::look, 1000)
    }
    private var see = 0.0; private var was = 0.0
    override fun glass(see: Double) { this.see = see; clear(show?.web) }
    /** The page's own script looks after it from then on; asked again now and then, for a new page. */
    private fun clear(v: WebView?) { if (v == null || see == 0.0 && was == 0.0) return; was = see; v.evaluateJavascript("$GLASS($see)", null) }
    private var still = false
    private fun rest() { still = true; eyes.removeCallbacksAndMessages(null); plays(false) }

    /** Where it is now, for the next time. */
    override val url get() = show?.web?.url?.takeIf { it.startsWith("https://") } ?: if (halted) home else start
    override val name get() = title
    override fun back() { show?.back() }
    override fun hold(on: Boolean) { show?.web?.evaluateJavascript(if (on) HOLD else GO_ON, null) }
    override fun reload() { show?.web?.reload() }
    val large get() = desktop
    /** As a computer would see it, or a phone. */
    fun asDesktop(on: Boolean) { desktop = on; show?.web?.let { agent(it); it.loadUrl(url) } }
    /** Larger letters, but not where lines have a fixed height: YouTube would cut off the second line of a video's name. */
    private fun fitLetters(v: WebView, url: String) { val n = if (TIGHT.any { val s = site(url); s == it || s.endsWith(".$it") }) 100 else letters; if (v.settings.textZoom != n) v.settings.textZoom = n }
    private fun agent(v: WebView) {
        v.settings.userAgentString = null      // (its own one again)
        val version = Regex("Chrome/[0-9.]+").find(v.settings.userAgentString ?: "")?.value
        if (desktop && version != null) v.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $version Safari/537.36"
        fitLetters(v, v.url ?: start); v.settings.useWideViewPort = desktop; v.settings.loadWithOverviewMode = desktop
    }
    fun home() { show?.open(home) }
    private var halted = false
    /** Empty and still, until forget(). */
    fun halt() { halted = true; show?.web?.let { it.stopLoading(); it.loadUrl("about:blank") } }
    /** All it remembers is gone: it begins again. */
    fun forget() { forgetting = true; halted = true; show?.web?.let { it.stopLoading(); it.clearCache(true); it.loadUrl(home) } }
    private var forgetting = false
    override fun pause() { rest(); show?.web?.onPause() }
    override fun resume() { asleep = false; still = false; show?.web?.onResume(); look() }
    /** Not used now: it stands still. But first it may load and draw itself once, or its window would be black. */
    override fun sleep() { asleep = true; if (drawn) pause() else show?.web?.onResume() }
    private var asleep = false; private var drawn = false
    private fun drawnSoon(v: WebView, wait: Long) { v.postDelayed({ if (show?.web === v && !drawn) { drawn = true; if (asleep) pause() } }, wait) }
    override fun close() { main.removeCallbacksAndMessages(null); eyes.removeCallbacksAndMessages(null); typing = false; show?.end(); show = null; display?.release(); display = null }

    private inner class Screen(context: Context, d: Display) : Presentation(context, d) {
        private lateinit var box: FrameLayout
        var web: WebView? = null; private set
        val isFull get() = full != null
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
                // (its window can't have the focus, but it's to behave as if: only so a text box knows it's in use)
                v.requestFocus(); v.onWindowFocusChanged(true)
            }
        }

        fun open(url: String) { web?.let { it.loadUrl(url); drawnSoon(it, AT_MOST) } }
        fun back() { if (full != null) leaveFull() else web?.run { if (canGoBack()) goBack() else if (url != null && url != home) loadUrl(home) } }
        fun end() { leaveFull(); web?.let { box.removeView(it); it.destroy() }; web = null; dismiss() }

        private fun leaveFull() { val f = full ?: return; full = null; box.removeView(f); web?.visibility = View.VISIBLE; fullDone?.onCustomViewHidden(); fullDone = null }

        private var goneAt = 0L
        /** In place of a page that won't stay: why, and a way to try again. Home and Close are on the window as always. */
        private fun excuse(v: WebView, url: String) {
            fun safe(s: String) = android.text.TextUtils.htmlEncode(s)
            loading = false; title = context.getString(R.string.page_gone); tell()
            v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><body style='margin:0;height:100vh;display:flex;flex-direction:column;align-items:center;justify-content:center;background:#16161c;color:#f2f2f2;font:20px sans-serif;text-align:center'><p style='max-width:30em'>${safe(context.getString(R.string.page_gone_why, site(url).ifEmpty { url.take(40) }))}</p><a href='${safe(url)}' style='padding:.8em 2em;border-radius:2em;background:#f2f2f2;color:#16161c;text-decoration:none'>${safe(context.getString(R.string.page_again))}</a>", "text/html", "utf-8", null); drawnSoon(v, PAINTS)
        }

        private val client = object : WebViewClient() {
            /** Only websites. Links into other apps go nowhere; an unprotected address is asked for the protected way. */
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "https") return false
                if (u.scheme == "http" && r.isForMainFrame) v.loadUrl(u.buildUpon().scheme("https").build().toString())
                return true
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String?, isReload: Boolean) { fitLetters(v, url ?: start); val s = site(url); if (s != site) title = ""; site = s; tell() }
            override fun onPageCommitVisible(v: WebView, url: String?) = clear(v)
            override fun onPageFinished(v: WebView, url: String?) { if (forgetting && url?.startsWith("https://") == true) { forgetting = false; v.clearHistory() } }
            /** The page crashed. Without this the whole app would go with it. */
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "Page gone, crashed: ${d.didCrash()}")
                val url = v.url ?: home
                leaveFull(); box.removeView(v); v.destroy(); make()
                // (once it's tried again by itself; a page that ends its own browser each time would do so for ever)
                val now = SystemClock.elapsedRealtime(); val again = goneAt == 0L || now - goneAt > 60_000; goneAt = now; if (again) open(url) else web?.let { excuse(it, url) }
                return true
            }
        }

        private val chrome = object : WebChromeClient() {
            override fun onShowCustomView(v: View, done: CustomViewCallback) {
                if (full != null) { done.onCustomViewHidden(); return }
                full = v; fullDone = done; web?.visibility = View.INVISIBLE; box.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
            }
            /** Copy-protected music: Spotify plays no whole songs without it. Nothing else, and nobody else. */
            override fun onPermissionRequest(r: PermissionRequest) { val p = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID; if (p in r.resources && r.origin.scheme == "https" && r.origin.host == "open.spotify.com") r.grant(arrayOf(p)) else r.deny() }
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
        private val AFTER_TAP = longArrayOf(90, 250, 600, 1200); private const val LOOK = 400L
        private val GO = mapOf("search" to Field.Go.SEARCH, "send" to Field.Go.SEND, "next" to Field.Go.NEXT, "done" to Field.Go.DONE, "enter" to Field.Go.ENTER)
        /** Letters away, letters in, and what's in the box then: b before the caret, a after it. Of a password only its length. */
        private const val EDIT = """(function(del,add){var d=document,e=d.activeElement;
            for(;;){if(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;
              else if(e&&(e.tagName=='IFRAME'||e.tagName=='FRAME')){var i=null;try{i=e.contentDocument}catch(x){}if(!i)return{frame:1};d=i;e=i.activeElement}else break}
            while(del-->0)d.execCommand('delete');if(add)d.execCommand('insertText',false,add);
            if(!e)return{b:'',a:''};var g=(e.enterKeyHint||'').toLowerCase();
            if(e.tagName=='INPUT'||e.tagName=='TEXTAREA'){var v=e.value||'',s=null;try{s=e.selectionStart}catch(x){}if(s==null)s=v.length;
              if(e.type=='password'||/password|cc-/.test(e.autocomplete||''))return{p:true,n:v.length,g:g};
              if(!g)g=e.tagName=='TEXTAREA'&&!/search/.test(e.getAttribute('role')||'')&&e.name!='q'?'enter':e.type=='search'||/^(q|query|search.*)$/i.test(e.name||'')||e.closest('[role=search]')?'search':'go';
              return{b:v.slice(Math.max(0,s-200),s),a:v.slice(s,s+60),g:g}}
            var b='',a='';try{var q=(e.getRootNode().getSelection?e.getRootNode():d).getSelection(),r=q.getRangeAt(0),x=r.cloneRange(),y=r.cloneRange();x.selectNodeContents(e);x.setEnd(r.startContainer,r.startOffset);y.selectNodeContents(e);y.setStart(r.endContainer,r.endOffset);b=x.toString().slice(-200);a=y.toString().slice(0,60)}catch(z){}
            return{b:b,a:a,g:g||'enter'}})"""
        /** Plain backgrounds (grey, white, black: one colour, no picture) get a share of magenta, which the drawing takes out again: there you see through. Found by asking what lies at
         *  points all over the page, again after it has changed. Small things of another colour stay solid: buttons; and what's round a video. see 0: as it was. */
        private const val GLASS = """(function(see){var w=window,g=w.__glass;if(g){if(g.see!=see){g.see=see;g.all()}return}if(!see)return;
            g=w.__glass={see:see,done:new Map(),busy:0,at:0};var root=null;
            function read(e){var m=getComputedStyle(e),c=(m.backgroundColor.match(/[\d.]+/g)||[]).map(Number);if(c.length<3||m.backgroundColor.indexOf('rgb')!=0||c.length>3&&c[3]<.8||m.backgroundImage!='none')return -1;
              return Math.max(c[0],c[1],c[2])-Math.min(c[0],c[1],c[2])>36?-1:Math.round(c[0]*.3+c[1]*.59+c[2]*.11)}
            function paint(e,n){var a=Math.round(g.see*255+(1-g.see)*n),b=Math.round((1-g.see)*n);e.style.setProperty('transition','none','important');e.style.setProperty('background-color','rgb('+a+','+b+','+a+')','important')}
            function take(e){if(g.done.has(e)||!e.style)return;var n=read(e);if(n<0)return;var r=e.getBoundingClientRect(),W=innerWidth,H=innerHeight,big=r.width*r.height>W*H*.03;if(root===null&&r.width>W*.9&&r.height>H*.5)root=n;
              if(!big&&!(root!==null&&Math.abs(n-root)<10))return;if(r.width<W*.95&&e.querySelector&&e.querySelector('video'))return;
              g.done.set(e,[n,e.style.getPropertyValue('background-color'),e.style.getPropertyPriority('background-color'),e.style.getPropertyValue('transition')]);paint(e,n)}
            function base(){var h=document.documentElement,b=document.body;if(!h||!b||g.done.has(h)||g.done.has(b))return;function none(e){var m=getComputedStyle(e);return m.backgroundImage=='none'&&/^rgba\(.*, 0\)$/.test(m.backgroundColor)}
              if(none(h)&&none(b)){var n=/dark/.test(getComputedStyle(h).colorScheme)&&matchMedia('(prefers-color-scheme: dark)').matches?18:255;root=n;g.done.set(h,[n,'','','']);paint(h,n)}else{take(h);take(b)}}
            function look(){g.busy=0;g.at=Date.now();if(!g.see)return;base();var bars=document.querySelectorAll('header,nav,ytm-mobile-topbar-renderer,[class*=header],[class*=topbar],[class*=navbar]');for(var j=0;j<bars.length&&j<60;j++){var q=bars[j].getBoundingClientRect();if(q.width>innerWidth*.6&&q.top<innerHeight*.3&&q.bottom>0)take(bars[j])}
              for(var y=0;y<11;y++)for(var x=0;x<9;x++){var X=innerWidth*(x+.5)/9,Y=y<5?6+y*22:innerHeight*(y-3.88)/6.4,s=[document];while(s.length){var d=s.pop(),l=d.elementsFromPoint(X,Y);for(var i=l.length-1;i>=0;i--){take(l[i]);if(l[i].shadowRoot&&l[i].shadowRoot!=d)s.push(l[i].shadowRoot)}}}
              g.done.forEach(function(v,e){if(!e.isConnected)g.done.delete(e)})}
            function soon(){if(!g.busy)g.busy=setTimeout(look,Math.max(60,g.at+350-Date.now()))}
            g.all=function(){g.done.forEach(function(v,e){if(g.see)paint(e,v[0]);else{if(v[1])e.style.setProperty('background-color',v[1],v[2]);else e.style.removeProperty('background-color');if(v[3])e.style.setProperty('transition',v[3]);else e.style.removeProperty('transition')}});if(!g.see){g.done.clear();root=null}else soon()};
            new MutationObserver(soon).observe(document,{childList:true,subtree:true,attributes:true,attributeFilter:['class','hidden','open']});addEventListener('scroll',soon,{passive:true,capture:true});look()})"""
        private const val HOLD = "document.querySelectorAll('video,audio').forEach(function(v){if(!v.paused){v.__held=1;v.pause()}})"
        private const val GO_ON = "document.querySelectorAll('video,audio').forEach(function(v){if(v.__held){v.__held=0;v.play()}})"
        private const val PLAYS = """(function(){var a=innerWidth*innerHeight*.2,v=document.querySelectorAll('video');for(var i=0;i<v.length;i++){var e=v[i],r=e.getBoundingClientRect();
            if(!e.paused&&!e.ended&&e.readyState>2&&(!e.muted||document.fullscreenElement)&&r.width*r.height>a)return 1}return 0})()"""
        /** Letters in the box: larger, in %. The page keeps its width, so YouTube keeps its three videos in a row. */
        const val BOX_LETTERS = 125
        private val TIGHT = listOf("youtube.com", "instagram.com")
        private const val DENSITY = 300       // 1920 pixels are 1024 of a page's units: three videos in a row on YouTube
        fun site(url: String?) = url?.let { android.net.Uri.parse(it).host }?.removePrefix("www.") ?: ""
    }
}
