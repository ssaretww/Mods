package com.watch.shorts

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/** Управление встроенным плеером YouTube (пауза / продолжить). */
class EmbedController {
    @Volatile
    var webView: WebView? = null

    fun pause() {
        webView?.evaluateJavascript("pv()", null)
    }

    fun play() {
        webView?.evaluateJavascript("plv()", null)
    }

    fun setZoom(level: Float) {
        webView?.evaluateJavascript("sz($level)", null)
    }
}

private class EmbedBridge(
    private val onPlayingCb: () -> Unit,
    private val onErrorCb: (Int) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onPlaying() {
        main.post { onPlayingCb() }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        main.post { onErrorCb(code) }
    }
}

private const val EMBED_HTML = """<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<style>
html,body{margin:0;padding:0;height:100%;background:#000;overflow:hidden}
#p{position:absolute;top:0;left:0;width:100%;height:100%;border:0;transform-origin:50% 85%;transform:scale(1.3)}
</style></head>
<body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var player=null;
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{
    width:'100%',height:'100%',videoId:'__VID__',
    playerVars:{autoplay:1,controls:0,playsinline:1,rel:0,modestbranding:1,fs:0,
      iv_load_policy:3,disablekb:1,cc_load_policy:1,cc_lang_pref:'ru',hl:'ru',origin:'https://www.youtube.com'},
    events:{
      onReady:function(e){
        e.target.playVideo();
        try{
          e.target.loadModule('captions');
          e.target.setOption('captions','track',{'translationLanguage':'ru'});
          e.target.setOption('captions','fontSize',2);
        }catch(x){}
      },
      onStateChange:function(e){
        if(e.data===1){Android.onPlaying();}
        if(e.data===0){player.seekTo(0);player.playVideo();}
      },
      onError:function(e){Android.onError(e.data);}
    }
  });
}
function sz(s){document.getElementById("p").style.transform="scale("+s+")";}
function pv(){if(player&&player.pauseVideo){player.pauseVideo();}}
function plv(){if(player&&player.playVideo){player.playVideo();}}
</script></body></html>"""

/**
 * Запасной вариант: официальный встроенный плеер YouTube в WebView.
 * Не зависит от получения прямой ссылки на поток.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbedPlayer(
    videoId: String,
    controller: EmbedController,
    onPlaying: () -> Unit,
    onError: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val safeId = remember(videoId) { videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' } }

    val view: WebView? = remember(safeId) {
        runCatching {
            WebView(context).apply {
                setBackgroundColor(AColor.BLACK)
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.userAgentString = OkHttpDownloader.MWEB_USER_AGENT
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                addJavascriptInterface(EmbedBridge(onPlaying, onError), "Android")
                loadDataWithBaseURL(
                    "https://www.youtube.com/",
                    EMBED_HTML.replace("__VID__", safeId),
                    "text/html",
                    "utf-8",
                    null
                )
            }
        }.getOrNull()
    }

    if (view == null) {
        LaunchedEffect(safeId) { onError(-1) }
    } else {
        DisposableEffect(view) {
            controller.webView = view
            onDispose {
                if (controller.webView === view) controller.webView = null
                runCatching {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.destroy()
                }
            }
        }
        AndroidView(factory = { view }, modifier = modifier)
    }
}
