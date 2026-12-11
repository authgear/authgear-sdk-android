package com.oursky.authgear

import android.annotation.TargetApi
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebView.HitTestResult.SRC_ANCHOR_TYPE
import android.webkit.WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.NonNull
import androidx.annotation.Nullable
import androidx.annotation.RequiresApi
import androidx.appcompat.app.ActionBar
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.Insets
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.util.TypedValueCompat
import androidx.core.view.OnApplyWindowInsetsListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature


class WebKitWebViewActivity: AppCompatActivity() {
    companion object {
        private const val MENU_ID_CANCEL = 1
        private const val KEY_OPTIONS = "KEY_OPTIONS"
        private const val KEY_BROADCAST_ACTION = "broadcastAction"
        private const val KEY_WEB_VIEW_STATE = "KEY_WEB_VIEW_STATE"
        private const val TAG_FILE_CHOOSER = 1

        fun createIntent(ctx: Context, broadcastAction: String, options: Options): Intent {
            val intent = Intent(ctx, WebKitWebViewActivity::class.java)
            intent.putExtra(KEY_BROADCAST_ACTION, broadcastAction)
            intent.putExtra(KEY_OPTIONS, options.toBundle())
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }
    }

    private lateinit var mRootFrameLayout: FrameLayout
    private lateinit var mToolbar: Toolbar
    private lateinit var mToolbarFrameLayout: FrameLayout
    private lateinit var mWebView: WebView
    private var mLastSeenInsets: Insets? = null
    private var result: Uri? = null
    private val handles = StartActivityHandles<ValueCallback<Array<Uri>>>()
    internal var mBridge: WebViewBridge? = null

    class Options {
        var url: Uri
        var redirectURI: Uri
        var actionBarBackgroundColor: Int? = null
        var actionBarButtonTintColor: Int? = null
        var wechatRedirectURI: Uri? = null
        var bridgeAllowedOrigins: List<Uri> = emptyList()

        constructor(url: Uri, redirectURI: Uri) {
            this.url = url
            this.redirectURI = redirectURI
        }

        internal constructor(bundle: Bundle) {
            this.url = bundle.getParcelable("url")!!
            this.redirectURI = bundle.getParcelable("redirectURI")!!
            if (bundle.containsKey("actionBarBackgroundColor")) {
                this.actionBarBackgroundColor = bundle.getInt("actionBarBackgroundColor")
            }
            if (bundle.containsKey("actionBarButtonTintColor")) {
                this.actionBarButtonTintColor = bundle.getInt("actionBarButtonTintColor")
            }
            if (bundle.containsKey("wechatRedirectURI")) {
                this.wechatRedirectURI = bundle.getParcelable("wechatRedirectURI")
            }
            this.bridgeAllowedOrigins =
                bundle.getStringArrayList("bridgeAllowedOrigins")?.map { Uri.parse(it) } ?: emptyList()
        }

        fun toBundle(): Bundle {
            val bundle = Bundle()
            bundle.putParcelable("url", this.url)
            bundle.putParcelable("redirectURI", this.redirectURI)
            this.actionBarBackgroundColor?.let {
                bundle.putInt("actionBarBackgroundColor", it)
            }
            this.actionBarButtonTintColor?.let {
                bundle.putInt("actionBarButtonTintColor", it)
            }
            this.wechatRedirectURI?.let {
                bundle.putParcelable("wechatRedirectURI", it)
            }
            bundle.putStringArrayList(
                "bridgeAllowedOrigins",
                ArrayList(this.bridgeAllowedOrigins.map { it.toString() })
            )
            return bundle
        }
    }

    private class MyWebViewClient constructor(private val activity: WebKitWebViewActivity) :
        WebViewClient() {

        companion object {
            private const val USERSCRIPT_USER_SELECT_NONE = "document.documentElement.style.webkitUserSelect='none';document.documentElement.style.userSelect='none';";
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            // onPageStarted is not always called, but when it is called, it is called before
            // onPageFinished.
            // Therefore, we put the edge-to-edge handling here hoping that
            // the safe area insets can be set as soon as possible.
            view?.evaluateJavascript(USERSCRIPT_USER_SELECT_NONE, null);
            activity.handleNonEdgeToEdge()
            activity.handleEdgeToEdge()
            // The top-level page starts loading another page, so the page that sent
            // the pending bridge requests is gone.
            activity.mBridge?.cancelPending()
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            // android.webkit.view does not have WKUserContentController that allows us to inject userscript.
            // onPageFinished will be called for each navigation.
            // So it can be used as a replacement of WKUserContentController to allow us to
            // run a script for every page.
            // The caveat is that the script is run in the main frame only.
            // But we do not actually use iframes so it does not matter.
            view?.evaluateJavascript(USERSCRIPT_USER_SELECT_NONE, null);
            activity.handleNonEdgeToEdge()
            activity.handleEdgeToEdge()
        }

        @TargetApi(Build.VERSION_CODES.N)
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url!!
            if (this.shouldOverrideUrlLoading(uri)) {
                return true
            }
            return super.shouldOverrideUrlLoading(view, request)
        }

        @SuppressWarnings("deprecation")
        override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
            val uri = Uri.parse(url!!)!!
            if (this.shouldOverrideUrlLoading(uri)) {
                return true
            }
            return super.shouldOverrideUrlLoading(view, url)
        }

        private fun shouldOverrideUrlLoading(uri: Uri): Boolean {
            val withoutQuery = this.removeQueryAndFragment(uri)

            // Check redirect_uri
            val redirectURI = this.activity.getOptions().redirectURI
            if (withoutQuery.toString() == redirectURI.toString()) {
                this.activity.result = uri
                this.activity.callSetResult()
                this.activity.finish()
                return true
            }

            // Check wechat_redirect_uri
            val wechatRedirectURI = this.activity.getOptions().wechatRedirectURI
            if (wechatRedirectURI != null) {
                if (withoutQuery.toString() == wechatRedirectURI.toString()) {
                    this.activity.intent.getStringExtra(KEY_BROADCAST_ACTION)?.let { broadcastAction ->
                        val broadcastIntent = Intent(broadcastAction)
                        broadcastIntent.setPackage(this.activity.applicationContext.packageName)
                        broadcastIntent.putExtra(AuthgearCore.KEY_OAUTH_BOARDCAST_TYPE, OAuthBroadcastType.OPEN_WECHAT_REDIRECT_URI.name)
                        broadcastIntent.putExtra(AuthgearCore.KEY_WECHAT_REDIRECT_URI, uri.toString())
                        this.activity.sendBroadcast(broadcastIntent)
                        return true
                    }
                }
            }

            return false;
        }

        private fun removeQueryAndFragment(uri: Uri): Uri {
            return uri.buildUpon().query(null).fragment(null).build()
        }
    }

    private class MyWebChromeClient constructor(private val activity: WebKitWebViewActivity) :
        WebChromeClient() {

        @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            val handle = StartActivityHandle(TAG_FILE_CHOOSER, filePathCallback!!)
            val requestCode = this.activity.handles.push(handle)
            val intent = fileChooserParams!!.createIntent()
            this.activity.startActivityForResult(intent, requestCode)
            return true
        }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?
        ): Boolean {
            if (view == null) return false
            val result = view.hitTestResult
            return when (result.type) {
                SRC_IMAGE_ANCHOR_TYPE -> {
                    // ref: https://pacheco.dev/posts/android/webview-image-anchor/
                    val handler = view.handler
                    val message = handler.obtainMessage()
                    view.requestFocusNodeHref(message)
                    val url = message.data.getString("url") ?: return false
                    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    view.context.startActivity(browserIntent)
                    return false
                }
                SRC_ANCHOR_TYPE -> {
                    val data = result.extra ?: return false
                    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(data))
                    view.context.startActivity(browserIntent)
                    return false
                }
                else -> false
            }
        }
    }

    private fun getActionBarSizeInDp(): Float {
        var actionBarSizeInDp = 44f
        var tv = TypedValue()
        if (this.theme.resolveAttribute(android.R.attr.actionBarSize, tv, true)) {
            val actionBarSizeInPx = TypedValue.complexToDimensionPixelSize(tv.data, this.resources.displayMetrics)
            actionBarSizeInDp = TypedValueCompat.pxToDp(actionBarSizeInPx.toFloat(), this.resources.displayMetrics)
        }
        return actionBarSizeInDp
    }

    private fun applyInsetsToWebView(safeAreaInsets: Insets) {
        val actionBarSizeInDp = this.getActionBarSizeInDp()
        val displayMetrics = this.resources.displayMetrics
        val actionBarSizeInPx = TypedValueCompat.dpToPx(actionBarSizeInDp, displayMetrics)
        val top = TypedValueCompat.pxToDp(safeAreaInsets.top.toFloat() + actionBarSizeInPx, displayMetrics)
        val right = TypedValueCompat.pxToDp(safeAreaInsets.right.toFloat(), displayMetrics)
        val bottom = TypedValueCompat.pxToDp(safeAreaInsets.bottom.toFloat(), displayMetrics)
        val left = TypedValueCompat.pxToDp(safeAreaInsets.left.toFloat(), displayMetrics)

        val safeAreaJs = """
            document.documentElement.style.setProperty('--safe-area-inset-top', '${top}px');
            document.documentElement.style.setProperty('--safe-area-inset-right', '${right}px');
            document.documentElement.style.setProperty('--safe-area-inset-bottom', '${bottom}px');
            document.documentElement.style.setProperty('--safe-area-inset-left', '${left}px');
        """
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            this.mWebView.evaluateJavascript(safeAreaJs, null)
        }
    }

    private fun handleNonEdgeToEdge() {
        // In non edge-to-edge, the insets listener is not called.
        // So we have to apply the insets here.
        val insets = this.mLastSeenInsets ?: Insets.NONE
        this.applyInsetsToWebView(insets)
    }

    private fun handleEdgeToEdge() {
        // In edge-to-edge, we ask the system to invoke the insets listener.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            this.mRootFrameLayout.requestApplyInsets()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        this.mRootFrameLayout = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        this.mToolbarFrameLayout = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val actionBarSizeInDp = this.getActionBarSizeInDp()

        this.mToolbar = Toolbar(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                TypedValueCompat.dpToPx(actionBarSizeInDp, this.context.resources.displayMetrics).toInt()
            )
        }
        setSupportActionBar(this.mToolbar)

        val options = this.getOptions()

        // Do not show title.
        supportActionBar?.setDisplayShowTitleEnabled(false)

        // Configure navigation bar background color.
        options.actionBarBackgroundColor?.let {
            val colorDrawable = ColorDrawable(it)
            supportActionBar?.setBackgroundDrawable(colorDrawable)
            this.mToolbarFrameLayout.setBackgroundDrawable(colorDrawable)
        }

        // Show back button.
        supportActionBar?.displayOptions = ActionBar.DISPLAY_SHOW_HOME or ActionBar.DISPLAY_HOME_AS_UP

        // Configure the back button.
        var backButtonDrawable = getDrawableCompat(R.drawable.ic_arrow_back)
        if (options.actionBarButtonTintColor != null) {
            backButtonDrawable =
                tintDrawable(backButtonDrawable, options.actionBarButtonTintColor!!)
        }
        supportActionBar?.setHomeAsUpIndicator(backButtonDrawable)

        // Configure web view.
        this.mWebView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        this.mWebView.settings.setSupportMultipleWindows(true)
        this.mWebView.settings.domStorageEnabled = true
        this.mWebView.setWebViewClient(MyWebViewClient(this))
        this.mWebView.setWebChromeClient(MyWebChromeClient(this))
        val webSettings: WebSettings = this.mWebView.getSettings()
        webSettings.javaScriptEnabled = true
        // Let pages use passkeys for domains whose assetlinks.json lists this app.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(
                webSettings,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP
            )
        }
        // Let AuthUI on the endpoint's origin, and the origins the app allows, use window.authgearBridge.
        // It must be installed before loadUrl, so that it exists when the page's scripts run.
        this.mBridge = WebViewBridge(this).also {
            it.install(
                this.mWebView,
                listOf(options.url) + options.bridgeAllowedOrigins.filter { origin -> isBridgeAllowedOrigin(origin.toString()) }
            )
        }

        this.mRootFrameLayout.addView(this.mWebView)
        this.mRootFrameLayout.addView(this.mToolbarFrameLayout)
        this.mToolbarFrameLayout.addView(this.mToolbar)
        this.setContentView(this.mRootFrameLayout)

        // The bars are drawn over the page, so use dark icons in light mode.
        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, this.mRootFrameLayout).apply {
            isAppearanceLightStatusBars = !isNightMode
            isAppearanceLightNavigationBars = !isNightMode
        }

        ViewCompat.setOnApplyWindowInsetsListener(this.mRootFrameLayout, object: OnApplyWindowInsetsListener {
            override fun onApplyWindowInsets(
                v: View,
                insets: WindowInsetsCompat
            ): WindowInsetsCompat {
                val safeAreaInsets = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                            WindowInsetsCompat.Type.displayCutout() or
                            WindowInsetsCompat.Type.ime()
                )
                this@WebKitWebViewActivity.mLastSeenInsets = safeAreaInsets

                (mToolbar.layoutParams as ViewGroup.MarginLayoutParams).setMargins(
                    safeAreaInsets.left,
                    safeAreaInsets.top,
                    safeAreaInsets.right,
                    0
                )
                this@WebKitWebViewActivity.applyInsetsToWebView(safeAreaInsets)

                return WindowInsetsCompat.CONSUMED
            }
        })
        this.mRootFrameLayout.post {
            // We want the content view to draw at least once before loading the URL.
            //
            // In non edge-to-edge, the insets listener is never called so mLastSeenInsets is null.
            //
            // In edge-to-edge, the insets listener will be called at least once in the first draw,
            // so by the time onPageStart / onPageFinished is called, mLastSeenInsets is not null.
            if (savedInstanceState == null) {
                this.mWebView.loadUrl(options.url.toString())
            }
        }
    }

    // The activity handles rotation and resizing itself (see AndroidManifest.xml), so that the
    // page and a pending bridge request survive them. The toolbar height depends on the
    // configuration, so it is updated here.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val actionBarSizeInDp = this.getActionBarSizeInDp()
        val displayMetrics = this.resources.displayMetrics
        this.mToolbar.layoutParams = this.mToolbar.layoutParams.apply {
            height = TypedValueCompat.dpToPx(actionBarSizeInDp, displayMetrics).toInt()
        }
        this.applyInsetsToWebView(this.mLastSeenInsets ?: Insets.NONE)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val webViewBundle = Bundle()
        this.mWebView.saveState(webViewBundle)
        outState.putBundle(KEY_WEB_VIEW_STATE, webViewBundle)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        val bundle = savedInstanceState.getBundle(KEY_WEB_VIEW_STATE)
        if (bundle != null) {
            this.mWebView.restoreState(bundle)
        }
    }

    override fun onBackPressed() {
        if (mWebView.canGoBack()) {
            mWebView.goBack()
        } else {
            callSetResult()
            super.onBackPressed()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val options = getOptions()

        // Configure the close button.
        var drawable = getDrawableCompat(R.drawable.ic_close)
        if (options.actionBarButtonTintColor != null) {
            drawable = tintDrawable(drawable, options.actionBarButtonTintColor!!)
        }
        menu.add(Menu.NONE, MENU_ID_CANCEL, Menu.NONE, android.R.string.cancel)
            .setIcon(drawable)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return super.onCreateOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(@NonNull item: MenuItem): Boolean {
        if (item.getItemId() === android.R.id.home) {
            onBackPressed()
            return true
        }
        if (item.getItemId() === MENU_ID_CANCEL) {
            callSetResult()
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, @Nullable data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val handle = handles.pop(requestCode)
            ?: return
        when (handle.tag) {
            TAG_FILE_CHOOSER -> when (resultCode) {
                Activity.RESULT_CANCELED -> handle.value.onReceiveValue(null)
                Activity.RESULT_OK -> if (data != null && data.data != null) {
                    handle.value.onReceiveValue(arrayOf(data.data!!))
                } else {
                    handle.value.onReceiveValue(null)
                }
            }
        }
    }

    private fun getOptions(): Options {
        val bundle: Bundle = this.intent.getParcelableExtra(KEY_OPTIONS)!!
        return Options(bundle)
    }

    private fun callSetResult() {
        if (this.result == null) {
            this.setResult(Activity.RESULT_CANCELED)
        } else {
            val intent = Intent()
            intent.data = this.result
            this.setResult(Activity.RESULT_OK, intent)
        }

        this.intent.getStringExtra(KEY_BROADCAST_ACTION)?.let { broadcastAction ->
            val broadcastIntent = Intent(broadcastAction)
            broadcastIntent.setPackage(this.applicationContext.packageName)
            broadcastIntent.putExtra(AuthgearCore.KEY_OAUTH_BOARDCAST_TYPE, OAuthBroadcastType.REDIRECT_URL.name)
            if (this.result != null) {
                broadcastIntent.putExtra(AuthgearCore.KEY_REDIRECT_URL, this.result.toString())
            }
            this.sendBroadcast(broadcastIntent)
        }
    }

    private fun getDrawableCompat(@DrawableRes id: Int): Drawable {
        // Pass the theme so that the icons' ?attr/colorControlNormal tint resolves.
        return ResourcesCompat.getDrawable(resources, id, theme)!!
    }

    private fun tintDrawable(drawable: Drawable, @ColorInt color: Int): Drawable {
        val newDrawable: Drawable =
            DrawableCompat.wrap(drawable).constantState!!.newDrawable().mutate()
        DrawableCompat.setTint(newDrawable, color)
        return newDrawable
    }
}