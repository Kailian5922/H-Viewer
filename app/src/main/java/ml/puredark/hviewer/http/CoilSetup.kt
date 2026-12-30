package ml.puredark.hviewer.http

import android.content.Context
import android.os.Environment
import android.webkit.CookieManager
import coil3.EventListener
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.CacheStrategy
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import java.io.File
import java.util.concurrent.TimeUnit
import ml.puredark.hviewer.R
import ml.puredark.hviewer.helpers.AppLog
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
@OptIn(ExperimentalCoilApi::class)
object CoilSetup {

    private const val IMAGE_CACHE_CONTROL = "public, max-age=2592000"

    @Volatile
    private var sharedImageClient: OkHttpClient? = null

    fun init(context: Context) {
        SingletonImageLoader.setSafe { ctx -> build(ctx) }
    }

    /** 磁盘缓存根目录（供 Coil、设置页缓存管理与 UpdateManager 共用）。 */
    @JvmStatic
    fun getDiskCacheDir(context: Context): File {
        var cacheDir: File? = null
        if (Environment.MEDIA_MOUNTED == Environment.getExternalStorageState() ||
            !Environment.isExternalStorageRemovable()
        ) {
            cacheDir = context.externalCacheDir
        }
        if (cacheDir == null) {
            cacheDir = context.cacheDir
        }
        return cacheDir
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
        // Coil-only wrapper sharing the exact same Dispatcher/ConnectionPool/Dns/ProxySelector,
        // normalizing restrictive image cache headers so 200 image responses hit disk cache cleanly.
        val coilClient = getImageClient(context).newBuilder()
            .addNetworkInterceptor(coilCacheHeaderNormalizer())
            .build()

        val cacheMb = (SharedPreferencesUtil.getData(
            context, SettingFragment.KEY_PREF_CACHE_SIZE, 300
        ) as? Int) ?: 300
        val cacheDir = File(getDiskCacheDir(context), "coil_image_cache")

        return ImageLoader.Builder(context)
            .eventListener(object : EventListener() {
                override fun onError(request: ImageRequest, result: ErrorResult) {
                    val data = request.data
                    val where = when (data) {
                        is String -> AppLog.safeUrl(data)
                        is android.net.Uri -> data.scheme + "://" +
                            (data.lastPathSegment ?: "")
                        is File -> "file://" + data.name
                        else -> data?.javaClass?.simpleName ?: "null"
                    }
                    val t = result.throwable
                    AppLog.append(
                        "img",
                        "coil onError data=" + where + " " +
                            t.javaClass.simpleName + ": " + t.message
                    )
                }
            })
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { coilClient },
                        cacheStrategy = { imageDiskCacheStrategy },
                    )
                )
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

    /**
     * Strong disk-cache strategy for gallery/reader images:
     * - Always serve valid cached 2xx image responses immediately without revalidation, even if
     *   the origin returned `Cache-Control: no-store`, `max-age=0`, `private`, or `Pragma: no-cache`.
     * - Persist 200 image responses (ignoring non-2xx errors and HTML error/challenge pages) with
     *   normalized long-lived cache headers.
     */
    private val imageDiskCacheStrategy: CacheStrategy = object : CacheStrategy {
        override suspend fun read(
            cacheResponse: NetworkResponse,
            networkRequest: NetworkRequest,
            options: Options,
        ): CacheStrategy.ReadResult {
            val contentType = cacheResponse.headers.get("Content-Type")?.lowercase().orEmpty()
            return if (cacheResponse.code in 200..299 && !contentType.startsWith("text/html")) {
                CacheStrategy.ReadResult(cacheResponse)
            } else {
                CacheStrategy.ReadResult(networkRequest)
            }
        }

        override suspend fun write(
            cacheResponse: NetworkResponse?,
            networkRequest: NetworkRequest,
            networkResponse: NetworkResponse,
            options: Options,
        ): CacheStrategy.WriteResult {
            if (networkResponse.code == 304 && cacheResponse != null) {
                val merged = mergeNormalizedHeaders(cacheResponse.headers, networkResponse.headers)
                return CacheStrategy.WriteResult(networkResponse.copy(headers = merged))
            }
            if (networkResponse.code !in 200..299) {
                return CacheStrategy.WriteResult.DISABLED
            }
            val contentType = networkResponse.headers.get("Content-Type")?.lowercase().orEmpty()
            if (contentType.startsWith("text/html")) {
                return CacheStrategy.WriteResult.DISABLED
            }
            val normalized = normalizeHeaders(networkResponse.headers)
            return CacheStrategy.WriteResult(networkResponse.copy(headers = normalized))
        }
    }

    private fun normalizeHeaders(headers: NetworkHeaders): NetworkHeaders {
        val builder = NetworkHeaders.Builder()
        for ((name, values) in headers.asMap()) {
            if (isRestrictiveCacheHeader(name)) continue
            builder.set(name, values)
        }
        builder.set("Cache-Control", IMAGE_CACHE_CONTROL)
        return builder.build()
    }

    private fun mergeNormalizedHeaders(
        base: NetworkHeaders,
        override: NetworkHeaders,
    ): NetworkHeaders {
        val builder = NetworkHeaders.Builder()
        for ((name, values) in base.asMap()) {
            if (isRestrictiveCacheHeader(name)) continue
            builder.set(name, values)
        }
        for ((name, values) in override.asMap()) {
            if (isRestrictiveCacheHeader(name)) continue
            builder.set(name, values)
        }
        builder.set("Cache-Control", IMAGE_CACHE_CONTROL)
        return builder.build()
    }

    private fun isRestrictiveCacheHeader(name: String): Boolean =
        name.equals("Cache-Control", ignoreCase = true) ||
            name.equals("Pragma", ignoreCase = true) ||
            name.equals("Expires", ignoreCase = true)

    /** Coil-only response normalizer: rewrites short-lived/no-store cache headers on 200 image responses. */
    private fun coilCacheHeaderNormalizer(): Interceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        if (response.code == 200) {
            val contentType = response.header("Content-Type")?.lowercase().orEmpty()
            if (!contentType.startsWith("text/html")) {
                return@Interceptor response.newBuilder()
                    .removeHeader("Pragma")
                    .removeHeader("Expires")
                    .header("Cache-Control", IMAGE_CACHE_CONTROL)
                    .build()
            }
        }
        response
    }

    /** 应用层注入默认 UA（先于 BridgeInterceptor 防止被 OkHttp 默认 UA 抢占）。 */
    private fun initialHeaderInterceptor(defaultUa: String): Interceptor = Interceptor { chain ->
        val request = chain.request()
        if (request.header("User-Agent") != null) {
            return@Interceptor chain.proceed(request)
        }
        val updated = request.newBuilder()
            .header("User-Agent", defaultUa)
            .build()
        chain.proceed(updated)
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
