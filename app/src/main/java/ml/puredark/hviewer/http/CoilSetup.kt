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
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

/**
 * Compose 图片走 Coil；复用 HViewerHttpClient 共享的连接池、Dispatcher、
 * Dns 与 WARP/VLESS 代理选择器，并在重定向每一跳注入站点头与 Cookie。
 */
object CoilSetup {

    @Volatile
    private var sharedImageClient: OkHttpClient? = null

    fun init(context: Context) {
        SingletonImageLoader.setSafe { ctx -> build(ctx) }
    }

    /** 共享的图片 OkHttpClient（供 Coil 与 ImageLoader.fetchImageBytes 共同复用）。 */
    @JvmStatic
    fun getImageClient(context: Context): OkHttpClient {
        sharedImageClient?.let { return it }
        return synchronized(this) {
            sharedImageClient ?: run {
                val appCtx = context.applicationContext ?: context
                val defaultUa = appCtx.resources.getString(R.string.UA)
                HViewerHttpClient.newSharedClientBuilder()
                    .addInterceptor(initialHeaderInterceptor(defaultUa))
                    .addInterceptor(ml.puredark.hviewer.helpers.AppLog.httpInterceptor("img"))
                    .addNetworkInterceptor(perHopHeaderNetworkInterceptor(appCtx, defaultUa))
                    .retryOnConnectionFailure(true)
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .build()
                    .also { sharedImageClient = it }
            }
        }
    }

    private fun build(context: Context): ImageLoader {
        val client = getImageClient(context)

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

    /** 应用层注入显式头与默认 UA（先于 BridgeInterceptor 防止被 OkHttp 默认 UA 抢占）。 */
    private fun initialHeaderInterceptor(defaultUa: String): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val builder = request.newBuilder()
        if (request.header("User-Agent") == null) {
            builder.header("User-Agent", defaultUa)
        }
        try {
            val headerStr = MyOkHttpNetworkFetcher.getHeaders(Uri.parse(request.url.toString()))
            if (!headerStr.isNullOrEmpty()) {
                val obj = JsonParser.parseString(headerStr).asJsonObject
                for ((key, value) in obj.entrySet()) {
                    val v = try {
                        if (value.isJsonNull) null else value.asString
                    } catch (_: Exception) {
                        null
                    }
                    if (!v.isNullOrEmpty() && request.header(key) == null) {
                        builder.header(key, v)
                    }
                }
            }
        } catch (_: Exception) {
            // 头解析失败不影响加载
        }
        chain.proceed(builder.build())
    }

    /** 网络层按当前跳 host 注入站点头、WebView Cookie 及 cf_clearance UA（覆盖 301/302 CDN 重定向）。 */
    private fun perHopHeaderNetworkInterceptor(context: Context, defaultUa: String): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val builder = request.newBuilder()
        val host = request.url.host
        var cookieHeader = request.header("Cookie")
        val currentUa = request.header("User-Agent")

        for ((name, value) in ImageHeaderRegistry.headersFor(host)) {
            if (name.equals("Cookie", ignoreCase = true)) {
                cookieHeader = HViewerHttpClient.mergeCookies(cookieHeader, value)
            } else if (name.equals("User-Agent", ignoreCase = true)) {
                if (currentUa == null || currentUa == defaultUa) {
                    builder.header("User-Agent", value)
                }
            } else if (request.header(name) == null) {
                builder.header(name, value)
            }
        }
        // WebView holds the freshest login session; merge it over any
        // registered (possibly pre-login anonymous) cookie, per name.
        try {
            val cm = CookieManager.getInstance()
            val web = cm.getCookie(request.url.toString())
            if (!web.isNullOrEmpty()) {
                cookieHeader = HViewerHttpClient.mergeCookies(cookieHeader, web)
            }
            // Generic CDN case: clearance may have been earned on a sibling
            // host (site page) and must follow the image request as well.
            val cf = HViewerHttpClient.cloudflareCookiesForHost(host)
            if (!cf.isNullOrEmpty()) {
                cookieHeader = HViewerHttpClient.mergeCookies(cookieHeader, cf)
            }
        } catch (_: Exception) {
            // WebView 未初始化时忽略
        }
        if (!cookieHeader.isNullOrEmpty()) {
            builder.header("Cookie", cookieHeader)
            // Same rule as HViewerHttpClient.cookieSyncInterceptor: cf_clearance
            // is bound to the UA that solved the challenge in the login WebView.
            // Replaying it with the desktop rule UA gets challenged again (403).
            if (cookieHeader.contains("cf_clearance=")) {
                val webUa = WebViewHelper.browserUserAgent(context)
                if (!webUa.isNullOrEmpty()) builder.header("User-Agent", webUa)
            }
        }
        chain.proceed(builder.build())
    }
}
