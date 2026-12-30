package ml.puredark.hviewer.warp;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.Collections;
import java.util.List;

import ml.puredark.hviewer.BuildConfig;
import ml.puredark.hviewer.HViewerApplication;

/**
 * Dynamic selector installed on every OkHttp client in the app: routes via
 * the local WARP SOCKS5 while the tunnel is up, direct otherwise. Toggling
 * WARP needs no client rebuild. SOCKS5 in OkHttp passes the hostname to the
 * proxy, so DNS resolution also happens inside the tunnel.
 */
public final class WarpProxySelector extends ProxySelector {
    public static final WarpProxySelector INSTANCE = new WarpProxySelector();
    private static final List<Proxy> NO_PROXY_LIST = Collections.singletonList(Proxy.NO_PROXY);

    private static final class CachedProxy {
        final int port;
        final List<Proxy> list;
        CachedProxy(int port, List<Proxy> list) {
            this.port = port;
            this.list = list;
        }
    }

    private volatile CachedProxy cachedSocks;

    private WarpProxySelector() {}

    private List<Proxy> socksForPort(int port) {
        CachedProxy current = cachedSocks;
        if (current != null && current.port == port) {
            return current.list;
        }
        List<Proxy> list = Collections.singletonList(
                new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", port)));
        cachedSocks = new CachedProxy(port, list);
        return list;
    }

    @Override
    public List<Proxy> select(URI uri) {
        if (!BuildConfig.HAS_PROXY) return NO_PROXY_LIST;
        try {
            ml.puredark.hviewer.vless.VlessManager v =
                    ml.puredark.hviewer.vless.VlessManager.get(HViewerApplication.mContext);
            if (v.isRunning()) {
                return socksForPort(v.getSocksPort());
            }
            WarpManager m = WarpManager.get(HViewerApplication.mContext);
            if (m.isRunning()) {
                return socksForPort(m.getSocksPort());
            }
        } catch (Exception ignored) {}
        return NO_PROXY_LIST;
    }

    @Override
    public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
        // Keep using WARP; failures surface to callers instead of silently
        // falling back to a direct (possibly blocked) route.
    }
}
