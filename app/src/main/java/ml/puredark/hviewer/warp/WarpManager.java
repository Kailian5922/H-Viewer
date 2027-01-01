package ml.puredark.hviewer.warp;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Userspace Cloudflare WARP: a wireguard-go + netstack child process
 * (jniLibs/libwarp.so) exposing a local SOCKS5 proxy. No VpnService, so it
 * coexists with FlClash etc. OkHttp clients route through
 * {@link WarpProxySelector}; WebView through ProxyController when supported.
 */
public final class WarpManager {
    public static final String KEY_PREF_WARP_ENABLED = "pref_warp_enabled";
    public static final String KEY_PREF_WARP_STATUS = "pref_warp_status";
    public static final String KEY_PREF_WARP_PREFERRED = "pref_warp_preferred";

    /** Known-good WARP endpoint IPs (only .1 in each anycast range answers;
     *  .2/.5/.10 etc. are dead and just wasted probe/attempt slots). */
    private static final String[] KNOWN_IPS = {
            "162.159.192.1", "162.159.193.1", "162.159.195.1",
            "188.114.96.1", "188.114.97.1", "188.114.98.1", "188.114.99.1",
    };
    private static final String FALLBACK_IP = "162.159.192.1";
    /** Ports Cloudflare WARP endpoints answer on; 2408 is often UDP-blocked
     *  by ISPs/campus nets, 4500/500 (IPsec-like) and 53 slip through more. */
    private static final int[] WARP_PORTS = {2408, 4500, 8443, 500, 1701, 4443, 53};

    private static final String PREFS = "warp_account";
    private static final String API_BASE = "https://api.cloudflareclient.com/v0a2158";
    private static final String CF_VERSION = "a-6.33-3596";

    public enum State { OFF, STARTING, ON, ERROR }

    public interface Listener {
        void onWarpStateChanged(State state, String detail);
    }

    private static WarpManager instance;
    private static volatile OkHttpClient directApiClient;

    private static OkHttpClient getDirectApiClient() {
        OkHttpClient client = directApiClient;
        if (client == null) {
            synchronized (WarpManager.class) {
                client = directApiClient;
                if (client == null) {
                    client = new OkHttpClient.Builder()
                            .proxy(Proxy.NO_PROXY)
                            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                            .build();
                    directApiClient = client;
                }
            }
        }
        return client;
    }

    private static final long BEST_ENDPOINT_TTL_MS = 6L * 60L * 60L * 1000L;
    private static final int MAX_AUTO_RECONNECT = 2;
    private static final long HEALTHY_RESET_MS = 30_000L;

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final StringBuilder logTail = new StringBuilder();
    private final ProxyNetworkMonitor networkMonitor = new ProxyNetworkMonitor();
    private final AtomicBoolean networkCheckInFlight = new AtomicBoolean(false);

    private volatile State state = State.OFF;
    /** True between init() scheduling auto-start and start() running, so
     *  early requests can wait instead of going direct and failing. */
    private volatile boolean autoStartPending = false;
    private volatile String detail = "未开启";
    private volatile int socksPort = -1;
    private volatile String exitIp = null;
    private volatile boolean webViewProxied = false;
    private volatile String connectedEndpoint = null;
    private volatile long connectedRttMs = -1;
    private volatile long connectedAtMs = 0L;
    private volatile boolean networkChangedSinceProbe = false;
    private Process process;
    private Thread worker;
    private int autoReconnectAttempts = 0;
    private Runnable pendingReconnect = null;
    /**
     * Bumped on every start/stop/import/reset. A start worker captures its
     * generation and must not touch state or kill the process once a newer
     * generation exists. Without this, importing a config (or toggling)
     * while a start is in flight killed the child process, the blocked
     * stdout read threw "read interrupted by close() on another thread",
     * the stale worker overwrote state with ERROR, and the follow-up
     * start() was a no-op because state was still STARTING.
     */
    private int generation = 0;
    private boolean forceProbeOnce = false;

    private WarpManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public static synchronized WarpManager get(Context context) {
        if (instance == null) instance = new WarpManager(context);
        return instance;
    }

    /**
     * Call from Application.onCreate: auto-start if the switch was left on.
     * Posted to the main looper so Application.onCreate finishes (including
     * VlessManager.init mutual-exclusion) before spawning the background
     * start thread without an artificial 400ms stall on first-frame requests.
     */
    public static void init(final Context context) {
        try {
            WarpManager m = get(context);
            SharedPreferences p = m.prefs();
            // 2026-12-27 launch crash root cause was a layout override
            // wiping library ids, unrelated to WARP: auto-restore stays,
            // the boot guard below remains as self-heal.
            // Boot guard: if the previous launch never reached markBootOk
            // (crash during startup), do not auto-restore WARP this time.
            if (p.getBoolean("boot_in_progress", false)) {
                p.edit().putBoolean(KEY_PREF_WARP_ENABLED, false)
                        .putBoolean("boot_in_progress", false).apply();
                m.detail = "上次启动异常，已自动关闭 WARP，请在设置手动开启";
                Logger.d("Warp", "boot guard tripped, WARP auto-restore disabled");
                return;
            }
            p.edit().putBoolean("boot_in_progress", true).apply();
        } catch (Throwable t) {
            Logger.d("Warp", "init guard failed: " + t);
            return;
        }
        if (get(context).isEnabledPref()) get(context).autoStartPending = true;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                WarpManager m = get(context);
                // Mutual-exclusion guard: if both prefs somehow ended up on
                // (stale data / toggle race), KEY_MODE decides the winner
                // and the loser stays off instead of double-starting.
                ml.puredark.hviewer.vless.VlessManager v =
                        ml.puredark.hviewer.vless.VlessManager.get(context);
                String mode = context.getSharedPreferences("vless_nodes",
                        Context.MODE_PRIVATE).getString(
                        ml.puredark.hviewer.vless.VlessManager.KEY_MODE, "warp");
                if (m.isEnabledPref() && v.isEnabledPref() && "vless".equals(mode)) {
                    m.prefs().edit().putBoolean(KEY_PREF_WARP_ENABLED, false).apply();
                    m.autoStartPending = false;
                    Logger.d("Warp", "auto-restore skipped: VLESS mode wins");
                } else if (m.isEnabledPref()) m.start();
                else m.autoStartPending = false;
            } catch (Throwable t) {
                get(context).autoStartPending = false;
                Logger.d("Warp", "auto-start failed: " + t);
            }
        });
    }

    /** MainActivity survived startup (resume + delay, or pause): clear guard. */
    public static void markBootOk(final Context context) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                get(context).prefs().edit().putBoolean("boot_in_progress", false).apply();
            } catch (Throwable ignored) {}
        }, 15000);
    }

    public static void markBootOkNow(final Context context) {
        try {
            get(context).prefs().edit().putBoolean("boot_in_progress", false).apply();
        } catch (Throwable ignored) {}
    }

    public boolean isEnabledPref() {
        return prefs().getBoolean(KEY_PREF_WARP_ENABLED, false);
    }

    public boolean isPreferredEnabled() {
        return prefs().getBoolean(KEY_PREF_WARP_PREFERRED, true);
    }

    private long getLongPref(String key, long defValue) {
        SharedPreferences p = prefs();
        try {
            return p.getLong(key, defValue);
        } catch (ClassCastException e) {
            try {
                long v = p.getInt(key, (int) defValue);
                p.edit().putLong(key, v).apply();
                return v;
            } catch (Throwable ignored) {
                return defValue;
            }
        }
    }

    public String getBestEndpoint() {
        return prefs().getString("best_endpoint", null);
    }

    public long getBestRttMs() {
        return getLongPref("best_rtt_ms", -1L);
    }

    public String getConnectedEndpoint() { return connectedEndpoint; }
    public long getConnectedRttMs() { return connectedRttMs; }

    public State getState() { return state; }
    public String getDetail() { return detail; }
    public int getSocksPort() { return socksPort; }
    public boolean isRunning() { return state == State.ON && socksPort > 0; }
    public boolean isWebViewProxied() { return webViewProxied; }

    public void addListener(Listener l) { listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Unconditional state change; caller holds the lock / owns the generation. */
    private void setState(State s, String d) {
        state = s;
        detail = d;
        synchronized (this) { notifyAll(); }
        Logger.d("Warp", s + " " + d);
        mainHandler.post(() -> {
            for (Listener l : listeners) l.onWarpStateChanged(s, d);
        });
    }

    /** State change from a start worker; ignored if superseded. */
    private boolean setStateIfCurrent(int gen, State s, String d) {
        synchronized (this) {
            if (gen != generation) return false;
            setState(s, d);
            return true;
        }
    }

    private boolean isCurrent(int gen) {
        synchronized (this) {
            return gen == generation;
        }
    }

    public void setEnabled(boolean enabled) {
        if (enabled) {
            // Disable peer outside synchronized(this) to avoid AB-BA lock inversion with VlessManager.
            try {
                ml.puredark.hviewer.vless.VlessManager v =
                        ml.puredark.hviewer.vless.VlessManager.get(context);
                if (v.isEnabledPref()) v.setEnabled(false);
                context.getSharedPreferences("vless_nodes", Context.MODE_PRIVATE)
                        .edit().putString(
                                ml.puredark.hviewer.vless.VlessManager.KEY_MODE, "warp")
                        .apply();
            } catch (Throwable ignored) {}
        }
        synchronized (this) {
            prefs().edit().putBoolean(KEY_PREF_WARP_ENABLED, enabled).apply();
            if (enabled) start();
            else stop();
        }
    }

    /**
     * Block (call off the UI thread) until WARP is up or definitively not
     * coming up, so the first list request at launch does not go direct
     * and fail with a network error while the tunnel is still connecting.
     * Returns immediately when the switch is off, already ON, or ERROR.
     */
    public void awaitReady(long timeoutMs) {
        if (!isEnabledPref() || state == State.ON || state == State.ERROR) return;
        long deadline = System.currentTimeMillis() + timeoutMs;
        synchronized (this) {
            while (isEnabledPref() && (state == State.STARTING || autoStartPending)) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) return;
                try { wait(left); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    public synchronized void start() {
        startInternalTrigger(true, "正在启动…");
    }

    private synchronized void startInternalTrigger(boolean resetReconnect, String statusText) {
        autoStartPending = false;
        cancelPendingReconnectLocked();
        if (resetReconnect) autoReconnectAttempts = 0;
        if (state == State.STARTING || state == State.ON) return;
        final int gen = ++generation;
        ensureNetworkMonitor();
        setState(State.STARTING, statusText);
        worker = new Thread(() -> startInternal(gen), "warp-start");
        worker.start();
    }

    private void cancelPendingReconnectLocked() {
        if (pendingReconnect != null) {
            mainHandler.removeCallbacks(pendingReconnect);
            pendingReconnect = null;
        }
    }

    private void ensureNetworkMonitor() {
        if (!isEnabledPref()) return;
        networkMonitor.start(context, new ProxyNetworkMonitor.Listener() {
            @Override
            public void onNetworkSwitched() {
                handleNetworkChange(true);
            }

            @Override
            public void onNetworkRestored() {
                handleNetworkChange(false);
            }
        });
    }

    private void handleNetworkChange(final boolean switched) {
        networkChangedSinceProbe = true;
        final int expectedGen;
        final int port;
        final State curState;
        synchronized (this) {
            if (!isEnabledPref()) return;
            expectedGen = generation;
            port = socksPort;
            curState = state;
        }
        if (curState == State.ERROR) {
            appendWarpLog("network " + (switched ? "switched" : "restored")
                    + " while in ERROR -> auto-retrying");
            startInternalTrigger(true, "网络恢复，正在重连 WARP…");
            return;
        }
        if (curState != State.ON || port <= 0) return;
        if (!networkCheckInFlight.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                boolean healthy = ProxyNetworkMonitor.probeSocksHealth(port, 3000);
                if (healthy) {
                    appendWarpLog("network changed, WARP tunnel still healthy");
                    HViewerHttpClient.evictConnections();
                    return;
                }
                appendWarpLog("network changed, WARP tunnel unhealthy -> reconnecting");
                reconnectForNetworkSwitch(expectedGen);
            } finally {
                networkCheckInFlight.set(false);
            }
        }, "warp-netcheck");
        t.setDaemon(true);
        t.start();
    }

    private synchronized void reconnectForNetworkSwitch(int expectedGen) {
        if (expectedGen != generation || !isEnabledPref() || state != State.ON) return;
        cancelPendingReconnectLocked();
        generation++;
        if (worker != null) worker.interrupt();
        killProcessLocked();
        socksPort = -1;
        exitIp = null;
        connectedEndpoint = null;
        connectedRttMs = -1;
        connectedAtMs = 0L;
        webViewProxied = false;
        WebViewProxy.clear();
        HViewerHttpClient.evictConnections();
        autoReconnectAttempts = 0;
        final int gen = ++generation;
        setState(State.STARTING, "网络切换，正在重连 WARP…");
        worker = new Thread(() -> startInternal(gen), "warp-start");
        worker.start();
    }

    public synchronized void stop() {
        autoStartPending = false;
        cancelPendingReconnectLocked();
        autoReconnectAttempts = 0;
        generation++; // invalidate any in-flight start worker
        if (worker != null) worker.interrupt();
        killProcessLocked();
        networkMonitor.stop();
        socksPort = -1;
        exitIp = null;
        connectedEndpoint = null;
        connectedRttMs = -1;
        connectedAtMs = 0L;
        webViewProxied = false;
        WebViewProxy.clear();
        HViewerHttpClient.evictConnections();
        setState(State.OFF, "未开启");
    }

    /** Caller must hold the lock. */
    private void killProcessLocked() {
        if (process != null) {
            Process p = process;
            process = null;
            destroyQuietly(p);
        }
    }

    /** Kill p only if it is still the tracked process (not a newer one). */
    private void killProcessIf(Process p) {
        if (p == null) return;
        synchronized (this) {
            if (process == p) process = null;
            else return;
        }
        destroyQuietly(p);
    }

    private static void destroyQuietly(Process p) {
        try { p.getOutputStream().close(); } catch (Exception ignored) {}
        try { p.destroy(); } catch (Exception ignored) {}
    }

    /** Toggle endpoint probing; applies immediately by reconnecting if on. */
    public synchronized void setPreferredEnabled(boolean enabled) {
        prefs().edit().putBoolean(KEY_PREF_WARP_PREFERRED, enabled).apply();
        if (enabled && (state == State.ON || state == State.STARTING)) {
            stop();
            start();
        }
    }

    /** Manual re-probe (重新优选): reconnect with a fresh probe, or probe only. */
    public synchronized void reprobe() {
        if (state == State.ON || state == State.STARTING || isEnabledPref()) {
            forceProbeOnce = true;
            stop();
            start();
            return;
        }
        final int gen = ++generation;
        setState(State.STARTING, "正在优选 IP…");
        worker = new Thread(() -> {
            try {
                JSONObject account = loadAccount();
                if (account == null) {
                    setStateIfCurrent(gen, State.OFF, "未开启（尚无账号，开启 WARP 后自动注册并优选）");
                    return;
                }
                File binary = new File(context.getApplicationInfo().nativeLibraryDir, "libwarp.so");
                Map<String, Long> results = probeEndpoints(binary, account, gen);
                if (!isCurrent(gen)) return;
                if (results.isEmpty()) {
                    setStateIfCurrent(gen, State.OFF, "未开启（优选 probe " + lastProbeCandidates + " 个端点无响应，UDP 可能被拦或 FlClash TUN 拦截）");
                } else {
                    Map.Entry<String, Long> best = results.entrySet().iterator().next();
                    setStateIfCurrent(gen, State.OFF, "未开启 · 优选 " + best.getKey()
                            + "（" + best.getValue() + "ms），开启后生效");
                }
            } catch (Throwable e) {
                setStateIfCurrent(gen, State.OFF, "未开启（优选失败：" + e.getMessage() + "）");
            }
        }, "warp-probe");
        worker.start();
    }

    private void startInternal(int gen) {
        Process current = null;
        try {
            JSONObject account = loadAccount();
            if (account == null) {
                if (!setStateIfCurrent(gen, State.STARTING, "正在注册 WARP 账号…")) return;
                account = register();
                saveAccount(account);
            }
            if (!isCurrent(gen)) return;
            File binary = new File(context.getApplicationInfo().nativeLibraryDir, "libwarp.so");
            if (!binary.exists()) {
                setStateIfCurrent(gen, State.ERROR, "libwarp.so 未解包（extractNativeLibs/ABI 不符）");
                return;
            }
            boolean probe;
            boolean manualReprobe;
            synchronized (this) {
                manualReprobe = forceProbeOnce;
                probe = isPreferredEnabled() || forceProbeOnce;
                forceProbeOnce = false;
            }
            Map<String, Long> probed = new LinkedHashMap<>();
            lastUdpTest = null;

            // Fast path: reuse recently-probed best_endpoint (<= 6h, same network)
            // before spending 3-12s probing all 40 endpoints on every cold start.
            String cachedFailed = null;
            if (probe && !manualReprobe && !networkChangedSinceProbe) {
                String cachedBest = prefs().getString("best_endpoint", null);
                long cachedTs = getLongPref("best_endpoint_ts", 0L);
                long cachedRtt = getLongPref("best_rtt_ms", -1L);
                long age = System.currentTimeMillis() - cachedTs;
                if (cachedBest != null && !cachedBest.isEmpty()
                        && cachedTs > 0L && age >= 0L && age < BEST_ENDPOINT_TTL_MS) {
                    String rttNote = cachedRtt >= 0 ? "（" + cachedRtt + "ms）" : "";
                    if (!setStateIfCurrent(gen, State.STARTING,
                            "快速连接缓存优选 " + cachedBest + rttNote + "…")) return;
                    File fastCfg = writeConfig(account, cachedBest);
                    RunResult fastRes = runProcess(gen, binary, fastCfg);
                    current = fastRes.process;
                    if (fastRes.ready) {
                        if (!isCurrent(gen)) { killProcessIf(current); return; }
                        connectedEndpoint = cachedBest;
                        connectedRttMs = cachedRtt;
                        connectedAtMs = System.currentTimeMillis();
                        boolean proxied = WebViewProxy.apply(socksPort);
                        if (!isCurrent(gen)) {
                            killProcessIf(current);
                            if (proxied && !isRunning()
                                    && !ml.puredark.hviewer.vless.VlessManager.get(context).isRunning()) {
                                WebViewProxy.clear();
                            }
                            return;
                        }
                        webViewProxied = proxied;
                        HViewerHttpClient.evictConnections();
                        String stageNote = "nodns".equals(fastRes.stage)
                                ? "握手成功但隧道 DNS 未通" : null;
                        if (!setStateIfCurrent(gen, State.ON, onDetail(stageNote))) {
                            killProcessIf(current);
                            return;
                        }
                        appendWarpLog("fast-path connected cached " + cachedBest);
                        refreshExitIp(gen);
                        return;
                    }
                    appendWarpLog("fast-path cached endpoint failed " + cachedBest
                            + " stage=" + fastRes.stage + ", falling back to probe");
                    cachedFailed = cachedBest;
                    if (!isCurrent(gen)) return;
                    killProcessIf(current);
                    current = null;
                    synchronized (this) {
                        if (gen == generation) socksPort = -1;
                    }
                }
            }

            if (probe) {
                if (!setStateIfCurrent(gen, State.STARTING, "正在优选 IP…")) return;
                probed = probeEndpoints(binary, account, gen);
                if (!isCurrent(gen)) return;
            }
            appendWarpLog("start probe=" + probe + " candidates=" + lastProbeCandidates
                    + " responded=" + probed.size() + " " + probed
                    + (cachedFailed != null ? " fast_failed=" + cachedFailed : "")
                    + " client_id=" + (account.optString("client_id", "").isEmpty() ? "MISSING" : "ok"));
            List<String> endpoints = endpointPlan(account, probed);
            String lastError = null;
            String lastStage = null;
            int attempt = 0;
            for (String endpoint : endpoints) {
                attempt++;
                if (!isCurrent(gen) || Thread.currentThread().isInterrupted()) return;
                String rttNote = probed.containsKey(endpoint)
                        ? "（" + probed.get(endpoint) + "ms）" : "";
                if (!setStateIfCurrent(gen, State.STARTING, "连接 " + endpoint + rttNote
                        + "（" + attempt + "/" + endpoints.size() + "）"
                        + (probe ? " · probe " + probed.size() + "/" + lastProbeCandidates + " 响应" : "")
                        + (lastUdpTest != null ? " · UDP自测 " + lastUdpTest : "")
                        + "…")) return;
                File cfgFile = writeConfig(account, endpoint);
                RunResult result = runProcess(gen, binary, cfgFile);
                current = result.process;
                lastStage = result.stage;
                if (result.ready) {
                    if (!isCurrent(gen)) { killProcessIf(current); return; }
                    connectedEndpoint = endpoint;
                    connectedRttMs = probed.containsKey(endpoint) ? probed.get(endpoint) : -1;
                    connectedAtMs = System.currentTimeMillis();
                    if (isPreferredEnabled()) {
                        SharedPreferences.Editor ed = prefs().edit()
                                .putString("best_endpoint", endpoint)
                                .putLong("best_endpoint_ts", connectedAtMs);
                        if (connectedRttMs >= 0) ed.putLong("best_rtt_ms", connectedRttMs);
                        ed.apply();
                        networkChangedSinceProbe = false;
                    }
                    boolean proxied = WebViewProxy.apply(socksPort);
                    if (!isCurrent(gen)) {
                        killProcessIf(current);
                        if (proxied && !isRunning()
                                && !ml.puredark.hviewer.vless.VlessManager.get(context).isRunning()) {
                            WebViewProxy.clear();
                        }
                        return;
                    }
                    webViewProxied = proxied;
                    HViewerHttpClient.evictConnections();
                    String stageNote = "nodns".equals(result.stage)
                            ? "握手成功但隧道 DNS 未通" : null;
                    if (!setStateIfCurrent(gen, State.ON, onDetail(stageNote))) {
                        killProcessIf(current);
                        return;
                    }
                    refreshExitIp(gen);
                    return;
                }
                appendWarpLog("attempt " + attempt + "/" + endpoints.size() + " " + endpoint
                        + " stage=" + result.stage);
                if (!isCurrent(gen)) return;
                synchronized (logTail) {
                    lastError = logTail.toString().trim();
                }
                killProcessIf(current);
                current = null;
                synchronized (this) {
                    if (gen == generation) socksPort = -1;
                }
            }
            String fail = failureDetail(account, probe, probed, endpoints, lastStage, lastError);
            appendWarpLog("FAILED " + fail);
            setStateIfCurrent(gen, State.ERROR, fail);
        } catch (Throwable e) {
            Logger.d("Warp", "start failed (gen " + gen + "): " + e);
            killProcessIf(current);
            if (isCurrent(gen)) {
                synchronized (this) { socksPort = -1; }
                setStateIfCurrent(gen, State.ERROR, "启动失败：" + e.getMessage());
            }
            // Stale generation: a newer start/stop owns the state; stay silent.
        }
    }

    private volatile int lastProbeCandidates = 0;
    /** Plain DNS-over-UDP reachability from the last probe, e.g.
     *  "223.5.5.5:53=ok 1.1.1.1:53=fail". Distinguishes UDP-blocked
     *  networks from WARP handshake rejection. */
    private volatile String lastUdpTest = null;

    /** Staged failure text so the status line localizes where it broke. */
    private String failureDetail(JSONObject account, boolean probe,
                                 Map<String, Long> probed, List<String> endpoints,
                                 String lastStage, String lastError) {
        StringBuilder sb = new StringBuilder("握手失败");
        if (probe && probed.isEmpty()) {
            sb.append("：优选 probe ").append(lastProbeCandidates).append(" 个端点无响应");
            if (lastUdpTest != null && lastUdpTest.contains("=ok"))
                sb.append("，但普通 UDP(DNS)自测通（").append(lastUdpTest)
                        .append("）→ 不是网络拦 UDP，是 WARP 握手被服务端丢弃，账号/Reserved 可能失效，试重新注册账号");
            else if (lastUdpTest != null)
                sb.append("，普通 UDP(DNS)自测也不通（").append(lastUdpTest)
                        .append("）→ 当前网络拦 UDP 出站，换流量/Wi-Fi 对比");
            else
                sb.append("（UDP 可能被拦，或 FlClash TUN 拦截了本 App 的 UDP）");
        } else if (probe) {
            sb.append("：probe 有 ").append(probed.size())
                    .append(" 个端点响应，但正式握手未完成");
            if (account.optString("client_id", "").isEmpty())
                sb.append("（导入配置未含 Reserved/client_id 可能是原因，试重新注册账号）");
        } else if ("hs_timeout".equals(lastStage)) {
            sb.append("：握手超时（UDP 可能被拦/需换网络）");
        }
        sb.append("；已试 ").append(endpoints.size()).append(" 个端点：");
        for (int i = 0; i < endpoints.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append(endpoints.get(i));
        }
        if (account.optString("client_id", "").isEmpty())
            sb.append("。导入的配置缺 Reserved、也可能已失效，点状态行选「重新注册账号（推荐）」用免费注册账号再试");
        else
            sb.append("。换流量与 Wi-Fi 对比可定位是否网络拦 UDP");
        sb.append("。日志已存 warp.log");
        if (lastError != null && !lastError.isEmpty())
            sb.append("。日志：").append(lastError);
        return sb.toString();
    }

    private String onDetail(String exitNote) {
        StringBuilder sb = new StringBuilder("已连接");
        if (connectedEndpoint != null) {
            sb.append(" · ").append(isPreferredEnabled() ? "优选 " : "")
                    .append(connectedEndpoint);
            if (connectedRttMs >= 0) sb.append("（").append(connectedRttMs).append("ms）");
        }
        if (exitNote != null) sb.append(" · ").append(exitNote);
        sb.append(webViewProxied ? " · WebView 已走 WARP" : " · WebView 未覆盖");
        return sb.toString();
    }

    private static final class RunResult {
        final Process process;
        final boolean ready;
        /** ready | nodns (handshake ok, tunnel DNS failed) | hs_timeout | died */
        final String stage;
        RunResult(Process p, boolean r) { this(p, r, r ? "ready" : "died"); }
        RunResult(Process p, boolean r, String s) { process = p; ready = r; stage = s; }
    }

    /** Starts libwarp, waits for READY line. Never throws for a dead child. */
    private RunResult runProcess(int gen, File binary, File cfgFile) {
        Process p;
        try {
            ProcessBuilder pb = new ProcessBuilder(binary.getAbsolutePath(), cfgFile.getAbsolutePath());
            pb.redirectErrorStream(false);
            p = pb.start();
        } catch (Exception e) {
            Logger.d("Warp", "exec failed: " + e);
            return new RunResult(null, false);
        }
        synchronized (this) {
            if (gen != generation) {
                destroyQuietly(p);
                return new RunResult(p, false);
            }
            process = p;
        }
        synchronized (logTail) {
            logTail.setLength(0);
        }
        Thread errThread = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    Logger.d("WarpGo", line);
                    synchronized (logTail) {
                        logTail.append(line).append('\n');
                        if (logTail.length() > 600) logTail.delete(0, logTail.length() - 600);
                    }
                }
            } catch (Exception ignored) {}
        }, "warp-stderr");
        errThread.setDaemon(true);
        errThread.start();

        // Watch for unexpected exit while running.
        Thread watch = new Thread(() -> {
            try {
                int code = p.waitFor();
                synchronized (WarpManager.this) {
                    if (process == p && state == State.ON && gen == generation) {
                        process = null;
                        socksPort = -1;
                        webViewProxied = false;
                        WebViewProxy.clear();
                        HViewerHttpClient.evictConnections();
                        if (isEnabledPref()) {
                            if (connectedAtMs > 0L
                                    && (System.currentTimeMillis() - connectedAtMs) >= HEALTHY_RESET_MS) {
                                autoReconnectAttempts = 0;
                            }
                            if (autoReconnectAttempts < MAX_AUTO_RECONNECT) {
                                final int attempt = ++autoReconnectAttempts;
                                final long backoffMs = attempt == 1 ? 2000L : 5000L;
                                appendWarpLog("process exited code=" + code
                                        + ", scheduling auto-reconnect " + attempt + "/" + MAX_AUTO_RECONNECT
                                        + " in " + backoffMs + "ms");
                                setState(State.STARTING, "WARP 进程退出（code " + code + "），"
                                        + (backoffMs / 1000) + " 秒后自动重连（"
                                        + attempt + "/" + MAX_AUTO_RECONNECT + "）…");
                                cancelPendingReconnectLocked();
                                Runnable retry = () -> {
                                    synchronized (WarpManager.this) {
                                        if (gen != generation || !isEnabledPref()) return;
                                        pendingReconnect = null;
                                        state = State.OFF;
                                        startInternalTrigger(false, "正在自动重连 WARP（"
                                                + attempt + "/" + MAX_AUTO_RECONNECT + "）…");
                                    }
                                };
                                pendingReconnect = retry;
                                mainHandler.postDelayed(retry, backoffMs);
                            } else {
                                setState(State.ERROR, "WARP 进程退出（code " + code + "），开关重开可重试");
                            }
                        } else {
                            setState(State.OFF, "未开启");
                        }
                    }
                }
            } catch (InterruptedException ignored) {}
        }, "warp-watch");
        watch.setDaemon(true);
        watch.start();

        // Hard deadline: destroy the child so a hung handshake cannot block
        // the start worker (and its stdout read) forever.
        AtomicBoolean ready = new AtomicBoolean(false);
        Thread deadline = new Thread(() -> {
            try { Thread.sleep(35000); } catch (InterruptedException ignored) {}
            if (!ready.get()) destroyQuietly(p);
        }, "warp-deadline");
        deadline.setDaemon(true);
        deadline.start();

        BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream()));
        boolean handoffToDrain = false;
        try {
            String line;
            while ((line = out.readLine()) != null) {
                Logger.d("WarpGo", line);
                if (line.startsWith("READY ") || line.startsWith("READY_NODNS ")) {
                    boolean nodns = line.startsWith("READY_NODNS ");
                    ready.set(true);
                    deadline.interrupt();
                    socksPort = Integer.parseInt(
                            line.substring(line.lastIndexOf(' ') + 1).trim());
                    // Drain stdout so the pipe never blocks the child.
                    Thread drain = new Thread(() -> {
                        try (BufferedReader r = out) {
                            while (r.readLine() != null) {}
                        } catch (Exception ignored) {}
                    }, "warp-stdout");
                    drain.setDaemon(true);
                    handoffToDrain = true;
                    drain.start();
                    return new RunResult(p, true, nodns ? "nodns" : "ready");
                }
                if (line.startsWith("READY_NOHS"))
                    return new RunResult(p, false, "hs_timeout");
            }
        } catch (Exception e) {
            // Includes "read interrupted by close() on another thread" when
            // stop()/import destroys the child mid-start: a normal outcome
            // for this attempt, not a fatal error.
            Logger.d("Warp", "stdout read ended: " + e.getMessage());
        } finally {
            deadline.interrupt();
            if (!handoffToDrain) {
                try { out.close(); } catch (Exception ignored) {}
            }
        }
        return new RunResult(p, false);
    }

    /**
     * Ordered connection attempts: probed endpoints fastest-first (with
     * alternate ports on the best IP), then the account/imported endpoint,
     * then the well-known fallback. Duplicates removed.
     */
    private List<String> endpointPlan(JSONObject account, Map<String, Long> probed) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> plan = new ArrayList<>();
        List<String> probedList = new ArrayList<>(probed.keySet());
        for (int i = 0; i < Math.min(3, probedList.size()); i++)
            addEndpoint(plan, seen, probedList.get(i));
        // Port rotation on the best IPs: 2408 is the most commonly
        // UDP-blocked; 4500/500/53 often pass where it does not.
        if (!probedList.isEmpty()) {
            String bestIp = hostOf(probedList.get(0));
            for (int port : WARP_PORTS) addEndpoint(plan, seen, bestIp + ":" + port);
            if (probedList.size() > 1)
                addEndpoint(plan, seen, hostOf(probedList.get(1)) + ":4500");
        }
        String accountIp = resolveHost(account.optString("endpoint_ip", FALLBACK_IP));
        // Interleave known-good IPs and ports. The old plan spent its
        // first 7 attempts on the single resolved account IP (which may
        // not be a real WARP endpoint at all, e.g. engage... resolving
        // to 162.159.192.4) and only reached 162.159.192.1 at attempt 8.
        addEndpoint(plan, seen, accountIp + ":2408");
        for (String ip : KNOWN_IPS) addEndpoint(plan, seen, ip + ":2408");
        addEndpoint(plan, seen, accountIp + ":4500");
        for (int port : WARP_PORTS) {
            if (port == 2408) continue;
            addEndpoint(plan, seen, FALLBACK_IP + ":" + port);
            addEndpoint(plan, seen, "162.159.193.1:" + port);
            addEndpoint(plan, seen, accountIp + ":" + port);
        }
        // Cap attempts (each is a ~9s handshake wait), then one retry of
        // the best endpoint for transient loss. The retry duplicate must
        // bypass dedupe (the old Set-based plan silently dropped it).
        if (plan.size() > 12) plan = new ArrayList<>(plan.subList(0, 12));
        if (!probedList.isEmpty()) plan.add(probedList.get(0));
        return plan;
    }

    private static void addEndpoint(List<String> plan, Set<String> seen, String ep) {
        if (seen.add(ep)) plan.add(ep);
    }

    private static String hostOf(String endpoint) {
        int i = endpoint.lastIndexOf(':');
        return i > 0 ? endpoint.substring(0, i) : endpoint;
    }

    /** Resolve an imported endpoint host; reject FlClash fake-ip answers. */
    private String resolveHost(String host) {
        if (host == null || host.isEmpty()) return FALLBACK_IP;
        if (host.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) return host;
        try {
            String ip = java.net.InetAddress.getByName(host).getHostAddress();
            if (ip != null && !ip.startsWith("198.18.") && !ip.startsWith("198.19."))
                return ip;
            Logger.d("Warp", "endpoint host " + host + " resolved to fake-ip " + ip + ", using fallback");
        } catch (Exception e) {
            Logger.d("Warp", "endpoint host resolve failed: " + e.getMessage());
        }
        return FALLBACK_IP;
    }

    /**
     * Probe candidate WARP endpoints with real handshake initiations via
     * the Go helper. Returns endpoint -> RTT ms, fastest first; empty when
     * nothing answered (caller falls back to the account endpoint).
     */
    private Map<String, Long> probeEndpoints(File binary, JSONObject account, int gen) {
        Map<String, Long> results = new LinkedHashMap<>();
        Process p = null;
        try {
            String accountIp = resolveHost(account.optString("endpoint_ip", FALLBACK_IP));
            Set<String> candidates = new LinkedHashSet<>();
            // Known endpoint IPs across the common ports: if 2408/UDP is
            // blocked but 4500/500/53 pass, probe must see it.
            int[] probePorts = {2408, 4500, 8443, 500, 53};
            for (String ip : KNOWN_IPS)
                for (int port : probePorts)
                    candidates.add(ip + ":" + port);
            for (int port : WARP_PORTS)
                candidates.add(accountIp + ":" + port);
            lastProbeCandidates = candidates.size();
            File cfgFile = writeConfig(account, accountIp + ":2408");
            StringBuilder csv = new StringBuilder();
            for (String c : candidates) {
                if (csv.length() > 0) csv.append(',');
                csv.append(c);
            }
            ProcessBuilder pb = new ProcessBuilder(binary.getAbsolutePath(),
                    "probe", cfgFile.getAbsolutePath(), csv.toString());
            pb.redirectErrorStream(true);
            p = pb.start();
            final Process probeProcess = p;
            Thread deadline = new Thread(() -> {
                try { Thread.sleep(12000); } catch (InterruptedException ignored) {}
                destroyQuietly(probeProcess);
            }, "warp-probe-deadline");
            deadline.setDaemon(true);
            deadline.start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (!isCurrent(gen)) break;
                    // PROBE <endpoint> <rtt_ms>
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length == 3 && "PROBE".equals(parts[0])) {
                        long rtt = Long.parseLong(parts[2]);
                        if (rtt >= 0) results.put(parts[1], rtt);
                    } else if (parts.length == 3 && "UDPTEST".equals(parts[0])) {
                        lastUdpTest = (lastUdpTest == null ? "" : lastUdpTest + " ")
                                + parts[1] + "=" + parts[2];
                    }
                }
            } catch (Exception e) {
                Logger.d("Warp", "probe read ended: " + e.getMessage());
            } finally {
                deadline.interrupt();
            }
        } catch (Exception e) {
            Logger.d("Warp", "probe failed: " + e.getMessage());
        } finally {
            if (p != null) destroyQuietly(p);
        }
        if (!results.isEmpty() && isCurrent(gen)) {
            Map.Entry<String, Long> best = results.entrySet().iterator().next();
            prefs().edit()
                    .putString("best_endpoint", best.getKey())
                    .putLong("best_rtt_ms", best.getValue())
                    .putLong("best_endpoint_ts", System.currentTimeMillis())
                    .apply();
            networkChangedSinceProbe = false;
        }
        return results;
    }

    private File writeConfig(JSONObject account, String endpoint) throws Exception {
        JSONObject cfg = new JSONObject();
        cfg.put("private_key_hex", account.getString("private_key_hex"));
        cfg.put("peer_public_key_hex", account.getString("peer_public_key_hex"));
        cfg.put("endpoint", endpoint);
        JSONArray addrs = new JSONArray();
        addrs.put(account.getString("address_v4"));
        String v6 = account.optString("address_v6", "");
        if (!v6.isEmpty()) addrs.put(v6);
        cfg.put("addresses", addrs);
        cfg.put("dns", new JSONArray().put("1.1.1.1").put("1.0.0.1"));
        cfg.put("reserved_b64", account.optString("client_id", ""));
        cfg.put("listen_port", 0);
        cfg.put("mtu", 1280);
        File f = new File(context.getFilesDir(), "warp.json");
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(cfg.toString().getBytes("UTF-8"));
        }
        return f;
    }

    // ---- account persistence ----

    private JSONObject loadAccount() {
        String s = prefs().getString("account_json", null);
        if (s == null) return null;
        try {
            JSONObject a = new JSONObject(s);
            return a.has("private_key_hex") ? a : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void saveAccount(JSONObject account) {
        prefs().edit().putString("account_json", account.toString()).apply();
    }

    public boolean hasAccount() { return loadAccount() != null; }

    public boolean hasReserved() {
        JSONObject a = loadAccount();
        return a != null && !a.optString("client_id", "").isEmpty();
    }

    /** Human-readable account summary for the management dialog. */
    public String accountSummary() {
        JSONObject a = loadAccount();
        if (a == null) return "未注册，开启时自动注册（带 Reserved，推荐）";
        StringBuilder sb = new StringBuilder();
        boolean registered = !a.optString("reg_id", "").isEmpty();
        sb.append(registered ? "已注册账号" : "导入的配置");
        if (a.optString("client_id", "").isEmpty())
            sb.append("，缺 Reserved/client_id（握手可能被服务端丢弃，建议重新注册）");
        else
            sb.append("，含 Reserved");
        String type = a.optString("account_type", "");
        if (!type.isEmpty()) sb.append(" · ").append(type);
        return sb.toString();
    }

    public interface ResultCallback { void onResult(String message); }

    /**
     * Apply a WARP+ license key. Needs a registered account (reg id/token);
     * an imported config has neither, so a fresh free account is registered
     * first (which also fixes missing Reserved), then the license is bound
     * and the config re-fetched. Runs on a worker thread.
     */
    public void applyLicenseAsync(final String licenseKey, final ResultCallback cb) {
        final String key = licenseKey == null ? "" : licenseKey.trim();
        new Thread(() -> {
            String msg;
            try {
                if (key.isEmpty()) throw new Exception("key 为空");
                JSONObject account = loadAccount();
                boolean replaced = false;
                if (account == null || account.optString("reg_id", "").isEmpty()
                        || account.optString("reg_token", "").isEmpty()) {
                    account = register();
                    replaced = true;
                }
                String id = account.getString("reg_id");
                String token = account.getString("reg_token");
                JSONObject resp = httpJson("PUT", API_BASE + "/reg/" + id + "/account",
                        new JSONObject().put("license", key), token);
                JSONObject acct = resp.optJSONObject("account");
                if (acct == null && resp.has("account_type")) acct = resp;
                String type = acct != null ? acct.optString("account_type", "") : "";
                long quota = acct != null ? acct.optLong("quota", -1) : -1;
                // Re-fetch config: client_id/addresses may change with Plus.
                try {
                    JSONObject reg = httpJson("GET", API_BASE + "/reg/" + id, null, token);
                    JSONObject config = reg.optJSONObject("config");
                    if (config != null) {
                        JSONObject peer = config.getJSONArray("peers").getJSONObject(0);
                        JSONObject addresses = config.getJSONObject("interface")
                                .getJSONObject("addresses");
                        account.put("peer_public_key_hex", hex(Base64.decode(
                                peer.getString("public_key"), Base64.DEFAULT)));
                        account.put("address_v4", addresses.getString("v4"));
                        account.put("address_v6", addresses.optString("v6", ""));
                        String cid = config.optString("client_id", "");
                        if (!cid.isEmpty()) account.put("client_id", cid);
                        String ep = peer.getJSONObject("endpoint").optString("v4", "");
                        if (ep.contains(":"))
                            account.put("endpoint_ip", ep.substring(0, ep.lastIndexOf(':')));
                    }
                } catch (Exception e) {
                    Logger.d("Warp", "config refetch after license failed: " + e.getMessage());
                }
                if (!type.isEmpty()) account.put("account_type", type);
                synchronized (WarpManager.this) {
                    boolean wasOn = state == State.ON || state == State.STARTING;
                    stop();
                    saveAccount(account);
                    if (wasOn || isEnabledPref()) start();
                    else setState(State.OFF, "WARP+ key 已绑定，未开启");
                }
                msg = "WARP+ key 已绑定"
                        + (!type.isEmpty() ? "（" + type + "）" : "")
                        + (quota > 0 ? "，流量 " + (quota / 1073741824L) + " GB" : "")
                        + (replaced ? "；原导入配置无注册信息，已换新注册账号" : "");
                appendWarpLog("license applied type=" + type + " quota=" + quota);
            } catch (Throwable e) {
                msg = "WARP+ key 绑定失败：" + e.getMessage();
                appendWarpLog("license failed: " + e.getMessage());
            }
            final String m = msg;
            mainHandler.post(() -> { if (cb != null) cb.onResult(m); });
        }, "warp-license").start();
    }

    /** Append a line to files/warp.log (rotated) for post-mortem reading. */
    public void appendWarpLog(String line) {
        try {
            File f = new File(context.getFilesDir(), "warp.log");
            if (f.exists() && f.length() > 200 * 1024) {
                File old = new File(context.getFilesDir(), "warp.log.1");
                //noinspection ResultOfMethodCallIgnored
                old.delete();
                //noinspection ResultOfMethodCallIgnored
                f.renameTo(old);
            }
            String ts = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            try (FileOutputStream fos = new FileOutputStream(f, true)) {
                fos.write((ts + " " + line + "\n").getBytes("UTF-8"));
            }
        } catch (Throwable ignored) {}
    }

    /** Last chunk of warp.log for the in-app log viewer / copy-out. */
    public String readLogTail() {
        try {
            File f = new File(context.getFilesDir(), "warp.log");
            if (!f.exists()) return "（暂无 warp.log，开一次 WARP 后再看）";
            long len = f.length();
            if (len <= 0) return "";
            int toRead = (int) Math.min(len, 6000L);
            byte[] buf = new byte[toRead];
            int off = 0;
            try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
                long toSkip = len - toRead;
                while (toSkip > 0) {
                    long skipped = fis.skip(toSkip);
                    if (skipped <= 0) break;
                    toSkip -= skipped;
                }
                while (off < buf.length) {
                    int n = fis.read(buf, off, buf.length - off);
                    if (n < 0) break;
                    off += n;
                }
            }
            return new String(buf, 0, off, "UTF-8");
        } catch (Throwable e) {
            return "读取 warp.log 失败：" + e.getMessage();
        }
    }

    public String getLogPath() {
        return new File(context.getFilesDir(), "warp.log").getAbsolutePath();
    }

    /** Drop the stored account and re-register on next start. */
    public synchronized void resetAccount() {
        boolean wasOn = state == State.ON || state == State.STARTING;
        stop();
        prefs().edit().remove("account_json").apply();
        if (wasOn || isEnabledPref()) start();
        else setState(State.OFF, "账号已清除，下次开启时重新注册");
    }

    /**
     * Import a WireGuard/WARP config (wgcf profile text). Recognises
     * PrivateKey, Address, PublicKey, Endpoint and Reserved (comma bytes or
     * base64 client_id). Returns null on success, error message otherwise.
     */
    public synchronized String importConfig(String text) {
        try {
            String priv = null, addr4 = null, addr6 = null, pub = null, endpoint = null, reserved = null;
            for (String rawLine : text.split("\n")) {
                String line = rawLine.trim();
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String key = line.substring(0, eq).trim().toLowerCase(Locale.US);
                String val = line.substring(eq + 1).trim();
                switch (key) {
                    case "privatekey": priv = val; break;
                    case "publickey": pub = val; break;
                    case "endpoint": endpoint = val; break;
                    case "reserved": reserved = val; break;
                    case "address":
                        for (String a : val.split(",")) {
                            a = a.trim().split("/")[0];
                            if (a.contains(":")) addr6 = a; else if (!a.isEmpty()) addr4 = a;
                        }
                        break;
                }
            }
            if (priv == null || pub == null || addr4 == null)
                return "配置缺少 PrivateKey/PublicKey/Address";
            JSONObject account = new JSONObject();
            account.put("private_key_hex", hex(Base64.decode(priv, Base64.DEFAULT)));
            account.put("peer_public_key_hex", hex(Base64.decode(pub, Base64.DEFAULT)));
            account.put("address_v4", addr4);
            if (addr6 != null) account.put("address_v6", addr6);
            if (endpoint != null) {
                String host = endpoint.substring(0, endpoint.lastIndexOf(':')).replace("[", "").replace("]", "");
                account.put("endpoint_ip", host);
            }
            if (reserved != null && !reserved.isEmpty()) {
                if (reserved.contains(",")) {
                    String[] parts = reserved.split(",");
                    byte[] b = new byte[3];
                    for (int i = 0; i < 3 && i < parts.length; i++)
                        b[i] = (byte) Integer.parseInt(parts[i].trim());
                    account.put("client_id", Base64.encodeToString(b, Base64.NO_WRAP));
                } else {
                    account.put("client_id", reserved);
                }
            }
            boolean wasOn = state == State.ON || state == State.STARTING;
            stop();
            saveAccount(account);
            if (wasOn || isEnabledPref()) start();
            else setState(State.OFF, account.has("client_id")
                    ? "已导入配置，未开启"
                    : "已导入配置（未含 Reserved，握手失败时试重新注册），未开启");
            appendWarpLog("config imported client_id="
                    + (account.has("client_id") ? "ok" : "MISSING"));
            return account.has("client_id") ? null
                    : "已导入，但配置缺 Reserved，握手可能失败；建议改用重新注册账号";
        } catch (Exception e) {
            return "导入失败：" + e.getMessage();
        }
    }

    // ---- WARP registration (wgcf-style) ----

    private JSONObject register() throws Exception {
        byte[] priv = X25519.generatePrivateKey();
        byte[] pub = X25519.publicKey(priv);
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        JSONObject body = new JSONObject();
        body.put("key", Base64.encodeToString(pub, Base64.NO_WRAP));
        body.put("install_id", "");
        body.put("fcm_token", "");
        body.put("tos", fmt.format(new Date()));
        body.put("model", "PC");
        body.put("serial_number", hex(X25519.generatePrivateKey()).substring(0, 32));
        body.put("locale", "en_US");

        JSONObject resp = httpJson("POST", API_BASE + "/reg", body, null);
        String id = resp.getString("id");
        String token = resp.getString("token");
        // Enable WARP on the account (best effort; tunnel works without on free tier,
        // but wgcf does this and it flips warp_enabled server-side).
        // warp_enabled must actually flip server-side or the endpoint may
        // drop handshakes for this account; verify and retry once.
        for (int i = 0; i < 2; i++) {
            try {
                httpJson("PATCH", API_BASE + "/reg/" + id,
                        new JSONObject().put("warp_enabled", true), token);
                JSONObject check = httpJson("GET", API_BASE + "/reg/" + id, null, token);
                if (check.optBoolean("warp_enabled", false)) break;
                Logger.d("Warp", "warp_enabled still false after PATCH, retrying");
            } catch (Exception e) {
                Logger.d("Warp", "warp_enabled PATCH failed: " + e.getMessage());
            }
        }
        JSONObject config = resp.getJSONObject("config");
        JSONObject peer = config.getJSONArray("peers").getJSONObject(0);
        JSONObject addresses = config.getJSONObject("interface").getJSONObject("addresses");
        String endpointV4 = peer.getJSONObject("endpoint").optString("v4", "162.159.192.1:0");
        String endpointIp = endpointV4.substring(0, endpointV4.lastIndexOf(':'));

        JSONObject account = new JSONObject();
        account.put("private_key_hex", hex(priv));
        account.put("peer_public_key_hex",
                hex(Base64.decode(peer.getString("public_key"), Base64.DEFAULT)));
        account.put("address_v4", addresses.getString("v4"));
        account.put("address_v6", addresses.optString("v6", ""));
        account.put("client_id", config.optString("client_id", ""));
        account.put("endpoint_ip", endpointIp);
        account.put("reg_id", id);
        account.put("reg_token", token);
        return account;
    }

    private JSONObject httpJson(String method, String url, JSONObject body, String token) throws Exception {
        OkHttpClient client = getDirectApiClient();
        Request.Builder rb = new Request.Builder().url(url)
                .header("User-Agent", "okhttp/3.12.1")
                .header("CF-Client-Version", CF_VERSION)
                .method(method, body == null ? null : RequestBody.create(
                        MediaType.parse("application/json"), body.toString()));
        if (token != null) rb.header("Authorization", "Bearer " + token);
        try (Response resp = client.newCall(rb.build()).execute()) {
            String text = resp.body() != null ? resp.body().string() : "";
            int code = resp.code();
            if (code < 200 || code >= 300)
                throw new Exception("注册接口 HTTP " + code + (code == 429 ? "（被限流，稍后再试或导入已有配置）" : "")
                        + "：" + text.substring(0, Math.min(200, text.length())));
            return new JSONObject(text);
        }
    }

    /** Query exit IP through the SOCKS proxy; updates detail text. */
    public void refreshExitIp() {
        int gen;
        synchronized (this) { gen = generation; }
        refreshExitIp(gen);
    }

    private void refreshExitIp(final int gen) {
        if (!isRunning()) return;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                Proxy proxy = new Proxy(Proxy.Type.SOCKS,
                        new InetSocketAddress("127.0.0.1", socksPort));
                conn = (HttpURLConnection)
                        new URL("https://www.cloudflare.com/cdn-cgi/trace").openConnection(proxy);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                String text = readAll(conn.getInputStream());
                String ip = null, warp = null, loc = null;
                for (String line : text.split("\n")) {
                    if (line.startsWith("ip=")) ip = line.substring(3).trim();
                    else if (line.startsWith("warp=")) warp = line.substring(5).trim();
                    else if (line.startsWith("loc=")) loc = line.substring(4).trim();
                }
                exitIp = ip;
                if (state == State.ON) {
                    setStateIfCurrent(gen, State.ON, onDetail("出口 " + ip
                            + (loc != null ? " (" + loc + ")" : "") + " · warp=" + warp));
                }
            } catch (Throwable e) {
                Logger.d("Warp", "exit ip check failed: " + e.getMessage());
                if (state == State.ON)
                    setStateIfCurrent(gen, State.ON, onDetail("出口 IP 检测失败（隧道可能未通数据）"));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "warp-exitip").start();
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte v : b) sb.append(String.format("%02x", v));
        return sb.toString();
    }
}
