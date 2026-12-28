package ml.puredark.hviewer.http

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.google.gson.JsonParser
import java.io.File
import java.util.concurrent.TimeUnit
import ml.puredark.hviewer.R
import ml.puredark.hviewer.configs.ImagePipelineConfigBuilder
import ml.puredark.hviewer.helpers.WebViewHelper
import ml.puredark.hviewer.ui.fragments.SettingFragment
import ml.puredark.hviewer.utils.SharedPreferencesUtil
import ml.puredark.hviewer.warp.WarpAwaitInterceptor
import ml.puredark.hviewer.warp.WarpProxySelector
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

/**
 * Compose 图片走 Coil；给它配与 Fresco 相同的 OkHttp：
 * WARP/VLESS 代理选择器、等待拦截器、HttpDns、站点 Cookie/Referer 头，
 * 磁盘缓存上限跟随设置里的「缓存上限」。
 */
object CoilSetup {

    fun init(context: Context) {
        SingletonImageLoader.setSafe { ctx -> build(ctx) }
    }

    private fun build(context: Context): ImageLoader {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(WarpAwaitInterceptor.INSTANCE)
            .addInterceptor(headerInterceptor(context))
            .proxySelector(WarpProxySelector.INSTANCE)
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .dns(HttpDns())
            .build()

        val cacheMb = (SharedPreferencesUtil.getData(
            context, SettingFragment.KEY_PREF_CACHE_SIZE, 300
        ) as? Int) ?: 300
        val cacheDir = File(ImagePipelineConfigBuilder.getDiskCacheDir(context), "coil_image_cache")

        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { client }))
                add(GifDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.toOkioPath())
                    .maxSizeBytes(cacheMb.toLong() * 1024L * 1024L)
                    .build()
            }
            .build()
    }

    /** 注入 UA + 已注册的站点头（Cookie/Referer）；无注册时回退 WebView Cookie。 */
    private fun headerInterceptor(context: Context): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val builder = request.newBuilder()
        if (request.header("User-Agent") == null) {
            builder.header("User-Agent", context.resources.getString(R.string.UA))
        }
        var hasCookie = request.header("Cookie") != null
        var hasReferer = request.header("Referer") != null
        try {
            val headerStr = MyOkHttpNetworkFetcher.headers[Uri.parse(request.url.toString())]
            if (!headerStr.isNullOrEmpty()) {
                val obj = JsonParser().parse(headerStr).asJsonObject
                for ((key, value) in obj.entrySet()) {
                    val v = try { value.asString } catch (e: Exception) { null }
                    if (!v.isNullOrEmpty() && request.header(key) == null) {
                        builder.header(key, v)
                        if (key.equals("Cookie", ignoreCase = true)) hasCookie = true
                        if (key.equals("Referer", ignoreCase = true)) hasReferer = true
                    }
                }
            }
        } catch (e: Exception) {
            // 头解析失败不影响加载
        }
        // Compose AsyncImage never registers per-image headers, so anti-hotlink
        // CDNs get no Referer and 403 (i.pximg.net is the classic case: Pixiv
        // covers/gallery all blank). Fill in the site referer by image host.
        val host = request.url.host
        if (!hasReferer) {
            val referer = when {
                host == "pximg.net" || host.endsWith(".pximg.net") -> "https://www.pixiv.net/"
                host == "donmai.us" || host.endsWith(".donmai.us") -> "https://danbooru.donmai.us/"
                else -> null
            }
            if (referer != null) builder.header("Referer", referer)
        }
        // WebView holds the freshest login session; merge it over any
        // registered (possibly pre-login anonymous) cookie, per name.
        var cookieHeader = builder.build().header("Cookie")
        try {
            val cm = CookieManager.getInstance()
            val web = cm.getCookie(request.url.toString())
            if (!web.isNullOrEmpty()) {
                cookieHeader = HViewerHttpClient.mergeCookies(cookieHeader, web)
            }
            // Danbooru's cf_clearance is earned on danbooru.donmai.us but
            // images are served from cdn.donmai.us; share the session cookies
            // with the image host as well.
            if (host == "donmai.us" || host.endsWith(".donmai.us")) {
                val siteCookies = cm.getCookie("https://danbooru.donmai.us/")
                if (!siteCookies.isNullOrEmpty()) {
                    cookieHeader = HViewerHttpClient.mergeCookies(cookieHeader, siteCookies)
                }
            }
            if (!cookieHeader.isNullOrEmpty()) builder.header("Cookie", cookieHeader)
        } catch (e: Exception) {
            // WebView 未初始化时忽略
        }
        // Same rule as HViewerHttpClient.cookieSyncInterceptor: cf_clearance
        // is bound to the UA that solved the challenge in the login WebView.
        // Replaying it with the desktop rule UA gets challenged again (403).
        if (!cookieHeader.isNullOrEmpty() && cookieHeader.contains("cf_clearance=")) {
            val webUa = WebViewHelper.browserUserAgent(context)
            if (!webUa.isNullOrEmpty()) builder.header("User-Agent", webUa)
        }
        chain.proceed(builder.build())
    }
}
