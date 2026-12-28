package ml.puredark.hviewer.warp;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.Collections;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;

/**
 * Dynamic selector installed on every OkHttp client in the app: routes via
 * the local WARP SOCKS5 while the tunnel is up, direct otherwise. Toggling
 * WARP needs no client rebuild. SOCKS5 in OkHttp passes the hostname to the
 * proxy, so DNS resolution also happens inside the tunnel.
 */
public final class WarpProxySelector extends ProxySelector {
    public static final WarpProxySelector INSTANCE = new WarpProxySelector();

    private WarpProxySelector() {}

    @Override
    public List<Proxy> select(URI uri) {
        try {
            ml.puredark.hviewer.vless.VlessManager v =
                    ml.puredark.hviewer.vless.VlessManager.get(HViewerApplication.mContext);
            if (v.isRunning()) {
                return Collections.singletonList(new Proxy(Proxy.Type.SOCKS,
                        new InetSocketAddress("127.0.0.1", v.getSocksPort())));
            }
            WarpManager m = WarpManager.get(HViewerApplication.mContext);
            if (m.isRunning()) {
                return Collections.singletonList(new Proxy(Proxy.Type.SOCKS,
                        new InetSocketAddress("127.0.0.1", m.getSocksPort())));
            }
        } catch (Exception ignored) {}
        return Collections.singletonList(Proxy.NO_PROXY);
    }

    @Override
    public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
        // Keep using WARP; failures surface to callers instead of silently
        // falling back to a direct (possibly blocked) route.
    }
}
