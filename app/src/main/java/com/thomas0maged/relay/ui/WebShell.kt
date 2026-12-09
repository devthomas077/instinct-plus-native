package com.thomas0maged.relay.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.net.URI

/** True when [url] points at the same host as [base] — those stay inside the shell. */
fun sameRelayHost(url: String, base: String): Boolean {
    fun host(u: String): String = try {
        URI(u).host?.lowercase().orEmpty()
    } catch (e: Exception) {
        ""
    }
    val a = host(url)
    val b = host(base)
    return a.isNotEmpty() && b.isNotEmpty() && a == b
}

/**
 * Web shell: the worker page inside the native app.
 * Session cookies live in the WebView's own cookie store and are flushed on pause,
 * back walks the page history first, and the activity keeps the view alive across rotation
 * (MainActivity declares orientation|screenSize|keyboardHidden|uiMode in configChanges).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebShell(url: String, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val pendingFile = remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pageError = remember { mutableStateOf("") }

    val fileChooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = pendingFile.value
        pendingFile.value = null
        cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
    }

    // Debug builds only: it lets `chrome://inspect` see this page, which is how a blank frame gets
    // a reason instead of a theory.
    if (com.thomas0maged.relay.BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)

    val web = remember {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = true
            val cookieJar = CookieManager.getInstance()
            cookieJar.setAcceptCookie(true)
            cookieJar.setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val target = request.url
                    if (sameRelayHost(target.toString(), url)) return false
                    return try {
                        view.context.startActivity(
                            Intent(Intent.ACTION_VIEW, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        true
                    } catch (e: ActivityNotFoundException) {
                        false
                    }
                }

                override fun onPageFinished(view: WebView, u: String?) {
                    pageError.value = ""
                    CookieManager.getInstance().flush()
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (!request.isForMainFrame) return
                    val why = (error.description?.toString().orEmpty()) + " (" + error.errorCode + ") " + request.url
                    android.util.Log.w("I+", "web main frame failed: " + why)
                    pageError.value = why
                }

                /**
                 * A page that answers 401/403 loads "successfully" as an error page or as nothing,
                 * and a page whose headers forbid embedding comes back blank with a 200. Both look
                 * like a broken app, so the status and the console are logged by name instead of
                 * being guessed at later from a white rectangle.
                 */
                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (!request.isForMainFrame) return
                    val why = "HTTP " + response.statusCode + " " + (response.reasonPhrase ?: "") + " — " + request.url
                    android.util.Log.w("I+", "web main frame answered: " + why)
                    pageError.value = why
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage?): Boolean {
                    if (m != null) android.util.Log.i("I+", "web console " + m.messageLevel() + ": " + m.message() + " @" + m.sourceId() + ":" + m.lineNumber())
                    return true
                }

                override fun onShowFileChooser(
                    view: WebView?,
                    callback: ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?
                ): Boolean {
                    pendingFile.value?.onReceiveValue(null)
                    val intent = try {
                        params?.createIntent()
                    } catch (e: Exception) {
                        null
                    }
                    if (intent == null) {
                        pendingFile.value = null
                        return false
                    }
                    pendingFile.value = callback
                    return try {
                        fileChooser.launch(intent)
                        true
                    } catch (e: Exception) {
                        pendingFile.value = null
                        false
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    val r = request ?: return
                    val wantsMic = r.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    val allowed = wantsMic &&
                        ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (allowed) {
                        r.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else {
                        r.deny()
                    }
                }
            }
            loadUrl(url)
        }
    }

    BackHandler {
        if (web.canGoBack()) web.goBack() else onExit()
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, web) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> web.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    CookieManager.getInstance().flush()
                    web.onPause()
                }
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            web.stopLoading()
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Bg)) {
        AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
        val err = pageError.value
        if (err.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Bg)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text("الصفحة مفتحتش", color = TextMain, fontSize = 17.sp)
                Text(err, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                TextButton(onClick = { pageError.value = ""; web.reload() }) {
                    Text("إعادة المحاولة", color = Accent)
                }
            }
        }
        TextButton(
            onClick = { onExit() },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp)
                .background(Surface2.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
        ) {
            Text("‹ التطبيق", color = Accent, fontSize = 12.sp)
        }
    }
}
