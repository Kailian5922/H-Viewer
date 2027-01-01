package ml.puredark.hviewer.vless;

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
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.warp.ProxyNetworkMonitor;
import ml.puredark.hviewer.warp.WarpManager;
import ml.puredark.hviewer.warp.WebViewProxy;

/**
 * Built-in VLESS/Trojan client: Go sidecar (jniLibs/libvless.so) exposing a
 * local SOCKS5, same contract as libwarp.so. No VpnService slot. Mutually
 * exclusive with WARP. Node links/subscription contain credentials: stored
 * only in private prefs, never logged.
 */
public final class VlessManager {
    private static final String PREFS = "vless_nodes";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_NODES = "nodes";
    private static final String KEY_SELECTED = "selected";
    private static final String KEY_SUB_URL = "sub_url"; // legacy single
    private static final String KEY_SUB_URLS = "sub_urls"; // JSON array
    /** Node field tagging which subscription (or paste) a node came from. */
    private static final String NODE_SOURCE = "sub";
    private static final String SOURCE_PASTE = "paste";
    /** Last chosen proxy mode: "warp" | "vless" (hero switch target). */
    public static final String KEY_MODE = "proxy_mode";
    private static final int MAX_AUTO_RECONNECT = 2;
    private static final long HEALTHY_RESET_MS = 30_000L;

    public enum State { OFF, STARTING, ON, ERROR }

    public interface Listener {
        void onVlessStateChanged(State state, String detail);
    }

    public interface ResultCallback {
        void onResult(String message);
    }

    private static VlessManager instance;
    private static volatile SSLSocketFactory trustAllSslFactory;

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ProxyNetworkMonitor networkMonitor = new ProxyNetworkMonitor();
    private final AtomicBoolean networkCheckInFlight = new AtomicBoolean(false);
    private final AtomicInteger pingBatchSeq = new AtomicInteger(0);

    private volatile State state = State.OFF;
    private volatile boolean autoStartPending = false;
    private volatile String detail = "未开启";
    private volatile int socksPort = -1;
    private volatile String exitIp = null;
    private volatile long latencyMs = -1;
    private volatile long connectedAtMs = 0L;
    private volatile ExecutorService activePingPool = null;
    private Process process;
    private int generation = 0;
    private int autoReconnectAttempts = 0;
    private Runnable pendingReconnect = null;

    private VlessManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public static synchronized VlessManager get(Context context) {
        if (instance == null) instance = new VlessManager(context);
        return instance;
    }

    public static void init(final Context context) {
        try {
            VlessManager m = get(context);
            // Mutual-exclusion guard (see WarpManager.init): both prefs on
            // and mode != vless means WARP wins, VLESS stays off.
            if (m.isEnabledPref() && WarpManager.get(context).isEnabledPref()
                    && !"vless".equals(m.prefs().getString(KEY_MODE, "warp"))) {
                m.prefs().edit().putBoolean(KEY_ENABLED, false).apply();
                Logger.d("Vless", "auto-restore skipped: WARP mode wins");
                return;
            }
            if (m.isEnabledPref() && m.selectedNode() != null) {
                m.autoStartPending = true;
                new Handler(Looper.getMainLooper()).post(() -> {
                    try {
                        if (m.isEnabledPref()) m.start();
                        else m.autoStartPending = false;
                    } catch (Throwable ignored) {
                        m.autoStartPending = false;
                    }
                });
            }
        } catch (Throwable t) {
            Logger.d("Vless", "init failed: " + t);
        }
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isEnabledPref() {
        return prefs().getBoolean(KEY_ENABLED, false);
    }

    public State getState() { return state; }
    public String getDetail() { return detail; }
    public int getSocksPort() { return socksPort; }
    public boolean isRunning() { return state == State.ON && socksPort > 0; }
    public long getLatencyMs() { return latencyMs; }
    public String getSubUrl() { return prefs().getString(KEY_SUB_URL, ""); }

    /** All imported subscription URLs (migrates the legacy single one). */
    public List<String> getSubUrls() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs().getString(KEY_SUB_URLS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                String u = a.optString(i, "").trim();
                if (!u.isEmpty() && !out.contains(u)) out.add(u);
            }
        } catch (Exception ignored) {}
        if (out.isEmpty()) {
            String legacy = getSubUrl().trim();
            if (!legacy.isEmpty()) out.add(legacy);
        }
        return out;
    }

    /** Stable per-subscription tag stored on its nodes (never the URL). */
    private static String sourceId(String url) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(url.trim().getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder("sub:");
            for (int i = 0; i < 6; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Exception e) {
            return "sub:" + url.trim().hashCode();
        }
    }

    private static String nodeIdentity(JSONObject n) {
        if (n == null) return "";
        return n.optString("protocol") + "|" + n.optString("server") + "|"
                + n.optInt("port") + "|" + n.optString("uuid") + "|"
                + n.optString("name");
    }

    public void addListener(Listener l) { listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    private void setState(State s, String d) {
        state = s;
        detail = d;
        synchronized (this) { notifyAll(); }
        mainHandler.post(() -> {
            for (Listener l : listeners) l.onVlessStateChanged(s, d);
        });
    }

    /** Same log file/entry as WARP (files/warp.log); never log uuid/sub url. */
    private void log(String line) {
        try { WarpManager.get(context).appendWarpLog("vless " + line); }
        catch (Throwable ignored) {}
        Logger.d("Vless", line);
    }

    // ---------- nodes ----------

    public JSONArray nodes() {
        try {
            return new JSONArray(prefs().getString(KEY_NODES, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public int selectedIndex() {
        int i = prefs().getInt(KEY_SELECTED, 0);
        return i >= 0 && i < nodes().length() ? i : 0;
    }

    public JSONObject selectedNode() {
        JSONArray n = nodes();
        return n.length() == 0 ? null : n.optJSONObject(selectedIndex());
    }

    public String selectedName() {
        JSONObject n = selectedNode();
        return n == null ? "" : n.optString("name", "节点");
    }

    public synchronized void selectNode(int index) {
        prefs().edit().putInt(KEY_SELECTED, index).apply();
        log("select node=" + selectedName());
        if (isEnabledPref()) {
            stopInternal();
            start();
        }
    }

    /** Source tag of an existing node; untagged legacy nodes belong to the
     *  legacy single subscription (or paste when there was none). */
    private String effectiveSource(JSONObject n) {
        String s = n == null ? "" : n.optString(NODE_SOURCE, "");
        if (!s.isEmpty()) return s;
        String legacy = getSubUrl().trim();
        return legacy.isEmpty() ? SOURCE_PASTE : sourceId(legacy);
    }

    public int nodeCountForSub(String url) {
        String id = sourceId(url);
        int c = 0;
        JSONArray all = nodes();
        for (int i = 0; i < all.length(); i++)
            if (id.equals(effectiveSource(all.optJSONObject(i)))) c++;
        return c;
    }

    /** Count nodes for each subscription URL in a single pass over the node list. */
    public synchronized java.util.Map<String, Integer> nodeCountsBySub(List<String> urls) {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        if (urls == null || urls.isEmpty()) return counts;
        java.util.Map<String, String> idToUrl = new java.util.HashMap<>();
        for (String u : urls) {
            if (u == null) continue;
            counts.put(u, 0);
            idToUrl.put(sourceId(u), u);
        }
        JSONArray all = nodes();
        for (int i = 0; i < all.length(); i++) {
            String src = effectiveSource(all.optJSONObject(i));
            String url = idToUrl.get(src);
            if (url != null) {
                counts.put(url, counts.get(url) + 1);
            }
        }
        return counts;
    }

    /**
     * Parse subscription text (clash YAML / base64 / share links) and merge
     * it into the node list: nodes from other subscriptions (or pasted
     * nodes) are kept, this source's old nodes are replaced, duplicates
     * across sources are dropped, and the current selection is preserved
     * when its node survives. Returns the number of nodes this source
     * contributed (>= 0 on parse success), or -1 if no nodes were parsed.
     */
    public synchronized int importNodes(String text, String subUrl) {
        JSONArray parsed = parseNodes(text);
        if (parsed.length() == 0) {
            log("import failed parsed=0");
            return -1;
        }
        String source = subUrl != null ? sourceId(subUrl) : SOURCE_PASTE;
        String selectedIdentity = nodeIdentity(selectedNode());

        JSONArray merged = new JSONArray();
        java.util.Set<String> seen = new java.util.HashSet<>();
        JSONArray existing = nodes();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject n = existing.optJSONObject(i);
            if (n == null) continue;
            String eff = effectiveSource(n);
            if (source.equals(eff)) continue;
            // Stamp explicit source onto untagged legacy nodes before KEY_SUB_URL changes.
            if (n.optString(NODE_SOURCE, "").isEmpty() && !eff.isEmpty()) {
                try { n.put(NODE_SOURCE, eff); } catch (Exception ignored) {}
            }
            if (seen.add(nodeIdentity(n))) merged.put(n);
        }
        int contributed = 0;
        for (int i = 0; i < parsed.length(); i++) {
            JSONObject n = parsed.optJSONObject(i);
            if (n == null) continue;
            try { n.put(NODE_SOURCE, source); } catch (Exception ignored) {}
            if (seen.add(nodeIdentity(n))) {
                merged.put(n);
                contributed++;
            }
        }
        int newSelected = 0;
        for (int i = 0; i < merged.length(); i++) {
            if (selectedIdentity.equals(nodeIdentity(merged.optJSONObject(i)))) {
                newSelected = i;
                break;
            }
        }
        SharedPreferences.Editor e = prefs().edit()
                .putString(KEY_NODES, merged.toString())
                .putInt(KEY_SELECTED, newSelected)
                .putString("latencies", "[]");
        if (subUrl != null) {
            List<String> urls = getSubUrls();
            if (!urls.contains(subUrl.trim())) urls.add(subUrl.trim());
            e.putString(KEY_SUB_URLS, new JSONArray(urls).toString());
            e.putString(KEY_SUB_URL, subUrl.trim());
        }
        e.apply();
        log("imported nodes=" + contributed + " total=" + merged.length()
                + (subUrl != null ? " source=subscription subs=" + getSubUrls().size()
                                   : " source=paste"));
        return contributed;
    }

    /** Remove one subscription and the nodes it contributed. */
    public synchronized int removeSubscription(String url) {
        String id = sourceId(url);
        String selectedIdentity = nodeIdentity(selectedNode());
        JSONArray kept = new JSONArray();
        int removed = 0;
        JSONArray existing = nodes();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject n = existing.optJSONObject(i);
            if (n == null) continue;
            String eff = effectiveSource(n);
            if (id.equals(eff)) {
                removed++;
            } else {
                // Stamp explicit source onto untagged legacy nodes before KEY_SUB_URL changes.
                if (n.optString(NODE_SOURCE, "").isEmpty() && !eff.isEmpty()) {
                    try { n.put(NODE_SOURCE, eff); } catch (Exception ignored) {}
                }
                kept.put(n);
            }
        }
        List<String> urls = getSubUrls();
        urls.remove(url.trim());
        int newSelected = 0;
        for (int i = 0; i < kept.length(); i++) {
            if (selectedIdentity.equals(nodeIdentity(kept.optJSONObject(i)))) {
                newSelected = i;
                break;
            }
        }
        boolean wasEnabled = isEnabledPref();
        SharedPreferences.Editor ed = prefs().edit()
                .putString(KEY_NODES, kept.toString())
                .putInt(KEY_SELECTED, newSelected)
                .putString(KEY_SUB_URLS, new JSONArray(urls).toString())
                .putString(KEY_SUB_URL, urls.isEmpty() ? "" : urls.get(urls.size() - 1))
                .putString("latencies", "[]");
        if (kept.length() == 0) {
            ed.putBoolean(KEY_ENABLED, false);
        }
        ed.apply();
        log("subscription removed nodes=" + removed + " total=" + kept.length()
                + " subs=" + urls.size());
        if (wasEnabled) {
            stopInternal();
            if (kept.length() > 0) start();
        }
        return removed;
    }

    public void importSubscriptionUrl(final String url, final ResultCallback cb) {
        importSubscriptionUrls(java.util.Collections.singletonList(url), cb);
    }

    /** Fetch and merge several subscriptions one by one (each keeps its
     *  own nodes; failures don't roll back the ones that succeeded). */
    public void importSubscriptionUrls(final List<String> urls, final ResultCallback cb) {
        new Thread(() -> {
            int okSubs = 0;
            int totalNodes = 0;
            String lastError = null;
            for (String url : urls) {
                String err = fetchAndImport(url);
                if (err == null) {
                    okSubs++;
                    totalNodes += nodeCountForSub(url);
                } else {
                    lastError = err;
                }
            }
            if (okSubs > 0 && isEnabledPref()) {
                stopInternal();
                start();
            }
            final String msg;
            if (urls.size() == 1) {
                msg = okSubs == 1 ? "已导入 " + totalNodes + " 个节点（共 "
                        + nodes().length() + "）" : lastError;
            } else if (okSubs == urls.size()) {
                msg = "已导入 " + okSubs + " 个订阅，共 " + nodes().length() + " 个节点";
            } else {
                msg = "导入 " + okSubs + "/" + urls.size() + " 个订阅，共 "
                        + nodes().length() + " 个节点"
                        + (lastError != null ? "；" + lastError : "");
            }
            mainHandler.post(() -> cb.onResult(msg));
        }, "vless-sub").start();
    }

    /** Returns null on success, otherwise an error message. */
    private String fetchAndImport(final String url) {
            String msg;
            try {
                // Plain http subscriptions are allowed (manifest
                // usesCleartextTraffic); follow redirects manually so
                // http->https hops work too.
                String current = url;
                String body = null;
                int code = -1;
                for (int hop = 0; hop < 6; hop++) {
                    HttpURLConnection c = null;
                    try {
                        c = (HttpURLConnection) new URL(current).openConnection();
                        c.setConnectTimeout(15000);
                        c.setReadTimeout(20000);
                        c.setInstanceFollowRedirects(false);
                        c.setRequestProperty("User-Agent", "clash.meta");
                        c.setRequestProperty("Accept", "*/*");
                        code = c.getResponseCode();
                        if (code >= 300 && code < 400) {
                            String loc = c.getHeaderField("Location");
                            if (loc == null) break;
                            current = new URL(new URL(current), loc).toString();
                            continue;
                        }
                        StringBuilder sb = new StringBuilder();
                        java.io.InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                        if (in != null) {
                            try (BufferedReader r = new BufferedReader(
                                    new InputStreamReader(in, "UTF-8"))) {
                                char[] buf = new char[8192];
                                int n;
                                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
                            }
                        }
                        body = sb.toString();
                        break;
                    } finally {
                        if (c != null) c.disconnect();
                    }
                }
                log("subscription fetch http=" + code + " bytes="
                        + (body == null ? 0 : body.length())
                        + " format=" + sniffFormat(body));
                if (code >= 400 || body == null) {
                    msg = "订阅拉取失败：HTTP " + code;
                } else {
                    int count = importNodes(body, url);
                    // count >= 0 means nodes were parsed (0 if all were duplicates of existing subs).
                    msg = (count >= 0) ? null
                            : "订阅里没解析到节点（" + sniffFormat(body) + "）";
                }
            } catch (Exception e) {
                log("subscription fetch failed: " + e.getClass().getSimpleName()
                        + ": " + e.getMessage());
                msg = "订阅拉取失败：" + e.getMessage();
            }
            return msg;
    }

    private static String sniffFormat(String body) {
        if (body == null || body.trim().isEmpty()) return "empty";
        String t = body.trim();
        if (t.contains("proxies:")) return "clash-yaml";
        if (t.contains("vless://") || t.contains("trojan://")) return "share-links";
        if (t.startsWith("{")) return "json";
        return "base64-or-other";
    }

    static JSONArray parseNodes(String text) {
        JSONArray out = new JSONArray();
        if (text == null) return out;
        text = text.trim();
        // base64 blob of share links
        if (!text.contains("://") && !text.contains("proxies:")) {
            try {
                String dec = new String(Base64.decode(text, Base64.DEFAULT), "UTF-8");
                if (dec.contains("://")) text = dec;
            } catch (Exception ignored) {}
        }
        if (text.contains("proxies:")) {
            parseClash(text, out);
        } else {
            for (String line : text.split("\\s+")) {
                JSONObject n = parseShareLink(line.trim());
                if (n != null) out.put(n);
            }
        }
        return out;
    }

    /**
     * Clash YAML proxies: keys may be in any order (3x-ui emits alphabetical,
     * name is NOT first), ws-opts/reality-opts nest path/Host/public-key,
     * and some panels use single-line flow style "- {name: ..., type: ...}".
     */
    private static void parseClash(String text, JSONArray out) {
        // isolate the proxies: section (stop at next top-level key)
        String section = text;
        int start = text.indexOf("\nproxies:");
        if (start < 0 && text.startsWith("proxies:")) start = -1;
        if (start >= 0 || text.startsWith("proxies:")) {
            section = text.substring(start + 1);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\n(?=[A-Za-z][\\w-]*:)").matcher(section);
            if (m.find()) section = section.substring(0, m.start());
        }
        // split into per-proxy blocks on list-item lines
        java.util.List<String> blocks = new ArrayList<>();
        StringBuilder cur = null;
        for (String line : section.split("\n")) {
            if (line.matches("^\\s*-\\s+.*") && !line.matches("^\\s*-\\s+\\d.*")) {
                if (cur != null) blocks.add(cur.toString());
                cur = new StringBuilder(line.replaceFirst("^\\s*-\\s+", "")).append('\n');
            } else if (cur != null) {
                cur.append(line).append('\n');
            }
        }
        if (cur != null) blocks.add(cur.toString());

        for (String raw : blocks) {
            String b = raw;
            // flow style: {name: x, type: vless, ws-opts: {path: "/a,b"}} -> one key per line
            String trimmed = b.trim();
            if (trimmed.startsWith("{")) {
                b = flattenFlowYaml(trimmed);
            }
            String type = yamlVal(b, "type");
            if (!"vless".equals(type) && !"trojan".equals(type)) continue;
            String network = yamlVal(b, "network");
            if (network != null && !"ws".equals(network) && !"tcp".equals(network)) continue;
            try {
                JSONObject n = new JSONObject();
                String name = yamlVal(b, "name");
                n.put("name", name == null ? "节点" : name);
                n.put("protocol", type);
                n.put("server", yamlVal(b, "server"));
                n.put("port", Integer.parseInt(yamlVal(b, "port")));
                n.put("uuid", "trojan".equals(type) ? yamlVal(b, "password") : yamlVal(b, "uuid"));
                n.put("ws", "ws".equals(network));
                n.put("tls", "true".equals(yamlVal(b, "tls")) || "trojan".equals(type));
                n.put("skip_verify", "true".equals(yamlVal(b, "skip-cert-verify")));
                String sni = yamlVal(b, "servername");
                if (sni == null) sni = yamlVal(b, "sni");
                n.put("sni", sni == null ? "" : sni);
                // ws path/host may nest under ws-opts / headers
                String path = yamlVal(b, "path");
                n.put("path", path == null ? "/" : path);
                String host = yamlVal(b, "Host");
                if (host == null) host = yamlVal(b, "host");
                n.put("host", host == null ? n.optString("sni") : host);
                // REALITY (nested reality-opts: public-key / short-id)
                String pubKey = yamlVal(b, "public-key");
                n.put("reality", pubKey != null && !pubKey.isEmpty());
                n.put("public_key", orEmpty(pubKey));
                n.put("short_id", orEmpty(yamlVal(b, "short-id")));
                n.put("flow", orEmpty(yamlVal(b, "flow")));
                n.put("fingerprint", orEmpty(yamlVal(b, "client-fingerprint")));
                if (n.optString("server").isEmpty() || n.optString("uuid").isEmpty()) continue;
                out.put(n);
            } catch (Exception ignored) {}
        }
    }

    /** Flatten inline Clash flow YAML into newline-separated key/value lines without breaking quoted values. */
    private static String flattenFlowYaml(String raw) {
        StringBuilder sb = new StringBuilder(raw.length() + 16);
        char quote = 0;
        boolean escape = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (escape) {
                sb.append(c);
                escape = false;
                continue;
            }
            if (quote != 0) {
                if (c == '\\' && quote == '"') {
                    sb.append(c);
                    escape = true;
                } else {
                    if (c == quote) quote = 0;
                    sb.append(c);
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                sb.append(c);
            } else if (c == '{' || c == '}' || c == ',') {
                sb.append('\n');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Region label parsed from node name, for grouped picker display. */
    public static String regionOf(String name) {
        if (name == null) return "其他";
        String[][] regions = {
                {"香港", "香港", "Hong Kong", "HK", "🇭🇰"},
                {"台湾", "台湾", "台灣", "Taiwan", "TW", "🇹🇼"},
                {"日本", "日本", "Japan", "JP", "东京", "大阪", "🇯🇵"},
                {"韩国", "韩国", "韓國", "Korea", "KR", "首尔", "🇰🇷"},
                {"新加坡", "新加坡", "Singapore", "SG", "狮城", "🇸🇬"},
                {"美国", "美国", "美國", "United States", "USA", "US", "洛杉矶", "圣何塞", "🇺🇸"},
                {"英国", "英国", "United Kingdom", "UK", "伦敦", "🇬🇧"},
                {"德国", "德国", "Germany", "DE", "法兰克福", "🇩🇪"},
                {"法国", "法国", "France", "FR", "巴黎", "🇫🇷"},
                {"荷兰", "荷兰", "Netherlands", "NL", "阿姆斯特丹", "🇳🇱"},
                {"加拿大", "加拿大", "Canada", "CA", "🇨🇦"},
                {"澳大利亚", "澳大利亚", "澳洲", "Australia", "AU", "悉尼", "🇦🇺"},
                {"印度", "印度", "India", "IN", "🇮🇳"},
                {"俄罗斯", "俄罗斯", "Russia", "RU", "🇷🇺"},
        };
        for (String[] r : regions) {
            for (int i = 1; i < r.length; i++) {
                String kw = r[i];
                if (kw.length() == 2 && kw.equals(kw.toUpperCase())) {
                    // country code: match as standalone token
                    if (name.matches("(?i).*(^|[^A-Za-z])" + kw + "([^A-Za-z]|$).*")) return r[0];
                } else if (name.contains(kw)) {
                    return r[0];
                }
            }
        }
        return "其他";
    }

    private static String yamlVal(String block, String key) {
        for (String line : block.split("\n")) {
            String t = line.trim();
            if (t.startsWith(key + ":")) {
                String v = t.substring(key.length() + 1).trim();
                if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\""))
                        || (v.startsWith("'") && v.endsWith("'")))) {
                    v = v.substring(1, v.length() - 1);
                }
                return v;
            }
        }
        return null;
    }

    private static String orEmpty(String s) { return s == null ? "" : s; }

    private static JSONObject parseShareLink(String link) {
        try {
            boolean vless = link.startsWith("vless://");
            boolean trojan = link.startsWith("trojan://");
            if (!vless && !trojan) return null;
            String rest = link.substring(link.indexOf("://") + 3);
            String name = "节点";
            int hash = rest.indexOf('#');
            if (hash >= 0) {
                name = URLDecoder.decode(rest.substring(hash + 1), "UTF-8");
                rest = rest.substring(0, hash);
            }
            String query = "";
            int q = rest.indexOf('?');
            if (q >= 0) {
                query = rest.substring(q + 1);
                rest = rest.substring(0, q);
            }
            int at = rest.lastIndexOf('@');
            String uuid = URLDecoder.decode(rest.substring(0, at), "UTF-8");
            String hostPort = rest.substring(at + 1);
            int colon = hostPort.lastIndexOf(':');
            String server = hostPort.substring(0, colon);
            if (server.startsWith("[") && server.endsWith("]") && server.length() > 2) {
                server = server.substring(1, server.length() - 1);
            }
            int port = Integer.parseInt(hostPort.substring(colon + 1).replace("/", ""));
            java.util.Map<String, String> p = new java.util.HashMap<>();
            for (String kv : query.split("&")) {
                int eq = kv.indexOf('=');
                if (eq > 0) p.put(kv.substring(0, eq),
                        URLDecoder.decode(kv.substring(eq + 1), "UTF-8"));
            }
            JSONObject n = new JSONObject();
            n.put("name", name);
            n.put("protocol", vless ? "vless" : "trojan");
            n.put("server", server);
            n.put("port", port);
            n.put("uuid", uuid);
            n.put("ws", "ws".equals(p.get("type")));
            n.put("tls", "tls".equals(p.get("security"))
                    || "reality".equals(p.get("security")) || trojan);
            n.put("reality", "reality".equals(p.get("security")));
            n.put("public_key", orEmpty(p.get("pbk")));
            n.put("short_id", orEmpty(p.get("sid")));
            n.put("flow", orEmpty(p.get("flow")));
            n.put("fingerprint", orEmpty(p.get("fp")));
            n.put("skip_verify", "1".equals(p.get("allowInsecure")));
            n.put("sni", orEmpty(p.get("sni")));
            n.put("host", orEmpty(p.get("host")));
            if (n.optString("host").isEmpty()) n.put("host", n.optString("sni"));
            String path = orEmpty(p.get("path"));
            if (path.isEmpty()) path = "/";
            if (p.containsKey("ed") && !path.contains("ed=")) {
                path += (path.contains("?") ? "&" : "?") + "ed=" + p.get("ed");
            }
            n.put("path", path);
            return n;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- latency (TCP+TLS handshake, no process spawn) ----------

    public interface LatencyCallback {
        void onLatency(int index, long ms);
    }

    /** Last measured latency per node index (-1 unknown/timeout), persisted. */
    public long[] cachedLatencies() {
        long[] out = new long[nodes().length()];
        java.util.Arrays.fill(out, -1);
        try {
            JSONArray a = new JSONArray(prefs().getString("latencies", "[]"));
            for (int i = 0; i < Math.min(a.length(), out.length); i++) out[i] = a.optLong(i, -1);
        } catch (Exception ignored) {}
        return out;
    }

    private void saveLatencies(java.util.concurrent.atomic.AtomicLongArray results) {
        synchronized (this) {
            try {
                JSONArray a = new JSONArray();
                for (int i = 0; i < results.length(); i++) {
                    a.put(results.get(i));
                }
                prefs().edit().putString("latencies", a.toString()).apply();
            } catch (Exception ignored) {}
        }
    }

    public void cancelPing() {
        pingBatchSeq.incrementAndGet();
        ExecutorService prev = activePingPool;
        activePingPool = null;
        if (prev != null) {
            try { prev.shutdownNow(); } catch (Throwable ignored) {}
        }
    }

    public void pingAll(final LatencyCallback cb) {
        pingAll(nodes(), cb);
    }

    public void pingAll(final JSONArray snapshot, final LatencyCallback cb) {
        final JSONArray nodes = snapshot != null ? snapshot : nodes();
        final int total = nodes.length();
        final int batch = pingBatchSeq.incrementAndGet();
        ExecutorService prev = activePingPool;
        if (prev != null) {
            try { prev.shutdownNow(); } catch (Throwable ignored) {}
        }
        log("ping start nodes=" + total);
        if (total == 0) {
            activePingPool = null;
            saveLatencies(new java.util.concurrent.atomic.AtomicLongArray(0));
            return;
        }
        final long pingStart = System.currentTimeMillis();
        final java.util.concurrent.atomic.AtomicLongArray batchResults =
                new java.util.concurrent.atomic.AtomicLongArray(total);
        for (int i = 0; i < total; i++) {
            batchResults.set(i, -1L);
        }
        final java.util.concurrent.atomic.AtomicInteger pingDone =
                new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger pingOk =
                new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicLong pingBest =
                new java.util.concurrent.atomic.AtomicLong(Long.MAX_VALUE);
        final java.util.concurrent.atomic.AtomicReference<String> pingBestName =
                new java.util.concurrent.atomic.AtomicReference<>("");
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(32, Math.max(1, total)));
        activePingPool = pool;
        for (int i = 0; i < total; i++) {
            final int idx = i;
            final JSONObject node = nodes.optJSONObject(i);
            pool.execute(() -> {
                if (pingBatchSeq.get() != batch) return;
                long ms = -1L;
                try {
                    ms = pingNode(node);
                    if (pingBatchSeq.get() != batch) return;
                    if (ms >= 0) {
                        pingOk.incrementAndGet();
                        synchronized (pingBest) {
                            if (ms < pingBest.get()) {
                                pingBest.set(ms);
                                pingBestName.set(node == null ? ""
                                        : node.optString("name", ""));
                            }
                        }
                    }
                    batchResults.set(idx, ms);
                } finally {
                    if (pingBatchSeq.get() == batch) {
                        final long measured = ms;
                        if (pingDone.incrementAndGet() == total) {
                            if (nodes().length() == total) {
                                saveLatencies(batchResults);
                            }
                            log("ping done nodes=" + total
                                    + " responded=" + pingOk.get()
                                    + (pingOk.get() > 0
                                        ? " fastest=" + pingBestName.get() + " "
                                            + pingBest.get() + "ms" : "")
                                    + " took=" + (System.currentTimeMillis() - pingStart) + "ms");
                        }
                        if (cb != null) {
                            mainHandler.post(() -> {
                                if (pingBatchSeq.get() == batch) {
                                    cb.onLatency(idx, measured);
                                }
                            });
                        }
                    }
                }
            });
        }
        pool.shutdown();
    }

    private static SSLSocketFactory getTrustAllSslSocketFactory() {
        SSLSocketFactory existing = trustAllSslFactory;
        if (existing != null) return existing;
        synchronized (VlessManager.class) {
            if (trustAllSslFactory != null) return trustAllSslFactory;
            try {
                X509TrustManager tm = new X509TrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] c, String a) {}
                    @Override public void checkServerTrusted(X509Certificate[] c, String a) {}
                    @Override public X509Certificate[] getAcceptedIssuers() {
                        return new X509Certificate[0];
                    }
                };
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, new TrustManager[]{tm}, new SecureRandom());
                trustAllSslFactory = ctx.getSocketFactory();
                return trustAllSslFactory;
            } catch (Exception e) {
                return (SSLSocketFactory) SSLSocketFactory.getDefault();
            }
        }
    }

    static long pingNode(JSONObject node) {
        if (node == null) return -1;
        String server = node.optString("server");
        if (server.isEmpty()) return -1;
        int port = node.optInt("port", 443);
        long start = System.currentTimeMillis();
        Socket s = new Socket();
        SSLSocket ssl = null;
        try {
            s.connect(new InetSocketAddress(server, port), 5000);
            // REALITY expects a uTLS ClientHello with encrypted shortId/publicKey;
            // standard Java TLS handshake frequently gets reset/rejected even on
            // fast REALITY nodes, so measure TCP connect RTT for REALITY nodes.
            if (node.optBoolean("tls") && !node.optBoolean("reality")) {
                SSLSocketFactory f = node.optBoolean("skip_verify")
                        ? getTrustAllSslSocketFactory()
                        : (SSLSocketFactory) SSLSocketFactory.getDefault();
                ssl = (SSLSocket) f.createSocket(s, server, port, true);
                String sni = node.optString("sni");
                if (!sni.isEmpty()) {
                    SSLParameters params = ssl.getSSLParameters();
                    List<javax.net.ssl.SNIServerName> names = new ArrayList<>();
                    names.add(new SNIHostName(sni));
                    params.setServerNames(names);
                    ssl.setSSLParameters(params);
                }
                ssl.setSoTimeout(5000);
                ssl.startHandshake();
            }
            return System.currentTimeMillis() - start;
        } catch (Exception e) {
            return -1;
        } finally {
            if (ssl != null) {
                try { ssl.close(); } catch (Exception ignored) {}
            }
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    // ---------- process ----------

    public void setEnabled(boolean enabled) {
        if (enabled) {
            // Disable peer proxy outside synchronized(this) to avoid AB-BA lock inversion
            // with WarpManager.setEnabled(true).
            WarpManager.get(context).setEnabled(false);
        }
        synchronized (this) {
            prefs().edit().putBoolean(KEY_ENABLED, enabled)
                    .putString(KEY_MODE, "vless").apply();
            if (enabled) {
                start();
            } else {
                stopInternal();
            }
        }
    }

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
        startInternalTrigger(true, null);
    }

    private synchronized void startInternalTrigger(boolean resetReconnect, String customStatus) {
        autoStartPending = false;
        cancelPendingReconnectLocked();
        if (resetReconnect) autoReconnectAttempts = 0;
        if (state == State.STARTING || state == State.ON) return;
        JSONObject node = selectedNode();
        if (node == null) {
            log("start failed: no node imported");
            setState(State.ERROR, "还没导入节点，先导入订阅");
            return;
        }
        log("start node=" + node.optString("name")
                + " server=" + node.optString("server") + ":" + node.optInt("port", 443)
                + " protocol=" + node.optString("protocol", "vless")
                + " ws=" + node.optBoolean("ws") + " tls=" + node.optBoolean("tls"));
        final int gen = ++generation;
        ensureNetworkMonitor();
        setState(State.STARTING, customStatus != null
                ? customStatus : "正在连接 " + node.optString("name") + "…");
        new Thread(() -> startInternal(gen, node), "vless-start").start();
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
            log("network " + (switched ? "switched" : "restored")
                    + " while in ERROR -> auto-retrying");
            startInternalTrigger(true, "网络恢复，正在重连 VLESS…");
            return;
        }
        if (curState != State.ON || port <= 0) return;
        if (!networkCheckInFlight.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                boolean healthy = ProxyNetworkMonitor.probeSocksHealth(port, 3000);
                if (healthy) {
                    log("network changed, VLESS tunnel still healthy");
                    HViewerHttpClient.evictConnections();
                    return;
                }
                log("network changed, VLESS tunnel unhealthy -> reconnecting");
                reconnectForNetworkSwitch(expectedGen);
            } finally {
                networkCheckInFlight.set(false);
            }
        }, "vless-netcheck");
        t.setDaemon(true);
        t.start();
    }

    private synchronized void reconnectForNetworkSwitch(int expectedGen) {
        if (expectedGen != generation || !isEnabledPref() || state != State.ON) return;
        JSONObject node = selectedNode();
        if (node == null) return;
        cancelPendingReconnectLocked();
        cleanupProcessOnlyLocked();
        autoReconnectAttempts = 0;
        final int gen = ++generation;
        setState(State.STARTING, "网络切换，正在重连 " + node.optString("name") + "…");
        new Thread(() -> startInternal(gen, node), "vless-start").start();
    }

    private void cleanupProcessOnlyLocked() {
        if (process != null) {
            Process p = process;
            process = null;
            try { p.getOutputStream().close(); } catch (Exception ignored) {}
            try { p.destroy(); } catch (Exception ignored) {}
        }
        socksPort = -1;
        exitIp = null;
        latencyMs = -1;
        connectedAtMs = 0L;
        WebViewProxy.clear();
        HViewerHttpClient.evictConnections();
    }

    public synchronized void stopInternal() {
        autoStartPending = false;
        cancelPendingReconnectLocked();
        autoReconnectAttempts = 0;
        generation++;
        networkMonitor.stop();
        cleanupProcessOnlyLocked();
        if (state != State.OFF) {
            log("stopped");
            setState(State.OFF, "未开启");
        }
    }

    /** Xray config for REALITY+Vision nodes (libvless.so cannot do REALITY). */
    private JSONObject xrayConfig(JSONObject node, int port) throws Exception {
        JSONObject user = new JSONObject()
                .put("id", node.optString("uuid"))
                .put("encryption", "none");
        String flow = node.optString("flow");
        if (!flow.isEmpty()) user.put("flow", flow);
        JSONObject vnext = new JSONObject()
                .put("address", node.optString("server"))
                .put("port", node.optInt("port", 443))
                .put("users", new JSONArray().put(user));
        JSONObject reality = new JSONObject()
                .put("serverName", node.optString("sni"))
                .put("fingerprint", node.optString("fingerprint").isEmpty()
                        ? "chrome" : node.optString("fingerprint"))
                .put("publicKey", node.optString("public_key"))
                .put("shortId", node.optString("short_id"))
                .put("spiderX", "/");
        JSONObject stream = new JSONObject()
                .put("network", "tcp")
                .put("security", "reality")
                .put("realitySettings", reality);
        JSONObject outbound = new JSONObject()
                .put("protocol", "vless")
                .put("settings", new JSONObject().put("vnext", new JSONArray().put(vnext)))
                .put("streamSettings", stream);
        JSONObject inbound = new JSONObject()
                .put("listen", "127.0.0.1")
                .put("port", port)
                .put("protocol", "socks")
                .put("settings", new JSONObject().put("udp", true));
        return new JSONObject()
                .put("log", new JSONObject().put("loglevel", "warning"))
                .put("inbounds", new JSONArray().put(inbound))
                .put("outbounds", new JSONArray().put(outbound));
    }

    private static int freePort() throws Exception {
        java.net.ServerSocket ss = new java.net.ServerSocket(0);
        int port = ss.getLocalPort();
        ss.close();
        return port;
    }

    private void startInternal(int gen, JSONObject node) {
        try {
            boolean reality = node.optBoolean("reality");
            JSONObject cfg;
            String binaryName;
            int presetPort = -1;
            if (reality) {
                presetPort = freePort();
                cfg = xrayConfig(node, presetPort);
                binaryName = "libxray.so";
                log("reality node, using xray sidecar socks=127.0.0.1:" + presetPort);
            } else {
                cfg = new JSONObject(node.toString());
                cfg.remove("name");
                cfg.put("listen_port", 0);
                binaryName = "libvless.so";
            }
            File cfgFile = new File(context.getCacheDir(), "vless.json");
            try (FileOutputStream fos = new FileOutputStream(cfgFile)) {
                fos.write(cfg.toString().getBytes("UTF-8"));
            }
            File binary = new File(context.getApplicationInfo().nativeLibraryDir, binaryName);
            if (!binary.exists()) {
                log("FAILED sidecar missing: " + binaryName);
                synchronized (this) {
                    if (gen == generation) {
                        setState(State.ERROR, "REALITY 节点需要 arm64 设备（xray 核心缺失）");
                    }
                }
                return;
            }
            Process p = new ProcessBuilder(binary.getAbsolutePath(),
                    cfgFile.getAbsolutePath()).start();
            synchronized (this) {
                if (gen != generation) {
                    p.destroy();
                    return;
                }
                process = p;
                if (presetPort > 0) socksPort = presetPort;
            }
            Thread err = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(p.getErrorStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) log("go: " + line);
                } catch (Exception ignored) {}
            }, "vless-stderr");
            err.setDaemon(true);
            err.start();

            AtomicBoolean ready = new AtomicBoolean(false);
            Thread deadline = new Thread(() -> {
                try { Thread.sleep(30000); } catch (InterruptedException ignored) {}
                if (!ready.get()) p.destroy();
            }, "vless-deadline");
            deadline.setDaemon(true);
            deadline.start();

            BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream()));
            boolean handoffToDrain = false;
            boolean ok = false;
            int resolvedPort = presetPort;
            try {
                String line;
                while ((line = out.readLine()) != null) {
                    if (line.startsWith("READY ")) {
                        resolvedPort = Integer.parseInt(line.substring(6).trim());
                        ok = true;
                        break;
                    }
                    if (line.trim().equals("READY")) { // xray sidecar, port preset
                        ok = true;
                        break;
                    }
                    if (line.startsWith("READY_NOHS")) break;
                }
                ready.set(true);
                deadline.interrupt();
                synchronized (this) {
                    if (gen != generation) {
                        try { p.destroy(); } catch (Exception ignored) {}
                        return;
                    }
                    if (!ok) {
                        log("FAILED node=" + node.optString("name")
                                + " (sidecar handshake check failed)");
                        cleanupProcessOnlyLocked();
                        setState(State.ERROR, "节点连接失败，换个节点试试");
                        return;
                    }
                    socksPort = resolvedPort;
                }
                Thread drain = new Thread(() -> {
                    try (BufferedReader r = out) {
                        while (r.readLine() != null) {}
                    } catch (Exception ignored) {}
                }, "vless-stdout");
                drain.setDaemon(true);
                handoffToDrain = true;
                drain.start();
            } finally {
                ready.set(true);
                deadline.interrupt();
                if (!handoffToDrain) {
                    try { out.close(); } catch (Exception ignored) {}
                }
            }
            Thread watch = new Thread(() -> {
                try {
                    int code = p.waitFor();
                    synchronized (VlessManager.this) {
                        if (process == p && state == State.ON && gen == generation) {
                            process = null;
                            socksPort = -1;
                            WebViewProxy.clear();
                            HViewerHttpClient.evictConnections();
                            log("process exited code=" + code);
                            if (isEnabledPref()) {
                                if (connectedAtMs > 0L
                                        && (System.currentTimeMillis() - connectedAtMs) >= HEALTHY_RESET_MS) {
                                    autoReconnectAttempts = 0;
                                }
                                if (autoReconnectAttempts < MAX_AUTO_RECONNECT) {
                                    final int attempt = ++autoReconnectAttempts;
                                    final long backoffMs = attempt == 1 ? 2000L : 5000L;
                                    log("scheduling auto-reconnect " + attempt + "/" + MAX_AUTO_RECONNECT
                                            + " in " + backoffMs + "ms");
                                    setState(State.STARTING, "VLESS 进程退出（code " + code + "），"
                                            + (backoffMs / 1000) + " 秒后自动重连（"
                                            + attempt + "/" + MAX_AUTO_RECONNECT + "）…");
                                    cancelPendingReconnectLocked();
                                    Runnable retry = () -> {
                                        synchronized (VlessManager.this) {
                                            if (gen != generation || !isEnabledPref()) return;
                                            pendingReconnect = null;
                                            state = State.OFF;
                                            startInternalTrigger(false, "正在自动重连 VLESS（"
                                                    + attempt + "/" + MAX_AUTO_RECONNECT + "）…");
                                        }
                                    };
                                    pendingReconnect = retry;
                                    mainHandler.postDelayed(retry, backoffMs);
                                } else {
                                    setState(State.ERROR, "VLESS 进程退出（code " + code + "）");
                                }
                            } else {
                                setState(State.OFF, "未开启");
                            }
                        }
                    }
                } catch (InterruptedException ignored) {}
            }, "vless-watch");
            watch.setDaemon(true);
            watch.start();

            synchronized (this) {
                if (gen != generation) {
                    try { p.getOutputStream().close(); } catch (Exception ignored) {}
                    try { p.destroy(); } catch (Exception ignored) {}
                    return;
                }
            }
            WebViewProxy.apply(resolvedPort);
            boolean stale = false;
            int replacementPort = -1;
            synchronized (this) {
                if (gen != generation) {
                    stale = true;
                    try { p.getOutputStream().close(); } catch (Exception ignored) {}
                    try { p.destroy(); } catch (Exception ignored) {}
                    if (isRunning() && socksPort > 0) {
                        replacementPort = socksPort;
                    }
                } else {
                    connectedAtMs = System.currentTimeMillis();
                    HViewerHttpClient.evictConnections();
                    log("connected node=" + node.optString("name") + " socks=127.0.0.1:" + resolvedPort);
                    setState(State.ON, "已连接 · " + node.optString("name"));
                }
            }
            if (stale) {
                if (replacementPort > 0) {
                    WebViewProxy.apply(replacementPort);
                } else if (!WarpManager.get(context).isRunning()) {
                    WebViewProxy.clear();
                }
                return;
            }
            refreshExitIp(gen);
            long ms = pingNode(node);
            synchronized (this) {
                if (gen != generation || state != State.ON) return;
                latencyMs = ms;
                log("latency node=" + node.optString("name") + " "
                        + (latencyMs >= 0 ? latencyMs + "ms" : "timeout"));
                setState(State.ON, detailText(node));
            }
        } catch (Exception e) {
            log("start failed: " + e);
            synchronized (this) {
                if (gen == generation) {
                    cleanupProcessOnlyLocked();
                    setState(State.ERROR, "启动失败：" + e.getMessage());
                }
            }
        }
    }

    private String detailText(JSONObject node) {
        StringBuilder sb = new StringBuilder("已连接 · ").append(node.optString("name"));
        if (latencyMs >= 0) sb.append(" · ").append(latencyMs).append("ms");
        if (exitIp != null) sb.append(" · 出口 ").append(exitIp);
        return sb.toString();
    }

    public void refreshExitIp() {
        int gen;
        synchronized (this) { gen = generation; }
        refreshExitIp(gen);
    }

    private void refreshExitIp(final int gen) {
        final int port;
        synchronized (this) {
            if (!isRunning() || gen != generation) return;
            port = socksPort;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                Proxy proxy = new Proxy(Proxy.Type.SOCKS,
                        new InetSocketAddress("127.0.0.1", port));
                c = (HttpURLConnection)
                        new URL("http://checkip.amazonaws.com").openConnection(proxy);
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                String fetchedIp = null;
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(c.getInputStream()))) {
                    String ip = r.readLine();
                    if (ip != null) fetchedIp = ip.trim();
                }
                synchronized (VlessManager.this) {
                    if (gen != generation || state != State.ON) return;
                    if (fetchedIp != null && !fetchedIp.isEmpty()) {
                        exitIp = fetchedIp;
                        log("exit ip=" + exitIp);
                    }
                    JSONObject node = selectedNode();
                    if (node != null) setState(State.ON, detailText(node));
                }
            } catch (Exception e) {
                log("exit ip check failed: " + e.getMessage());
            } finally {
                if (c != null) c.disconnect();
            }
        }, "vless-exitip").start();
    }
}
