package com.frlite.mcd2

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import com.frlite.mcd2.databinding.ActivityMainBinding
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var assetLoader: WebViewAssetLoader
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val assetBase = "https://appassets.androidplatform.net/assets/www/"
    private val homeUrl get() = assetBase + "index.html"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        applyWindowInsets()

        setupWebView()
        setupBackNavigation()

        if (savedInstanceState != null) {
            if (binding.webView.restoreState(savedInstanceState) == null) {
                binding.webView.loadUrl(deepLinkUrl(intent) ?: homeUrl)
            }
        } else {
            binding.webView.loadUrl(deepLinkUrl(intent) ?: homeUrl)
        }
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        binding.webView.apply {
            setBackgroundColor(Color.parseColor("#12100E"))
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mediaPlaybackRequiresUserGesture = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                textZoom = 100
                builtInZoomControls = false
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
                cacheMode = WebSettings.LOAD_DEFAULT
                userAgentString = "$userAgentString MCD2Android/1.0"
            }

            addJavascriptInterface(WebAppBridge(), "AndroidBridge")

            webViewClient = object : WebViewClientCompat() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean = handleUri(request.url)

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    injectHooks()
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceErrorCompat
                ) {
                    if (request.isForMainFrame) {
                        showLoadError()
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    errorResponse: WebResourceResponse
                ) {
                    if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                        showLoadError()
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    binding.progress.progress = newProgress
                    binding.progress.visibility =
                        if (newProgress in 1..99) View.VISIBLE else View.GONE
                }

                override fun onJsAlert(
                    view: WebView,
                    url: String,
                    message: String,
                    result: JsResult
                ): Boolean {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage(message)
                        .setPositiveButton("好") { _, _ -> result.confirm() }
                        .setCancelable(false)
                        .show()
                    return true
                }

                override fun onJsConfirm(
                    view: WebView,
                    url: String,
                    message: String,
                    result: JsResult
                ): Boolean {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage(message)
                        .setPositiveButton("确定") { _, _ -> result.confirm() }
                        .setNegativeButton("取消") { _, _ -> result.cancel() }
                        .setCancelable(false)
                        .show()
                    return true
                }

                override fun onJsPrompt(
                    view: WebView,
                    url: String,
                    message: String,
                    defaultValue: String,
                    result: JsPromptResult
                ): Boolean {
                    val input = EditText(this@MainActivity).apply {
                        setText(defaultValue)
                        setSelection(text.length)
                    }
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage(message)
                        .setView(input)
                        .setPositiveButton("确定") { _, _ -> result.confirm(input.text.toString()) }
                        .setNegativeButton("取消") { _, _ -> result.cancel() }
                        .setOnCancelListener { result.cancel() }
                        .show()
                    return true
                }
            }

            setDownloadListener { url, _, _, mimeType, _ ->
                handleDownload(url, mimeType)
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    private fun handleUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return true
        if ((scheme == "https" || scheme == "http") &&
            uri.host == "appassets.androidplatform.net"
        ) {
            val path = uri.path?.lowercase().orEmpty()
            if (path.endsWith(".xlsx") || path.endsWith(".csv")) {
                handleDownload(uri.toString(), null)
                return true
            }
            return false
        }
        return when (scheme) {
            "http", "https", "mailto", "tel", "sms" -> {
                openExternal(uri)
                true
            }
            "intent" -> {
                openIntentUri(uri)
                true
            }
            else -> true
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            toast("没有可打开该链接的应用")
        } catch (e: Exception) {
            toast("打开链接失败")
        }
    }

    private fun openIntentUri(uri: Uri) {
        try {
            val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            try {
                startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                val fallback = intent.getStringExtra("browser_fallback_url")
                if (!fallback.isNullOrBlank()) {
                    openExternal(Uri.parse(fallback))
                } else {
                    toast("没有可处理该操作的应用")
                }
            }
        } catch (e: Exception) {
            toast("打开链接失败")
        }
    }

    private fun handleDownload(url: String, mimeType: String?) {
        when {
            url.startsWith(assetBase) -> {
                val path = runCatching {
                    URLDecoder.decode(url.removePrefix(assetBase), "UTF-8")
                }.getOrDefault(url.removePrefix(assetBase))
                val assetPath = "www/" + path
                val name = path.substringAfterLast('/').ifBlank { "mcd2-download" }
                saveStream({ assets.open(assetPath) }, name, mimeType)
            }
            url.startsWith("data:") -> {
                saveDataUri(url)
            }
            url.startsWith("blob:") -> {
                saveBlobViaJs(url)
            }
            else -> openExternal(Uri.parse(url))
        }
    }

    private fun saveDataUri(url: String) {
        val comma = url.indexOf(',')
        if (comma < 0) return
        val meta = url.substring(5, comma)
        val payload = url.substring(comma + 1)
        val mime = meta.substringBefore(';').ifBlank { "application/octet-stream" }
        val bytes = runCatching {
            if (meta.contains(";base64")) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                URLDecoder.decode(payload, "UTF-8").toByteArray()
            }
        }.getOrNull() ?: run {
            toast("保存失败")
            return
        }
        saveStream({ ByteArrayInputStream(bytes) }, "mcd2-download", mime)
    }

    private fun saveBlobViaJs(url: String) {
        val escaped = url.replace("\\", "\\\\").replace("'", "\\'")
        binding.webView.evaluateJavascript(
            """
            (function(){
              fetch('$escaped').then(function(r){return r.blob();}).then(function(b){
                var fr=new FileReader();
                fr.onloadend=function(){
                  var s=String(fr.result||''); var i=s.indexOf(',');
                  AndroidBridge.saveBase64(i>=0?s.substring(i+1):s, 'mcd2-download', b.type||'application/octet-stream');
                };
                fr.readAsDataURL(b);
              }).catch(function(){});
            })();
            """.trimIndent(),
            null
        )
    }

    private fun saveStream(open: () -> InputStream, rawName: String, mimeType: String?) {
        ioExecutor.execute {
            val name = safeFileName(rawName, mimeType)
            val mime = effectiveMime(mimeType, name)
            val where = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStoreDownloader.save(this, open, name, mime)
                } else {
                    saveToAppDownloads(open, name)
                }
            }.getOrNull()
            runOnUiThread {
                if (where != null) {
                    toast(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        "已保存到「下载」：$name" else "已保存：$where")
                } else {
                    toast("保存失败，请检查存储空间")
                }
            }
        }
    }

    private fun saveToAppDownloads(open: () -> InputStream, name: String): String {
        val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
        if (!dir.exists()) dir.mkdirs()
        var file = File(dir, name)
        if (file.exists()) {
            val base = name.substringBeforeLast('.', name)
            val ext = name.substringAfterLast('.', "")
            var i = 1
            while (file.exists()) {
                val n = if (ext.isNotEmpty()) "$base ($i).$ext" else "$base ($i)"
                file = File(dir, n)
                i++
            }
        }
        FileOutputStream(file).use { out -> open().use { input -> input.copyTo(out) } }
        return file.absolutePath
    }

    private fun safeFileName(raw: String, mimeType: String?): String {
        var name = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .trim()
        if (name.isEmpty()) name = "mcd2-download"
        if (!name.contains('.')) name += extensionFor(mimeType)
        return name.take(120)
    }

    private fun extensionFor(mimeType: String?): String = when (mimeType?.lowercase()) {
        "application/json" -> ".json"
        "image/png" -> ".png"
        "application/pdf" -> ".pdf"
        "text/csv" -> ".csv"
        "text/plain" -> ".txt"
        else -> ""
    }

    private fun effectiveMime(passed: String?, name: String): String {
        val mime = passed?.trim().orEmpty()
        return if (mime.isEmpty() ||
            mime.equals("application/octet-stream", ignoreCase = true) ||
            mime.equals("binary/octet-stream", ignoreCase = true)
        ) {
            guessMime(name)
        } else {
            mime
        }
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "json" -> "application/json"
            "png" -> "image/png"
            "csv" -> "text/csv"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "md", "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun injectHooks() {
        binding.webView.evaluateJavascript(NATIVE_HOOKS_JS, null)
    }

    private fun showLoadError() {
        val html = """
            <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              html,body{height:100%;margin:0;background:#12100e;color:#efe6d8;
                font:15px/1.8 "Noto Sans SC",system-ui,sans-serif;display:flex;
                align-items:center;justify-content:center;padding:24px;box-sizing:border-box}
              .box{max-width:420px;text-align:center}
              h1{font-size:19px;margin:0 0 10px;color:#ffd75e}
              p{color:#a99f92;margin:6px 0}
              code{color:#6fd3ff;word-break:break-all}
              button{margin-top:18px;padding:10px 22px;border-radius:10px;border:1px solid #3f8fa8;
                background:#20404d;color:#eaf6ff;font-size:15px}
            </style></head><body><div class="box">
              <h1>离线资源未找到</h1>
              <p>应用内置的网页资源没有打包进来。</p>
              <p>请先运行 <code>python3 scripts/sync_site.py</code> 再构建 APK。</p>
              <button onclick="location.href='https://appassets.androidplatform.net/assets/www/index.html'">返回首页</button>
            </div></body></html>
        """.trimIndent()
        binding.webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun deepLinkUrl(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (!data.path.orEmpty().contains("/builder")) return null
        val code = extractShareCode(data)
        val suffix = if (code.isNullOrBlank()) "" else "?c=" + Uri.encode(code)
        return assetBase + "builder/index.html" + suffix
    }

    private fun extractShareCode(uri: Uri): String? {
        uri.getQueryParameter("c")?.takeIf { it.isNotBlank() }?.let { return it }
        val fragment = uri.fragment ?: return null
        fragment.split('&').forEach { part ->
            if (part.startsWith("bd=")) {
                return Uri.decode(part.substring(3)).takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkUrl(intent)?.let { binding.webView.loadUrl(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
        binding.webView.resumeTimers()
    }

    override fun onPause() {
        binding.webView.onPause()
        binding.webView.pauseTimers()
        super.onPause()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        binding.webView.apply {
            stopLoading()
            loadUrl("about:blank")
            removeAllViews()
            destroy()
        }
        super.onDestroy()
    }

    inner class WebAppBridge {

        @JavascriptInterface
        fun copyText(text: String) {
            runOnUiThread {
                val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                manager.setPrimaryClip(ClipData.newPlainText("MCD2", text))
            }
        }

        @JavascriptInterface
        fun shareText(text: String, title: String?) {
            runOnUiThread {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_TITLE, title)
                }
                try {
                    startActivity(Intent.createChooser(send, title ?: "分享"))
                } catch (e: Exception) {
                    toast("分享失败")
                }
            }
        }

        @JavascriptInterface
        fun saveBase64(base64: String, filename: String, mime: String) {
            val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }
                .getOrElse {
                    runOnUiThread { toast("保存失败：文件数据无效") }
                    return
                }
            saveStream({ ByteArrayInputStream(bytes) }, filename, mime)
        }

        @JavascriptInterface
        fun openUrl(url: String) {
            runOnUiThread {
                runCatching { Uri.parse(url) }.getOrNull()?.let { openExternal(it) }
            }
        }

        @JavascriptInterface
        fun toast(message: String) {
            runOnUiThread { this@MainActivity.toast(message) }
        }
    }

    companion object {
        private val NATIVE_HOOKS_JS = """
            (function(){
              if (window.__mcd2NativeHooks) return;
              window.__mcd2NativeHooks = true;

              function saveBlob(blob, name){
                try {
                  var fr = new FileReader();
                  fr.onloadend = function(){
                    var s = String(fr.result || '');
                    var i = s.indexOf(',');
                    AndroidBridge.saveBase64(
                      i >= 0 ? s.substring(i + 1) : s,
                      name || 'mcd2-download',
                      blob.type || 'application/octet-stream'
                    );
                  };
                  fr.readAsDataURL(blob);
                } catch (e) {}
              }

              // 拦截 <a download> 的 blob: 下载（导出 JSON / 分享图 / 探索进度）
              document.addEventListener('click', function(ev){
                var a = ev.target && ev.target.closest ? ev.target.closest('a[download]') : null;
                if (!a) return;
                var href = a.href || '';
                if (href.indexOf('blob:') !== 0) return;
                ev.preventDefault();
                ev.stopPropagation();
                fetch(href)
                  .then(function(r){ return r.blob(); })
                  .then(function(b){ saveBlob(b, a.download); })
                  .catch(function(){});
              }, true);

              // target="_blank" 的外链在 WebView 里可能被忽略，统一交给系统浏览器
              document.addEventListener('click', function(ev){
                var a = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
                if (!a) return;
                var href = a.href || '';
                if (!/^(https?:|mailto:|tel:|sms:)/i.test(href)) return;
                if (href.indexOf('https://appassets.androidplatform.net/') === 0) return;
                ev.preventDefault();
                ev.stopPropagation();
                try { AndroidBridge.openUrl(href); } catch (e) {}
              }, true);

              // 剪贴板走原生实现，避免 WebView 安全上下文限制
              try {
                var clip = {
                  writeText: function(t){
                    try { AndroidBridge.copyText(String(t)); } catch (e) {}
                    return Promise.resolve();
                  },
                  readText: function(){ return Promise.reject(new Error('unsupported')); }
                };
                Object.defineProperty(navigator, 'clipboard', {
                  configurable: true,
                  get: function(){ return clip; }
                });
              } catch (e) {
                try {
                  if (navigator.clipboard) {
                    navigator.clipboard.writeText = function(t){
                      AndroidBridge.copyText(String(t));
                      return Promise.resolve();
                    };
                  }
                } catch (ignore) {}
              }
            })();
        """.trimIndent()
    }
}
