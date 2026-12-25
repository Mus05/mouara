package com.mouara.music.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.mouara.music.App
import com.mouara.music.playback.HdLink
import com.mouara.music.playback.HdPage
import kotlin.math.ceil

/**
 * YouTube's official embedded player in a WebView that moves between the card, fullscreen and the floating window
 * without reloading. YouTube picks the resolution from the size of the page, so the page is always laid out 1920
 * real pixels wide and then scaled to fit.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
class HdWeb private constructor(ctx: Context, id: String, sec: Double) : HdPage {
    val view = WebView(ctx).apply {
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(android.graphics.Color.BLACK)
        isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
        }
        addJavascriptInterface(Bridge(), "Mouara")
        webViewClient = object : WebViewClient() {
            /** The page stays; links ("Watch on YouTube") open outside. */
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                if (!r.isForMainFrame) return false
                if (r.url.scheme == "https") runCatching { App.startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
                return true
            }

            /** Android ended the page's process (memory): carry on in 360p instead of crashing with it. */
            override fun onRenderProcessGone(view: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { HdLink.onError(-1); return true }
        }
        // YouTube asks every app to say who it is through the page's address.
        val css = ceil(1920 / ctx.resources.displayMetrics.density).toInt()
        loadDataWithBaseURL("https://${ctx.packageName}/", hdPage(id, sec, css), "text/html", "utf-8", null)
    }

    /** What the page may tell the app: only names and numbers, nothing can be asked for. */
    private class Bridge {
        private val main = Handler(Looper.getMainLooper())
        @JavascriptInterface fun event(name: String, value: String) {
            val v = value.toDoubleOrNull() ?: return
            main.post {
                when (name) {
                    "ready" -> HdLink.onReady()
                    "state" -> HdLink.onState(v.toInt())
                    "time" -> HdLink.onTime(v)
                    "quality" -> HdLink.onQuality(v.toInt())
                    "error" -> HdLink.onError(v.toInt())
                }
            }
        }
    }

    private fun js(code: String) { view.evaluateJavascript("try{$code}catch(e){}", null) }
    override fun load(id: String, sec: Double) = js("load('${clean(id)}',$sec)")
    override fun play() = js("p.playVideo()")
    override fun pause() = js("p.pauseVideo()")
    override fun seek(sec: Double) = js("p.seekTo($sec,true)")
    override fun sound(on: Boolean) = js(if (on) "p.unMute();p.setVolume(100)" else "p.mute()")
    override fun rate(r: Float) = js("p.setPlaybackRate($r)")
    override fun close() {
        (view.parent as? ViewGroup)?.removeView(view)
        view.loadUrl("about:blank"); view.destroy()
        if (current === this) current = null
    }

    companion object {
        /** The page now open, for whichever place shows the video. */
        var current: HdWeb? = null
            private set

        fun install() { HdLink.open = { id, sec -> HdWeb(App.ctx, id, sec).also { current = it } } }

        internal fun clean(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

        internal fun hdPage(id: String, sec: Double, cssWidth: Int): String = """<!doctype html><html><head><meta name="viewport" content="width=$cssWidth">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style></head><body><div id="p"></div><script>
var p,Q={hd2160:2160,hd1440:1440,hd1080:1080,hd720:720,large:480,medium:360,small:240,tiny:144};
function tell(n,v){try{Mouara.event(n,String(v))}catch(e){}}
function load(id,s){p.mute();p.loadVideoById({videoId:id,startSeconds:s})}
function onYouTubeIframeAPIReady(){p=new YT.Player('p',{width:'100%',height:'100%',videoId:'${clean(id)}',
playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,playsinline:1,rel:0,fs:0,iv_load_policy:3,start:${sec.toInt()},origin:location.origin},
events:{onReady:function(e){tell('ready',1);p.mute();p.playVideo()},onStateChange:function(e){tell('state',e.data)},
onPlaybackQualityChange:function(e){tell('quality',Q[e.data]||0)},onError:function(e){tell('error',e.data)}}});
setInterval(function(){if(p&&p.getCurrentTime&&p.getPlayerState){tell('time',p.getPlayerState()==1?p.getCurrentTime():0)}},250)}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""
    }
}
