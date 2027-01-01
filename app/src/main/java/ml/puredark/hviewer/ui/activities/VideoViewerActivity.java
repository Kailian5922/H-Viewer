package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.SslErrorHandler;
import android.os.Build;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import okhttp3.OkHttpClient;
import okhttp3.Request;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static ml.puredark.hviewer.ui.fragments.SettingFragment.VIDEO_IJKPLAYER;
import static ml.puredark.hviewer.ui.fragments.SettingFragment.VIDEO_H5PLAYER;
import static ml.puredark.hviewer.ui.fragments.SettingFragment.VIDEO_OTHERPLAYER;

public class VideoViewerActivity extends BaseActivity {

    private static final OkHttpClient EMBED_DOC_CLIENT = HViewerHttpClient.newSharedClientBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    WebView webView;
    private ml.puredark.hviewer.ui.compose.VideoViewerComposeHost.Controller composeController;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean activityDestroyed = false;

    private ExoPlayer exoPlayer;
    private PlayerView playerView;
    private boolean isPlayerFullscreen = false;
    private boolean resumePlaybackOnResume = false;
    private View customView = null;
    private WebChromeClient.CustomViewCallback customViewCallback = null;

    private Video video;

    // 表示页面加载完毕，允许第一次重定向，加载完毕后阻止用户点击广告的跳转
    private boolean mLoaded = false;
    // 表示是否应该拦截视频，当嵌入播放器播放失败则尝试使用WebView播放，此时不拦截视频
    private volatile boolean shouldInterceptVideo = true;
    private final AtomicBoolean videoIntercepted = new AtomicBoolean(false);
    // 使用什么播放器
    private String videoPlayerType = VIDEO_IJKPLAYER;
    // embedVideo 模式：embed 页 URL + 详情页 Referer（cossora 校验 Referer，无则 404 Unknown Error）
    private boolean embedVideo = false;
    private boolean sniffVideo = false;
    private String embedReferer = null;
    private String siteHeaderRaw = null;
    private volatile Map<String, String> interceptedHeaders = null;
    private final List<String> embedAllowedHosts = new ArrayList<>();
    // 已下载到本地的 embed 视频文件（file:// / content:// / 绝对路径），ExoPlayer 本地播放
    private String localVideo = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        //获取传递过来的Video实例
        if (HViewerApplication.temp instanceof Video)
            video = (Video) HViewerApplication.temp;

        //获取失败则结束此界面（在创建 WebView/Compose 之前校验，避免无效初始化和泄漏）
        if (video == null || TextUtils.isEmpty(video.content)) {
            AppLog.append("VideoViewerActivity", "finish: "
                    + (video == null ? "video null" : "video content empty"));
            Toast.makeText(this, "数据错误，请刷新后重试", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        HViewerApplication.temp = null;

        webView = new WebView(this);
        composeController = new ml.puredark.hviewer.ui.compose.VideoViewerComposeHost.Controller(this);
        composeController.attach(webView, null);
        MDStatusBarCompat.setImageTransparent(this);

        // 开启按两次返回退出
        setDoubleBackExitEnabled(true);

        // embedVideo: content 是 iframe embed 页面，整页在 WebView 里播，不拦截视频流给内置播放器
        // sniffVideo: 通用流嗅探模式，拦截 .m3u8/.mp4 连同真实 Referer/Origin/Cookie 交给 ExoPlayer 播
        if (getIntent() != null) {
            localVideo = getIntent().getStringExtra("localVideo");
            embedReferer = getIntent().getStringExtra("embedReferer");
            siteHeaderRaw = getIntent().getStringExtra("siteHeader");
            String siteFlags = getIntent().getStringExtra("siteFlags");
            if (siteFlags != null) {
                for (String token : siteFlags.split("\\|")) {
                    token = token.trim();
                    if (token.startsWith("embedHost:")) {
                        String h = token.substring("embedHost:".length()).trim().toLowerCase();
                        if (!h.isEmpty()) embedAllowedHosts.add(h);
                    } else if (ml.puredark.hviewer.beans.Site.FLAG_SNIFF_VIDEO.equals(token)) {
                        sniffVideo = true;
                    }
                }
            }
            if (getIntent().getBooleanExtra("embedVideo", false)) {
                embedVideo = true;
                shouldInterceptVideo = sniffVideo;
            }
        }

        videoPlayerType = (String) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_VIDEO_PLAYER, VIDEO_IJKPLAYER);
        if (!VIDEO_IJKPLAYER.equals(videoPlayerType)
                && !VIDEO_H5PLAYER.equals(videoPlayerType)
                && !VIDEO_OTHERPLAYER.equals(videoPlayerType))
            videoPlayerType = VIDEO_IJKPLAYER;

        Logger.d("VideoViewerActivity", "video:" + video);

        initWebView();
        initVideoPlayer();

        if (!TextUtils.isEmpty(localVideo)) {
            Uri localUri = resolveMediaUri(localVideo);
            if (exoPlayer != null && playerView != null && localUri != null) {
                playWithExoPlayer(localUri);
            } else {
                // 内置播放器未就绪：交外部播放器
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.setDataAndType(localUri != null ? localUri : Uri.parse(localVideo), "video/*");
                    startActivity(Intent.createChooser(intent, "选择播放器"));
                } catch (Exception e) {
                    Toast.makeText(this, "无法打开本地视频", Toast.LENGTH_SHORT).show();
                }
                finish();
            }
        } else if (!embedVideo && video.content.startsWith("http")
                && isVideoUrl(video.content)
                && VIDEO_IJKPLAYER.equals(videoPlayerType)
                && exoPlayer != null && playerView != null) {
            // Direct .m3u8/.mp4/.webm URL: play immediately in Media3 ExoPlayer with site headers & Referer.
            playWithExoPlayer(Uri.parse(video.content));
        } else if (embedVideo && video.content.startsWith("http")) {
            // 用详情页 URL 作 base 加载 iframe 壳，浏览器自动带正确 Referer，
            // 且与原站 iframe 上下文一致（window.top!==window.self）。
            String base = !TextUtils.isEmpty(embedReferer) ? embedReferer : video.content;
            String src = video.content.replace("&", "&amp;").replace("\"", "&quot;");
            String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                    + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                    + "<style>html,body{margin:0;padding:0;background:#000;height:100%}"
                    + "iframe{position:fixed;inset:0;width:100%;height:100%;border:0}</style></head>"
                    + "<body><iframe src=\"" + src + "\" allowfullscreen "
                    + "allow=\"autoplay; fullscreen; encrypted-media; picture-in-picture\"></iframe>"
                    + "</body></html>";
            webView.loadDataWithBaseURL(base, html, "text/html", "utf-8", null);
        } else if (video.content.startsWith("http"))
            webView.loadUrl(video.content);
        else
            webView.loadData(video.content, "text/html", "utf-8");

    }

    private void initWebView() {
        WebSettings settings = webView.getSettings();
        settings.setSupportZoom(true);
        settings.setDisplayZoomControls(true);
        settings.setBuiltInZoomControls(false);
        settings.setLayoutAlgorithm(WebSettings.LayoutAlgorithm.SINGLE_COLUMN);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        // embed 播放器用现代移动 Chrome UA（旧 Chrome50 UA 易被播放器/风控识别）
        settings.setUserAgentString(embedVideo
                ? "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                : getResources().getString(R.string.UA));
        settings.setDefaultTextEncodingName("UTF-8");
        settings.setJavaScriptEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
//        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(!embedVideo);
        // embed 播放器（JWPlayer 等）需要 DOM storage / 数据库 / 第三方 cookie / 混合内容
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        settings.setSupportMultipleWindows(true);
        if (embedVideo) {
            webView.setBackgroundColor(0xFF000000);
        } else {
            webView.setBackgroundColor(0); // 透明背景（setBackgroundColor(0) 后 getBackground() 可能为 null，勿再 setAlpha）
        }
        webView.setWebViewClient(new WebViewClient() {

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                Logger.d("VideoViewerActivity", "shouldOverrideUrlLoading:" + url);
                if (embedVideo) {
                    // 广告跳转拦截：只放行播放必需域名，其余顶层导航一律吞掉。
                    // iframe 子帧加载不走此回调，播放器内部请求不受影响。
                    if (isAllowedEmbedHost(url)) {
                        view.loadUrl(url);
                    } else {
                        Logger.d("VideoViewerActivity", "blocked ad navigation:" + url);
                    }
                    return true;
                }
                if (!mLoaded || url.contains(".mp4") || url.contains(".webm") || url.contains(".m3u8") || url.contains(".sdp")) {
                    Logger.d("VideoViewerActivity", "shouldOverrideUrlLoading: true");
                    view.loadUrl(url);
                } else {
                    Logger.d("VideoViewerActivity", "shouldOverrideUrlLoading: false");
                }
                return true;
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                // let's ignore ssl error
                handler.proceed();
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (composeController != null) composeController.getLoading().setValue(true);
                super.onPageStarted(view, url, favicon);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (composeController != null) composeController.getLoading().setValue(false);
                mLoaded = true;
                Logger.d("VideoViewerActivity", "onPageFinished: " + url);
                super.onPageFinished(view, url);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, android.webkit.WebResourceRequest request) {
                if (request == null || request.getUrl() == null) {
                    return super.shouldInterceptRequest(view, request);
                }
                final String url = request.getUrl().toString();
                Logger.d("VideoViewerActivity", "shouldInterceptRequest:" + url);
                if (activityDestroyed) {
                    return super.shouldInterceptRequest(view, request);
                }
                if (embedVideo && !sniffVideo && isEmbedDocument(url)) {
                    WebResourceResponse styled = fetchStyledEmbed(url);
                    if (styled != null)
                        return styled;
                }
                if (shouldInterceptVideo && isVideoUrl(Uri.decode(url))
                        && videoIntercepted.compareAndSet(false, true)) {
                    Logger.d("VideoViewerActivity", "Intercepted video: " + url);
                    Map<String, String> reqHeaders = request.getRequestHeaders();
                    if (reqHeaders != null && !reqHeaders.isEmpty()) {
                        interceptedHeaders = new java.util.HashMap<>(reqHeaders);
                    }
                    if (VIDEO_IJKPLAYER.equals(videoPlayerType) && exoPlayer != null) {
                        try {
                            mainHandler.post(() -> {
                                if (activityDestroyed || isFinishing() || isDestroyed()
                                        || !shouldInterceptVideo
                                        || exoPlayer == null || playerView == null) {
                                    return;
                                }
                                playWithExoPlayer(Uri.parse(url));
                            });
                            return new WebResourceResponse(null, null, null);
                        } catch (Exception e) {
                            videoIntercepted.set(false);
                            AppLog.error("VideoViewerActivity", "shouldInterceptRequest", e);
                        }
                    } else if (VIDEO_OTHERPLAYER.equals(videoPlayerType)) {
                        mainHandler.post(() -> {
                            if (activityDestroyed || isFinishing() || isDestroyed()) {
                                return;
                            }
                            try {
                                Intent intent = new Intent(Intent.ACTION_VIEW);
                                intent.setDataAndType(Uri.parse(url), "video/*");
                                startActivity(intent);
                                finish();
                            } catch (Exception e) {
                                AppLog.error("VideoViewerActivity", "shouldInterceptRequest", e);
                            }
                        });
                        return new WebResourceResponse(null, null, null);
                    } else {
                        videoIntercepted.set(false);
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onCloseWindow(WebView window) {
                super.onCloseWindow(window);
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, Message resultMsg) {
                // 拦截 window.open/popunder 弹窗；播放不需要新窗口
                Logger.d("VideoViewerActivity", "blocked popup window");
                return false;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    if (callback != null) callback.onCustomViewHidden();
                    return;
                }
                View decor = getWindow().getDecorView();
                if (!(decor instanceof ViewGroup) || view == null) {
                    if (callback != null) callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                ((ViewGroup) decor).addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                showStatus(false);
                //设置横屏
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
            }
        });
    }

    private boolean hideCustomView() {
        if (customView == null) return false;
        if (customViewCallback != null) {
            try {
                customViewCallback.onCustomViewHidden();
            } catch (Throwable ignored) {}
            customViewCallback = null;
        }
        android.view.ViewParent parent = customView.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(customView);
        }
        customView = null;
        showStatus(true);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        return true;
    }

    private void destroyWebView() {
        if (composeController != null) {
            composeController.getWebViewRef().setValue(null);
        }
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.loadUrl("about:blank");
                webView.setWebViewClient(null);
                webView.setWebChromeClient(null);
                android.view.ViewParent parent = webView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(webView);
                }
                webView.removeAllViews();
                webView.destroy();
            } catch (Throwable ignored) {}
            webView = null;
        }
    }

    @OptIn(markerClass = UnstableApi.class)
    private void initVideoPlayer() {
        if (!VIDEO_IJKPLAYER.equals(videoPlayerType) && TextUtils.isEmpty(localVideo)) {
            return;
        }
        final android.content.Context appCtx = getApplicationContext();
        OkHttpClient okHttpClient = HViewerHttpClient.newSharedClientBuilder()
                .retryOnConnectionFailure(true)
                .addInterceptor(chain -> {
                    Request original = chain.request();
                    Request.Builder builder = original.newBuilder();
                    boolean hasReferer = original.header("Referer") != null;
                    if (!TextUtils.isEmpty(siteHeaderRaw)) {
                        for (String line : siteHeaderRaw.split("\\r?\\n")) {
                            int colon = line.indexOf(':');
                            if (colon > 0) {
                                String name = line.substring(0, colon).trim();
                                String val = line.substring(colon + 1).trim();
                                if (!name.isEmpty() && !"cookie".equalsIgnoreCase(name)
                                        && original.header(name) == null) {
                                    builder.header(name, val);
                                    if ("referer".equalsIgnoreCase(name)) hasReferer = true;
                                }
                            }
                        }
                    }
                    Map<String, String> captured = interceptedHeaders;
                    if (captured != null) {
                        for (Map.Entry<String, String> entry : captured.entrySet()) {
                            String k = entry.getKey();
                            String v = entry.getValue();
                            if (TextUtils.isEmpty(k) || TextUtils.isEmpty(v)) continue;
                            if ("referer".equalsIgnoreCase(k) || "origin".equalsIgnoreCase(k)
                                    || "user-agent".equalsIgnoreCase(k)) {
                                builder.header(k, v);
                                if ("referer".equalsIgnoreCase(k)) hasReferer = true;
                            }
                        }
                    }
                    if (!hasReferer) {
                        String fallbackRef = !TextUtils.isEmpty(embedReferer)
                                ? embedReferer : (video != null ? video.content : null);
                        if (!TextUtils.isEmpty(fallbackRef) && fallbackRef.startsWith("http")) {
                            builder.header("Referer", fallbackRef);
                        }
                    }
                    if (original.header("Cookie") == null) {
                        try {
                            String cookie = CookieManager.getInstance().getCookie(original.url().toString());
                            if (!TextUtils.isEmpty(cookie)) {
                                builder.header("Cookie", cookie);
                                if (cookie.contains("cf_clearance=")
                                        || HViewerHttpClient.isChallengedOrigin(original.url().toString())) {
                                    String webUa = ml.puredark.hviewer.helpers.WebViewHelper.browserUserAgent(appCtx);
                                    if (!TextUtils.isEmpty(webUa)) builder.header("User-Agent", webUa);
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                    // Failure-only logging: HLS segment successes would flood the log.
                    Request built = builder.build();
                    long t0 = System.currentTimeMillis();
                    try {
                        okhttp3.Response resp = chain.proceed(built);
                        if (resp.code() >= 400) {
                            AppLog.append("exoplayer", built.method() + " "
                                    + AppLog.safeUrl(built.url().toString())
                                    + " -> " + resp.code() + " "
                                    + (System.currentTimeMillis() - t0) + "ms");
                        }
                        return resp;
                    } catch (java.io.IOException e) {
                        AppLog.append("exoplayer", built.method() + " "
                                + AppLog.safeUrl(built.url().toString())
                                + " -> FAIL " + (System.currentTimeMillis() - t0) + "ms "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        throw e;
                    }
                })
                .build();

        OkHttpDataSource.Factory httpDataSourceFactory = new OkHttpDataSource.Factory(okHttpClient)
                .setUserAgent(getResources().getString(R.string.UA));
        DefaultDataSource.Factory dataSourceFactory =
                new DefaultDataSource.Factory(this, httpDataSourceFactory);

        exoPlayer = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dataSourceFactory))
                .build();
        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    if (composeController != null) {
                        composeController.getLoading().setValue(false);
                    }
                    destroyWebView();
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (playerView != null) {
                    playerView.setKeepScreenOn(isPlaying);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                String mediaUrl = null;
                try {
                    if (exoPlayer != null && exoPlayer.getCurrentMediaItem() != null
                            && exoPlayer.getCurrentMediaItem().localConfiguration != null) {
                        mediaUrl = String.valueOf(
                                exoPlayer.getCurrentMediaItem().localConfiguration.uri);
                    }
                } catch (Throwable ignored) {}
                Throwable cause = error != null ? error.getCause() : null;
                AppLog.append("exoplayer", "onPlayerError code="
                        + (error != null ? error.errorCode : -1)
                        + " msg=" + (error != null ? error.getMessage() : null)
                        + " cause=" + (cause != null
                                ? cause.getClass().getSimpleName() + ": " + cause.getMessage()
                                : null)
                        + " local=" + !TextUtils.isEmpty(localVideo)
                        + " url=" + AppLog.safeUrl(mediaUrl));
                if (!TextUtils.isEmpty(localVideo)) {
                    Toast.makeText(VideoViewerActivity.this,
                            "本地视频播放失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (exoPlayer != null) {
                    exoPlayer.stop();
                    exoPlayer.clearMediaItems();
                }
                if (composeController != null) {
                    composeController.getShowPlayer().setValue(false);
                    composeController.getLoading().setValue(false);
                }
                if (playerView != null) {
                    playerView.setVisibility(View.GONE);
                }
                if (isPlayerFullscreen) {
                    setPlayerFullscreen(false);
                }
                shouldInterceptVideo = false;
                if (webView != null) {
                    webView.setVisibility(View.VISIBLE);
                    if (TextUtils.isEmpty(webView.getUrl()) && video != null && !TextUtils.isEmpty(video.content)) {
                        if (video.content.startsWith("http")) {
                            webView.loadUrl(video.content);
                        } else {
                            webView.loadData(video.content, "text/html", "utf-8");
                        }
                    } else {
                        webView.reload();
                    }
                } else {
                    Toast.makeText(VideoViewerActivity.this,
                            "视频播放失败，请返回重试", Toast.LENGTH_SHORT).show();
                }
            }
        });

        playerView = new PlayerView(this);
        playerView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        playerView.setUseController(true);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        playerView.setPlayer(exoPlayer);
        playerView.setFullscreenButtonClickListener(this::setPlayerFullscreen);
        playerView.setVisibility(View.GONE);
        composeController.getPlayerRef().setValue(playerView);
    }

    private Uri resolveMediaUri(String source) {
        if (TextUtils.isEmpty(source)) {
            return null;
        }
        if (source.startsWith("/")) {
            return Uri.fromFile(new File(source));
        }
        return Uri.parse(source);
    }

    private void playWithExoPlayer(Uri uri) {
        if (exoPlayer == null || playerView == null || uri == null) {
            return;
        }
        if (webView != null) {
            webView.setVisibility(View.GONE);
        }
        playerView.setVisibility(View.VISIBLE);
        if (composeController != null) {
            composeController.getShowPlayer().setValue(true);
            composeController.getLoading().setValue(false);
        }
        exoPlayer.setMediaItem(MediaItem.fromUri(uri));
        exoPlayer.prepare();
        exoPlayer.setPlayWhenReady(true);
    }

    private void setPlayerFullscreen(boolean fullscreen) {
        isPlayerFullscreen = fullscreen;
        showStatus(!fullscreen);
        setRequestedOrientation(fullscreen
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    private void exitPlayerFullscreen() {
        if (playerView != null) {
            View fsBtn = playerView.findViewById(androidx.media3.ui.R.id.exo_fullscreen);
            if (fsBtn != null && fsBtn.isClickable()) {
                fsBtn.performClick();
                if (!isPlayerFullscreen) {
                    return;
                }
            }
        }
        setPlayerFullscreen(false);
    }

    private boolean isEmbedDocument(String url) {
        if (url == null) return false;
        try {
            Uri uri = Uri.parse(url);
            String host = uri.getHost();
            String path = uri.getPath();
            return host != null && isAllowedEmbedHostHost(host.toLowerCase())
                    && path != null && path.contains("/embed/");
        } catch (Exception e) {
            return false;
        }
    }

    // 代 fetch embed 文档并注入样式；走共享 OkHttpClient 以复用 WARP/VLESS 代理，
    // Set-Cookie 写回 CookieManager。任何异常返回 null，WebView 自行正常加载（不弄坏播放）。
    private WebResourceResponse fetchStyledEmbed(String url) {
        try {
            Request.Builder reqBuilder = new Request.Builder()
                    .url(url)
                    .header("User-Agent",
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml");
            if (!TextUtils.isEmpty(embedReferer)) {
                reqBuilder.header("Referer", embedReferer);
            }
            String cookie = CookieManager.getInstance().getCookie(url);
            if (!TextUtils.isEmpty(cookie)) {
                reqBuilder.header("Cookie", cookie);
            }
            String html;
            try (okhttp3.Response response = EMBED_DOC_CLIENT.newCall(reqBuilder.build()).execute()) {
                if (response.code() != 200 || response.body() == null) {
                    return null;
                }
                for (String c : response.headers("Set-Cookie")) {
                    CookieManager.getInstance().setCookie(url, c);
                }
                html = response.body().string();
            }
            // 不同视频初始界面不一（有的 idle 大按钮+封面、有的 Resume 弹窗、有的直接播），
            // 统一处理：idle 时隐藏大按钮/封面/标题黑底等待，隐藏 Resume 弹窗，
            // JS 轮询容错自动播放（playing/buffering 后停止轮询，不干扰用户后续暂停）。
            String style = "<style>"
                    + "html,body{background:#000!important}"
                    + "#mse,#player,.jwplayer{background:#000!important}"
                    + ".jw-state-idle .jw-display-icon-container,"
                    + ".jw-state-idle .jw-icon-display{display:none!important}"
                    + ".jw-state-idle .jw-preview{opacity:0!important}"
                    + ".jw-state-idle .jw-title{display:none!important}"
                    + ".jw-state-paused .jw-display-icon-container,"
                    + ".jw-state-complete .jw-display-icon-container{width:72px!important;height:72px!important}"
                    + ".jw-state-paused .jw-svg-icon-play,"
                    + ".jw-state-complete .jw-svg-icon-play{background-size:36px 36px!important;background-position:center!important}"
                    + "#resumeModal,.modal-backdrop{display:none!important}"
                    + ".popup{display:none!important}"
                    + "</style>";
            String script = "<script>(function(){var tries=0;var iv=setInterval(function(){tries++;"
                    + "try{var m=document.getElementById('resumeModal');if(m)m.style.display='none';"
                    + "var bd=document.querySelectorAll('.modal-backdrop');"
                    + "for(var i=0;i<bd.length;i++)bd[i].style.display='none';"
                    + "var p=window.videoPlayer||(window.jwplayer&&jwplayer('mse'))||(window.jwplayer&&jwplayer());"
                    + "if(p&&p.getState){var st=p.getState();"
                    + "if(st==='playing'||st==='buffering'){clearInterval(iv);return;}"
                    + "if(st==='idle'||st==='paused'){if(tries>16&&p.setMute)p.setMute(true);p.play();}}"
                    + "}catch(e){}"
                    + "if(tries>60)clearInterval(iv);},300);})();</script>";
            int idx = html.toLowerCase().indexOf("</head>");
            if (idx >= 0)
                html = html.substring(0, idx) + style + html.substring(idx);
            else
                html = style + html;
            int bidx = html.toLowerCase().lastIndexOf("</body>");
            if (bidx >= 0)
                html = html.substring(0, bidx) + script + html.substring(bidx);
            else
                html = html + script;
            return new WebResourceResponse("text/html", "utf-8",
                    new ByteArrayInputStream(html.getBytes("UTF-8")));
        } catch (Exception e) {
            Logger.d("VideoViewerActivity", "fetchStyledEmbed failed: " + e);
            return null;
        }
    }

    // embed 模式顶层导航白名单：播放器与源站域名（含子域），其余视为广告跳转
    private boolean isAllowedEmbedHost(String url) {
        if (url == null) return false;
        if (url.startsWith("about:") || url.startsWith("data:") || url.startsWith("blob:"))
            return true;
        try {
            String host = Uri.parse(url).getHost();
            if (host == null) return false;
            return isAllowedEmbedHostHost(host.toLowerCase());
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isAllowedEmbedHostHost(String host) {
        for (String suffix : embedAllowedHosts) {
            if (host.equals(suffix) || host.endsWith("." + suffix)) return true;
        }
        return false;
    }

    private boolean isVideoUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        try {
            Uri uri = Uri.parse(url);
            String path = uri.getPath();
            if (path == null) return false;
            String p = path.toLowerCase(java.util.Locale.ROOT);
            return p.matches(".*\\.(?:mp4|webm|m3u8|mpd|mkv|mov|sdp)$")
                    || p.matches(".*/video/(?:mp4|webm|m3u8|mpd|sdp)(?:/.*)?$")
                    || url.toLowerCase(java.util.Locale.ROOT).contains(".m3u8?");
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void onBackPressed() {
        if (hideCustomView()) {
            return;
        }
        if (isPlayerFullscreen) {
            exitPlayerFullscreen();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
        if (playerView != null) {
            playerView.onResume();
        }
        if (exoPlayer != null && resumePlaybackOnResume && composeController != null
                && Boolean.TRUE.equals(composeController.getShowPlayer().getValue())) {
            resumePlaybackOnResume = false;
            exoPlayer.play();
        }
    }

    @Override
    public void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        if (exoPlayer != null && composeController != null
                && Boolean.TRUE.equals(composeController.getShowPlayer().getValue())) {
            resumePlaybackOnResume = exoPlayer.getPlayWhenReady();
            exoPlayer.pause();
        }
        if (playerView != null) {
            playerView.onPause();
        }
        super.onPause();
    }

    @Override
    public void onDestroy() {
        activityDestroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        hideCustomView();
        destroyWebView();
        if (playerView != null) {
            playerView.setFullscreenButtonClickListener(null);
            playerView.setPlayer(null);
            playerView = null;
        }
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        if (composeController != null) {
            composeController.getPlayerRef().setValue(null);
        }
        super.onDestroy();
    }

}
