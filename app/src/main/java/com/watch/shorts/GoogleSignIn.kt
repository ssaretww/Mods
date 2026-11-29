package com.watch.shorts

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Text
import kotlinx.coroutines.delay

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&hl=ru" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2F"

/** Простой вход через аккаунт Google (страница входа Google в WebView). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleSignInOverlay(
    isSignedIn: Boolean,
    onSignedIn: () -> Unit,
    onSignedOut: () -> Unit,
    onDismiss: () -> Unit
) {
    if (isSignedIn) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF50B0C0E))
                .padding(horizontal = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Вы вошли в Google",
                    color = Color.White,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Лента берётся из вашего аккаунта YouTube",
                    color = Color.Gray,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onSignedOut,
                    colors = ButtonDefaults.primaryButtonColors(backgroundColor = Color(0xFFDA2222)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                ) {
                    Text(text = "Выйти", fontSize = 10.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                ) {
                    Text(text = "Закрыть", fontSize = 10.sp)
                }
            }
        }
    } else {
        val context = LocalContext.current
        val webView: WebView? = remember {
            runCatching {
                val wv = WebView(context)
                wv.setBackgroundColor(android.graphics.Color.WHITE)
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.settings.userAgentString = OkHttpDownloader.MWEB_USER_AGENT
                runCatching {
                    // чтобы Google не считал вход «небезопасным встроенным браузером»
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                        WebSettingsCompat.setRequestedWithHeaderOriginAllowList(wv.settings, emptySet())
                    }
                }
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(wv, true)
                wv.webChromeClient = WebChromeClient()
                wv.webViewClient = WebViewClient()
                wv.loadUrl(LOGIN_URL)
                wv
            }.getOrNull()
        }

        LaunchedEffect(Unit) {
            while (true) {
                delay(1000)
                if (GoogleAccount.isSignedIn()) {
                    runCatching { CookieManager.getInstance().flush() }
                    onSignedIn()
                    break
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
        ) {
            if (webView != null) {
                AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    text = "Вход недоступен: на часах нет WebView",
                    color = Color.Black,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .clickable { onDismiss() }
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "✕ Закрыть", color = Color.White, fontSize = 10.sp)
            }
        }
    }
}
