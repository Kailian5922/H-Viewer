package ml.puredark.hviewer.warp;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;

import ml.puredark.hviewer.helpers.Logger;

/**
 * Lightweight default-network monitor (API 24+) shared by WarpManager and
 * VlessManager. Debounces Wi-Fi <-> cellular handoffs and offline -> online
 * transitions so active tunnels can probe health and reconnect only when
 * the underlying path actually broke.
 */
public final class ProxyNetworkMonitor {
    public interface Listener {
        /** Fired after debounce when default network switched to a new Network. */
        void onNetworkSwitched();

        /** Fired after debounce when internet became available after loss. */
        void onNetworkRestored();
    }

    private static final long DEBOUNCE_MS = 1500L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback callback;
    private Listener listener;
    private long activeHandle = 0L;
    private boolean sawInitialNetwork = false;
    private boolean networkLost = false;
    private boolean registered = false;

    private final Runnable dispatchSwitch = () -> {
        Listener l;
        synchronized (ProxyNetworkMonitor.this) {
            if (!registered) return;
            l = listener;
        }
        if (l != null) {
            try { l.onNetworkSwitched(); } catch (Throwable ignored) {}
        }
    };

    private final Runnable dispatchRestored = () -> {
        Listener l;
        synchronized (ProxyNetworkMonitor.this) {
            if (!registered) return;
            l = listener;
        }
        if (l != null) {
            try { l.onNetworkRestored(); } catch (Throwable ignored) {}
        }
    };

    public synchronized void start(Context context, Listener l) {
        if (registered) {
            this.listener = l;
            return;
        }
        try {
            ConnectivityManager manager = (ConnectivityManager)
                    context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) return;
            this.cm = manager;
            this.listener = l;
            this.activeHandle = 0L;
            this.sawInitialNetwork = false;
            this.networkLost = false;

            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    long handle = network.getNetworkHandle();
                    synchronized (ProxyNetworkMonitor.this) {
                        if (!registered) return;
                        if (!sawInitialNetwork) {
                            sawInitialNetwork = true;
                            activeHandle = handle;
                            networkLost = false;
                            return;
                        }
                        if (networkLost) {
                            networkLost = false;
                            activeHandle = handle;
                            mainHandler.removeCallbacks(dispatchSwitch);
                            mainHandler.removeCallbacks(dispatchRestored);
                            mainHandler.postDelayed(dispatchRestored, DEBOUNCE_MS);
                            return;
                        }
                        if (handle != activeHandle) {
                            activeHandle = handle;
                            mainHandler.removeCallbacks(dispatchSwitch);
                            mainHandler.postDelayed(dispatchSwitch, DEBOUNCE_MS);
                        }
                    }
                }

                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    if (caps == null) return;
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return;
                    long handle = network.getNetworkHandle();
                    synchronized (ProxyNetworkMonitor.this) {
                        if (!registered || !networkLost) return;
                        networkLost = false;
                        activeHandle = handle;
                        mainHandler.removeCallbacks(dispatchRestored);
                        mainHandler.postDelayed(dispatchRestored, DEBOUNCE_MS);
                    }
                }

                @Override
                public void onLost(Network network) {
                    long handle = network.getNetworkHandle();
                    synchronized (ProxyNetworkMonitor.this) {
                        if (!registered) return;
                        if (handle == activeHandle) {
                            networkLost = true;
                        }
                    }
                }
            };
            manager.registerDefaultNetworkCallback(cb);
            this.callback = cb;
            this.registered = true;
        } catch (Throwable t) {
            Logger.d("ProxyNet", "registerDefaultNetworkCallback failed: " + t.getMessage());
            this.registered = false;
            this.callback = null;
        }
    }

    public synchronized void stop() {
        registered = false;
        listener = null;
        mainHandler.removeCallbacks(dispatchSwitch);
        mainHandler.removeCallbacks(dispatchRestored);
        if (cm != null && callback != null) {
            try {
                cm.unregisterNetworkCallback(callback);
            } catch (Throwable ignored) {}
        }
        callback = null;
        cm = null;
        activeHandle = 0L;
        sawInitialNetwork = false;
        networkLost = false;
    }

    /**
     * Quick end-to-end health probe through the local SOCKS5 port. Returns true
     * if any HTTP response is received within timeoutMs, avoiding unnecessary
     * tunnel teardown when a network transition kept the existing path alive.
     */
    public static boolean probeSocksHealth(int socksPort, int timeoutMs) {
        if (socksPort <= 0) return false;
        HttpURLConnection conn = null;
        try {
            Proxy proxy = new Proxy(Proxy.Type.SOCKS,
                    new InetSocketAddress("127.0.0.1", socksPort));
            conn = (HttpURLConnection) new URL("http://cp.cloudflare.com/generate_204")
                    .openConnection(proxy);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            int code = conn.getResponseCode();
            return code >= 200 && code < 500;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }
}
