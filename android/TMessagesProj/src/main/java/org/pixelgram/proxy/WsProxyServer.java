package org.pixelgram.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import com.neovisionaries.ws.client.OpeningHandshakeException;
import com.neovisionaries.ws.client.StatusLine;
import com.neovisionaries.ws.client.WebSocket;
import com.neovisionaries.ws.client.WebSocketAdapter;
import com.neovisionaries.ws.client.WebSocketException;
import com.neovisionaries.ws.client.WebSocketFactory;
import com.neovisionaries.ws.client.WebSocketFrame;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Built-in local MTProto-over-WebSocket proxy.
 * Combines the proven pre-audit nv-websocket-client + MsgSplitter engine (620c55400)
 * with TgWsProxy v1.11.11 reliability mechanisms:
 * - ws:// (port 80) default on Android (avoids Conscrypt TLS stalls on .co.uk mirrors) + wss:// fallback + Chrome User-Agent header
 * - Bounded MsgSplitter (1 MTProto packet per WS frame, streams large packets in chunks without permanently disabling framing)
 * - SynchronousQueue thread pools (no queueing starvation)
 * - Timed DNS resolution + 5-min cache (IPv4 preferred)
 * - Per-(host, tls) cooldown circuit breaker (network/HTTP 302/403/429/5xx/zero_down)
 * - Persist working mirror only after real server bytes arrive
 * - On-demand watchdog (active only while sessions exist): zero_down failover + conservative bulk stall check
 * - Happy-eyeballs staggered racing across 2 distinct mirrors
 */
public final class WsProxyServer {

    private static final String LOG_TAG = "PixelGramWsProxy";
    private static final String PREFS_NAME = "pixelgram_ws_proxy";
    private static final String KEY_LAST_MIRROR = "last_working_mirror_domain";
    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    // Restored pre-audit CF domain ordering (620c55400)
    private static final String[] CF_DOMAINS = {
            "pclead.co.uk",
            "offshor.co.uk",
            "cakeisalie.co.uk",
            "noskomnadzor.co.uk",
            "lovetrue.co.uk",
            "sorokdva.co.uk",
            "pyatdesyatdva.co.uk",
            "kartoshka.co.uk",
            "sorokodin.co.uk",
            "pyatdesyatodin.co.uk",
            "notelega.co.uk",
            "ebally.co.uk",
            "nebally.co.uk",
            "havegreatday.co.uk",
            "pomogite.co.uk",
            "fixtelega.co.uk",
            "sadnews.co.uk",
            "onedaychamp.co.uk",
            "stopblocking.co.uk",
            "nothingthere.co.uk",
    };

    private static final int STREAM_CHUNK_BYTES = 64 * 1024;
    private static final int SOCK_BUF_BYTES = 256 * 1024;
    private static final int MAX_REPLAY_BYTES = 1024 * 1024; // Bounds pre-ACK replay only; never kills active uploads
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 4000;
    private static final int DNS_TIMEOUT_MS = 2500;
    private static final long DNS_CACHE_TTL_MS = 5L * 60_000L;
    private static final int MAX_DNS_CACHE_ENTRIES = 256;
    private static final int WS_READ_SO_TIMEOUT_MS = 105_000; // CF closes idle /apiws at ~90s
    private static final long ZERO_DOWN_TIMEOUT_MS = 5_000L;
    private static final long BULK_STALL_TIMEOUT_MS = 60_000L;
    private static final long BULK_STALL_MIN_TX_BYTES = 256 * 1024L;
    private static final long WATCHDOG_PERIOD_MS = 2_000L;
    private static final long RACE_STAGGER_MS = 250L;
    private static final int MAX_PRE_DATA_FAILOVERS = 3;
    private static final long[] COOLDOWN_STEPS_MS = {15_000L, 45_000L, 120_000L};
    private static final long[] HTTP_COOLDOWN_STEPS_MS = {60_000L, 180_000L, 300_000L};

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong SESSION_COUNTER = new AtomicLong(0);
    private static final Set<Session> ACTIVE_SESSIONS = new CopyOnWriteArraySet<>();
    private static final AtomicInteger LAST_WORKING_MIRROR = new AtomicInteger(0);
    private static volatile boolean lastWorkingTls = true;
    private static volatile boolean lastWorkingTlsSet = false;
    private static volatile boolean mirrorLoaded = false;

    private static final ConcurrentHashMap<String, CachedDns> DNS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<InetAddress[]>> DNS_INFLIGHT = new ConcurrentHashMap<>();
    private static final AtomicLong NET_EPOCH = new AtomicLong(0);
    private static final AtomicInteger DNS_RR_INDEX = new AtomicInteger(0);
    private static final ConcurrentHashMap<String, CooldownEntry> ENDPOINT_COOLDOWNS = new ConcurrentHashMap<>();

    // SynchronousQueue with corePoolSize=0 spawns threads immediately without serial queueing and shrinks back to 0 when idle.
    private static final ExecutorService DNS_EXECUTOR = new ThreadPoolExecutor(
            0, 24, 30L, TimeUnit.SECONDS, new SynchronousQueue<>(),
            r -> {
                Thread t = new Thread(r, "pixelgram-ws-dns");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy()
    );
    private static final ExecutorService RACE_EXECUTOR = new ThreadPoolExecutor(
            0, 48, 30L, TimeUnit.SECONDS, new SynchronousQueue<>(),
            r -> {
                Thread t = new Thread(r, "pixelgram-ws-race");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy()
    );

    private static final Object WATCHDOG_LOCK = new Object();
    private static volatile ScheduledExecutorService watchdogExecutor;
    private static volatile ScheduledFuture<?> watchdogFuture;

    private static volatile ServerSocket serverSocket;
    private static volatile Thread acceptThread;
    private static volatile ExecutorService executor;
    private static volatile int activePort = 0;
    private static volatile String statusText = "Не активен";
    private static volatile boolean pausedByVpn = false;
    private static volatile boolean pausedByVpnLocalProxy = false;
    private static volatile boolean vpnWatcherRegistered = false;
    private static volatile boolean defaultNetWatcherRegistered = false;

    private static final class CachedDns {
        final InetAddress[] addrs;
        final long expiresAtMs;

        CachedDns(InetAddress[] addrs, long expiresAtMs) {
            this.addrs = addrs;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class CooldownEntry {
        final int failures;
        final long untilMs;

        CooldownEntry(int failures, long untilMs) {
            this.failures = failures;
            this.untilMs = untilMs;
        }
    }

    private static final class Endpoint {
        final String host;
        final int port;
        final boolean tls;
        final int mirrorIdx;

        Endpoint(String host, int port, boolean tls, int mirrorIdx) {
            this.host = host;
            this.port = port;
            this.tls = tls;
            this.mirrorIdx = mirrorIdx;
        }

        String url() {
            return (tls ? "wss://" : "ws://") + host + ":" + port + "/apiws";
        }
    }

    private static final class WsConn {
        final WebSocket ws;
        final Endpoint endpoint;
        volatile Cipher relayDec;
        volatile String forcedCloseReason;
        volatile String droppedBeforeActivateReason;

        WsConn(WebSocket ws, Endpoint endpoint) {
            this.ws = ws;
            this.endpoint = endpoint;
        }

        void close(String reason) {
            if (reason != null && forcedCloseReason == null) {
                forcedCloseReason = reason;
            }
            try {
                Socket sock = ws.getSocket();
                if (sock != null) sock.close();
            } catch (Throwable ignored) {
            }
            try {
                ws.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void safeCloseWebSocket(WebSocket w) {
        if (w == null) return;
        try {
            Socket s = w.getSocket();
            if (s != null) s.close();
        } catch (Throwable ignored) {
        }
        try {
            w.disconnect();
        } catch (Throwable ignored) {
        }
    }

    private static final class FixedHostSocketFactory extends javax.net.SocketFactory {
        private final InetAddress resolvedAddr;

        FixedHostSocketFactory(InetAddress resolvedAddr) {
            this.resolvedAddr = resolvedAddr;
        }

        private Socket wrapSocket() {
            final InetAddress fixed = resolvedAddr;
            return new Socket() {
                @Override
                public void connect(java.net.SocketAddress endpoint, int timeout) throws IOException {
                    if (fixed != null && endpoint instanceof InetSocketAddress) {
                        int port = ((InetSocketAddress) endpoint).getPort();
                        super.connect(new InetSocketAddress(fixed, port), timeout);
                    } else {
                        super.connect(endpoint, timeout);
                    }
                }
            };
        }

        @Override
        public Socket createSocket() {
            return wrapSocket();
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            Socket s = wrapSocket();
            s.connect(new InetSocketAddress(resolvedAddr, port));
            return s;
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            Socket s = wrapSocket();
            s.bind(new InetSocketAddress(localHost, localPort));
            s.connect(new InetSocketAddress(resolvedAddr, port));
            return s;
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port));
            return s;
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            Socket s = new Socket();
            s.bind(new InetSocketAddress(localAddress, localPort));
            s.connect(new InetSocketAddress(address, port));
            return s;
        }
    }

    private static final class FixedHostSSLSocketFactory extends javax.net.ssl.SSLSocketFactory {
        private final javax.net.ssl.SSLSocketFactory delegate;
        private final InetAddress resolvedAddr;

        FixedHostSSLSocketFactory(javax.net.ssl.SSLSocketFactory delegate, InetAddress resolvedAddr) {
            this.delegate = delegate;
            this.resolvedAddr = resolvedAddr;
        }

        private Socket wrapPlain() {
            final InetAddress fixed = resolvedAddr;
            return new Socket() {
                @Override
                public void connect(java.net.SocketAddress endpoint, int timeout) throws IOException {
                    if (fixed != null && endpoint instanceof InetSocketAddress) {
                        int port = ((InetSocketAddress) endpoint).getPort();
                        super.connect(new InetSocketAddress(fixed, port), timeout);
                    } else {
                        super.connect(endpoint, timeout);
                    }
                }
            };
        }

        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public Socket createSocket() { return wrapPlain(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return delegate.createSocket(s, host, port, autoClose);
        }
        @Override public Socket createSocket(String host, int port) throws IOException {
            Socket s = wrapPlain();
            s.connect(new InetSocketAddress(resolvedAddr, port));
            return delegate.createSocket(s, host, port, true);
        }
        @Override public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            Socket s = wrapPlain();
            s.bind(new InetSocketAddress(localHost, localPort));
            s.connect(new InetSocketAddress(resolvedAddr, port));
            return delegate.createSocket(s, host, port, true);
        }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException {
            return delegate.createSocket(host, port);
        }
        @Override public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return delegate.createSocket(address, port, localAddress, localPort);
        }
    }

    private WsProxyServer() {
    }

    private static String endpointKey(Endpoint ep) {
        return ep.host + ":" + (ep.tls ? "tls" : "plain");
    }

    private static void resetNetworkCaches() {
        NET_EPOCH.incrementAndGet();
        DNS_CACHE.clear();
        DNS_INFLIGHT.clear();
        ENDPOINT_COOLDOWNS.clear();
        lastWorkingTlsSet = false;
    }

    private static void ensureLastMirrorLoaded() {
        if (mirrorLoaded) return;
        mirrorLoaded = true;
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return;
            SharedPreferences p = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String domain = p.getString(KEY_LAST_MIRROR, "");
            if (!TextUtils.isEmpty(domain)) {
                for (int i = 0; i < CF_DOMAINS.length; i++) {
                    if (CF_DOMAINS[i].equalsIgnoreCase(domain)) {
                        LAST_WORKING_MIRROR.set(i);
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void persistWorkingMirror(int idx) {
        if (idx < 0 || idx >= CF_DOMAINS.length) return;
        int prev = LAST_WORKING_MIRROR.getAndSet(idx);
        if (prev == idx) return;
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return;
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_MIRROR, CF_DOMAINS[idx])
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    private static void markEndpointSuccess(Endpoint ep) {
        if (ep == null) return;
        ENDPOINT_COOLDOWNS.remove(endpointKey(ep));
        if (ep.mirrorIdx >= 0) {
            persistWorkingMirror(ep.mirrorIdx);
            lastWorkingTls = ep.tls;
            lastWorkingTlsSet = true;
        }
    }

    private static void markEndpointFailed(Endpoint ep, boolean harshHttp) {
        if (ep == null) return;
        final String key = endpointKey(ep);
        final long now = SystemClock.elapsedRealtime();
        final long[] steps = harshHttp ? HTTP_COOLDOWN_STEPS_MS : COOLDOWN_STEPS_MS;
        ENDPOINT_COOLDOWNS.compute(key, (k, prev) -> {
            int fails = (prev != null && prev.untilMs > now - 300_000L) ? Math.min(prev.failures + 1, steps.length) : 1;
            long dur = steps[Math.min(fails - 1, steps.length - 1)];
            return new CooldownEntry(fails, now + dur);
        });
    }

    private static long getCooldownUntil(Endpoint ep) {
        CooldownEntry e = ENDPOINT_COOLDOWNS.get(endpointKey(ep));
        if (e == null) return 0L;
        long now = SystemClock.elapsedRealtime();
        return e.untilMs > now ? e.untilMs : 0L;
    }

    private static InetAddress[] resolveHostWithTimeout(String host, int timeoutMs) throws IOException {
        long epoch = NET_EPOCH.get();
        long now = SystemClock.elapsedRealtime();
        CachedDns cached = DNS_CACHE.get(host);
        if (cached != null && cached.expiresAtMs > now && cached.addrs != null && cached.addrs.length > 0) {
            return cached.addrs;
        }
        String inflightKey = epoch + ":" + host;
        final boolean[] isOwner = {false};
        java.util.concurrent.CompletableFuture<InetAddress[]> inflight = DNS_INFLIGHT.computeIfAbsent(inflightKey, h -> {
            isOwner[0] = true;
            return new java.util.concurrent.CompletableFuture<>();
        });
        if (isOwner[0]) {
            try {
                DNS_EXECUTOR.execute(() -> {
                    try {
                        InetAddress[] raw = InetAddress.getAllByName(host);
                        if (raw == null || raw.length == 0) {
                            throw new IOException("DNS empty: " + host);
                        }
                        InetAddress[] sorted = Arrays.copyOf(raw, raw.length);
                        Arrays.sort(sorted, (a, b) -> {
                            boolean a4 = a instanceof Inet4Address;
                            boolean b4 = b instanceof Inet4Address;
                            return (a4 == b4) ? 0 : (a4 ? -1 : 1);
                        });
                        if (NET_EPOCH.get() == epoch) {
                            if (DNS_CACHE.size() > MAX_DNS_CACHE_ENTRIES) {
                                DNS_CACHE.clear();
                            }
                            DNS_CACHE.put(host, new CachedDns(sorted, SystemClock.elapsedRealtime() + DNS_CACHE_TTL_MS));
                        }
                        inflight.complete(sorted);
                    } catch (Throwable e) {
                        inflight.completeExceptionally(e);
                    } finally {
                        DNS_INFLIGHT.remove(inflightKey, inflight);
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException re) {
                DNS_INFLIGHT.remove(inflightKey, inflight);
                if (cached != null && cached.addrs != null && cached.addrs.length > 0) {
                    inflight.complete(cached.addrs);
                    return cached.addrs;
                }
                IOException ex = new IOException("DNS busy: " + host);
                inflight.completeExceptionally(ex);
                throw ex;
            }
        }
        int dnsWait = Math.max(800, Math.min(timeoutMs, DNS_TIMEOUT_MS));
        try {
            return inflight.get(dnsWait, TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            throw new SocketTimeoutException("DNS timeout: " + host);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("DNS interrupted: " + host);
        } catch (ExecutionException ee) {
            Throwable cause = ee.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            throw new IOException("DNS failed: " + host + (cause != null ? " (" + cause.getMessage() + ")" : ""));
        }
    }

    private static void ensureWatchdogRunning() {
        synchronized (WATCHDOG_LOCK) {
            if (watchdogFuture != null && !watchdogFuture.isCancelled() && !watchdogFuture.isDone()) {
                return;
            }
            if (watchdogExecutor == null || watchdogExecutor.isShutdown()) {
                watchdogExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "pixelgram-ws-watchdog");
                    t.setDaemon(true);
                    return t;
                });
            }
            watchdogFuture = watchdogExecutor.scheduleWithFixedDelay(
                    WsProxyServer::runWatchdogTick,
                    WATCHDOG_PERIOD_MS,
                    WATCHDOG_PERIOD_MS,
                    TimeUnit.MILLISECONDS
            );
        }
    }

    private static void stopWatchdogIfIdle() {
        if (!ACTIVE_SESSIONS.isEmpty()) return;
        synchronized (WATCHDOG_LOCK) {
            if (!ACTIVE_SESSIONS.isEmpty()) return;
            ScheduledFuture<?> f = watchdogFuture;
            watchdogFuture = null;
            if (f != null) {
                f.cancel(false);
            }
        }
    }

    private static void runWatchdogTick() {
        if (ACTIVE_SESSIONS.isEmpty()) {
            stopWatchdogIfIdle();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        for (Session s : ACTIVE_SESSIONS) {
            try {
                s.checkStall(now);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void initVpnWatcher() {
        if (vpnWatcherRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return;
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build();
            cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    handleVpnStateChanged(true);
                }

                @Override
                public void onLost(Network network) {
                    if (!isVpnActive()) {
                        handleVpnStateChanged(false);
                    }
                }
            });
            vpnWatcherRegistered = true;
            if (!defaultNetWatcherRegistered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                        @Override
                        public void onAvailable(Network network) {
                            resetNetworkCaches();
                        }

                        @Override
                        public void onLost(Network network) {
                            resetNetworkCaches();
                        }
                    });
                    defaultNetWatcherRegistered = true;
                } catch (Throwable ignored) {
                }
            }
            if (isVpnActive()) {
                handleVpnStateChanged(true);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void onAutoDisableSettingChanged(boolean enabled) {
        if (enabled && isVpnActive()) {
            handleVpnStateChanged(true);
        } else if (!enabled && (pausedByVpn || PixelGramConfig.proxyPausedByVpn)) {
            restoreAfterVpnPause();
        }
    }

    private static synchronized void restoreAfterVpnPause() {
        boolean shouldStartWs = pausedByVpn && PixelGramConfig.wsProxyEnabled;
        boolean shouldRestoreLocal = pausedByVpnLocalProxy;
        boolean shouldRestoreSys = PixelGramConfig.proxyPausedByVpn;
        pausedByVpn = false;
        pausedByVpnLocalProxy = false;
        if (shouldRestoreSys) {
            PixelGramConfig.proxyPausedByVpn = false;
            PixelGramConfig.save();
        }
        if (shouldRestoreSys) {
            if (shouldStartWs) {
                // Restart local WS server silently without overwriting the user's external proxy
                startInternal(false);
            }
            setSystemProxyEnabled(true);
        } else if (shouldStartWs) {
            if (shouldRestoreLocal) {
                start();
            } else {
                startInternal(false);
            }
        }
    }

    private static boolean isSystemProxyPointingToLocalWs() {
        try {
            SharedPreferences p = MessagesController.getGlobalMainSettings();
            if (!"127.0.0.1".equals(p.getString("proxy_ip", ""))) {
                return false;
            }
            int port = p.getInt("proxy_port", 0);
            int curActive = activePort;
            String secret = p.getString("proxy_secret", "");
            return port > 0 && (port == curActive || port == PixelGramConfig.wsProxyPort)
                    && getFullSecret().equals(secret);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static synchronized void handleVpnStateChanged(boolean vpnActive) {
        if (!PixelGramConfig.wsProxyAutoDisableOnVpn) {
            return;
        }
        if (vpnActive) {
            boolean wasSystemProxy = false;
            try {
                wasSystemProxy = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false);
            } catch (Throwable ignored) {
            }
            boolean runningNow = isRunning();
            boolean localProxyConfigured = wasSystemProxy && isSystemProxyPointingToLocalWs();
            if (runningNow) {
                pausedByVpn = true;
                pausedByVpnLocalProxy = localProxyConfigured;
            }
            if (wasSystemProxy && !localProxyConfigured) {
                PixelGramConfig.proxyPausedByVpn = true;
                PixelGramConfig.save();
            } else if (wasSystemProxy && runningNow && PixelGramConfig.proxyPausedByVpn) {
                PixelGramConfig.proxyPausedByVpn = false;
                PixelGramConfig.save();
            }
            if (runningNow) {
                stopInternal(true);
            } else if (wasSystemProxy && !localProxyConfigured) {
                setSystemProxyEnabled(false);
            }
        } else {
            restoreAfterVpnPause();
        }
    }

    private static void setSystemProxyEnabled(boolean enabled) {
        AndroidUtilities.runOnUIThread(() -> {
            try {
                if (SharedConfig.currentProxy == null) {
                    SharedConfig.loadProxyList();
                }
                if (!enabled) {
                    MessagesController.getGlobalMainSettings().edit().putBoolean("proxy_enabled", false).apply();
                    ConnectionsManager.setProxySettings(false,
                            SharedConfig.currentProxy != null ? SharedConfig.currentProxy.settings : null);
                } else if (SharedConfig.currentProxy != null) {
                    MessagesController.getGlobalMainSettings().edit()
                            .putBoolean("proxy_enabled", true)
                            .apply();
                    ConnectionsManager.setProxySettings(true, SharedConfig.currentProxy.settings);
                }
                org.telegram.messenger.NotificationCenter.getGlobalInstance()
                        .postNotificationName(org.telegram.messenger.NotificationCenter.proxySettingsChanged);
            } catch (Throwable ignored) {
            }
        });
    }

    public static boolean isVpnActive() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return false;
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static synchronized void start() {
        startInternal(true);
    }

    private static synchronized void startInternal(boolean applyToTelegram) {
        PixelGramConfig.load();
        ensureLastMirrorLoaded();
        if (!PixelGramConfig.wsProxyEnabled) {
            pausedByVpn = false;
            pausedByVpnLocalProxy = false;
            stop();
            return;
        }
        if (PixelGramConfig.wsProxyAutoDisableOnVpn && isVpnActive()) {
            boolean wasEnabled = false;
            try {
                wasEnabled = MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false);
            } catch (Throwable ignored) {}
            pausedByVpn = true;
            pausedByVpnLocalProxy = wasEnabled && isSystemProxyPointingToLocalWs();
            stopInternal(true);
            return;
        }
        pausedByVpn = false;
        pausedByVpnLocalProxy = false;
        if (isRunning()) {
            return;
        }
        int desired = PixelGramConfig.wsProxyPort;
        if (desired < 1024 || desired > 65535) {
            desired = 10808;
        }
        int[] candidates = new int[]{desired, 10808, 10809, 1443, 0};
        ServerSocket bound = null;
        for (int port : candidates) {
            if (port < 0 || port > 65535) continue;
            int tries = (port == desired) ? 5 : 1;
            for (int attempt = 0; attempt < tries && bound == null; attempt++) {
                try {
                    ServerSocket ss = new ServerSocket();
                    ss.setReuseAddress(true);
                    ss.setReceiveBufferSize(SOCK_BUF_BYTES);
                    ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 128);
                    bound = ss;
                } catch (IOException | IllegalArgumentException ignored) {
                    if (attempt + 1 < tries) {
                        try {
                            Thread.sleep(60L);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            }
            if (bound != null) break;
        }
        if (bound == null) {
            statusText = "Ошибка: порт " + desired + " занят";
            return;
        }
        serverSocket = bound;
        activePort = bound.getLocalPort();
        statusText = (activePort == desired)
                ? "Активен · 127.0.0.1:" + activePort
                : "Активен (резерв) · 127.0.0.1:" + activePort;

        executor = new ThreadPoolExecutor(
                8,
                192,
                60L,
                TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                r -> {
                    Thread t = new Thread(r, "pixelgram-ws-proxy");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );

        final ServerSocket ss = bound;
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    Socket client = ss.accept();
                    Session session = new Session(client);
                    boolean submitted = false;
                    synchronized (WsProxyServer.class) {
                        ExecutorService ex = executor;
                        if (serverSocket == ss && ex != null && !ex.isShutdown()) {
                            ACTIVE_SESSIONS.add(session);
                            ensureWatchdogRunning();
                            try {
                                ex.execute(session);
                                submitted = true;
                            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                                ACTIVE_SESSIONS.remove(session);
                                stopWatchdogIfIdle();
                            }
                        }
                    }
                    if (!submitted) {
                        session.close("rejected");
                    }
                } catch (IOException e) {
                    if (!ss.isClosed() && BuildVars.LOGS_ENABLED) {
                        FileLog.e("WsProxy accept error", e);
                    }
                    break;
                }
            }
            synchronized (WsProxyServer.class) {
                if (serverSocket == ss) {
                    serverSocket = null;
                    activePort = 0;
                    statusText = "Не активен";
                    try {
                        ss.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }, "pixelgram-ws-accept");
        t.setDaemon(true);
        acceptThread = t;
        t.start();

        Log.i(LOG_TAG, "Started on 127.0.0.1:" + activePort
                + " tlsDefault=" + !PixelGramConfig.wsProxyDisableTls
                + " mirror=" + CF_DOMAINS[LAST_WORKING_MIRROR.get()]);
        if (applyToTelegram) {
            applyProxyToTelegram();
        }
    }

    public static synchronized void stop() {
        pausedByVpn = false;
        pausedByVpnLocalProxy = false;
        if (PixelGramConfig.proxyPausedByVpn) {
            PixelGramConfig.proxyPausedByVpn = false;
            PixelGramConfig.save();
        }
        stopInternal(false);
    }

    private static synchronized void stopInternal(boolean dueToVpn) {
        final int prevPort = activePort;
        final String prevSecret = getFullSecret();
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (IOException ignored) {
            }
        }
        for (Session s : ACTIVE_SESSIONS) {
            s.close("server_stop");
        }
        ACTIVE_SESSIONS.clear();
        stopWatchdogIfIdle();
        ExecutorService ex = executor;
        executor = null;
        if (ex != null) {
            ex.shutdownNow();
        }
        activePort = 0;
        statusText = dueToVpn ? "Пауза (включён VPN)" : "Не активен";

        AndroidUtilities.runOnUIThread(() -> {
            try {
                SharedConfig.ProxyInfo cur = SharedConfig.currentProxy;
                boolean isOurProxy = prevPort > 0
                        && cur != null
                        && cur.settings != null
                        && "127.0.0.1".equals(cur.settings.getAddress())
                        && cur.settings.getPort() == prevPort
                        && prevSecret.equals(cur.settings.getSecret());
                boolean isStaleLocalOnVpnStart = dueToVpn && pausedByVpnLocalProxy && prevPort == 0 && isSystemProxyPointingToLocalWs();
                if (isOurProxy || isStaleLocalOnVpnStart || (dueToVpn && PixelGramConfig.proxyPausedByVpn)) {
                    MessagesController.getGlobalMainSettings().edit().putBoolean("proxy_enabled", false).apply();
                    ConnectionsManager.setProxySettings(false, cur != null ? cur.settings : null);
                    org.telegram.messenger.NotificationCenter.getGlobalInstance()
                            .postNotificationName(org.telegram.messenger.NotificationCenter.proxySettingsChanged);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    public static synchronized void restart() {
        resetNetworkCaches();
        stop();
        start();
    }

    public static boolean isRunning() {
        ServerSocket ss = serverSocket;
        return ss != null && !ss.isClosed();
    }

    public static int getActivePort() {
        return activePort;
    }

    public static String getStatusText() {
        return statusText;
    }

    public static boolean isPausedByVpn() {
        return pausedByVpn;
    }

    public static int getActiveSessionCount() {
        return ACTIVE_SESSIONS.size();
    }

    public static String[] getCfDomains() {
        return CF_DOMAINS;
    }

    public static String getFullSecret() {
        return "dd" + PixelGramConfig.ensureSecret();
    }

    public static void applyProxyToTelegram() {
        if (!isRunning()) {
            return;
        }
        final int port = activePort > 0 ? activePort : PixelGramConfig.wsProxyPort;
        final String secret = getFullSecret();
        AndroidUtilities.runOnUIThread(() -> {
            if (!isRunning()) {
                return;
            }
            try {
                SharedConfig.loadProxyList();
                SharedConfig.ProxyInfo existingLocal = null;
                for (SharedConfig.ProxyInfo p : SharedConfig.proxyList) {
                    if (p != null && p.settings != null
                            && "127.0.0.1".equals(p.settings.getAddress())
                            && p.settings.getType() == ProxySettings.Type.MTPROTO
                            && p.settings.getPort() == port
                            && secret.equals(p.settings.getSecret())) {
                        existingLocal = p;
                        break;
                    }
                }
                SharedConfig.ProxyInfo info;
                ProxySettings settings;
                if (existingLocal != null) {
                    info = existingLocal;
                    settings = existingLocal.settings;
                } else {
                    settings = ProxySettings.builder()
                            .setAddress("127.0.0.1")
                            .setPort(port)
                            .setUser("")
                            .setPassword("")
                            .setSecret(secret)
                            .setType(ProxySettings.Type.MTPROTO)
                            .build();
                    info = SharedConfig.addProxy(new SharedConfig.ProxyInfo(settings));
                }
                SharedPreferences mainPrefs = MessagesController.getGlobalMainSettings();
                SharedConfig.currentProxy = info;
                if (existingLocal == null) {
                    SharedConfig.saveProxyList();
                }
                mainPrefs.edit()
                        .putBoolean("proxy_enabled", true)
                        .putString("proxy_ip", "127.0.0.1")
                        .putInt("proxy_port", port)
                        .putString("proxy_user", "")
                        .putString("proxy_pass", "")
                        .putString("proxy_secret", secret)
                        .apply();
                ConnectionsManager.setProxySettings(true, settings);
                for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (org.telegram.messenger.UserConfig.getInstance(a).isClientActivated()) {
                        ConnectionsManager.getInstance(a).checkConnection();
                    }
                }
            } catch (Throwable e) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("WsProxy applyProxy error", e);
                }
            }
        });
    }

    private static List<Endpoint> buildCandidateEndpoints(int dc, short dcIdx) {
        List<Endpoint> raw = new ArrayList<>(14);
        String custom = PixelGramConfig.wsProxyCustomDomain != null ? PixelGramConfig.wsProxyCustomDomain.trim() : "";
        boolean customValid = !TextUtils.isEmpty(custom) && PixelGramConfig.isValidCustomDomain(custom);
        if (customValid) {
            String host = custom.contains("{dc}") ? custom.replace("{dc}", String.valueOf(dc)) : ("kws" + dc + "." + custom);
            raw.add(new Endpoint(host, 443, true, -1));
        }
        if (PixelGramConfig.wsProxyPreferKws) {
            if (dcIdx < 0) {
                raw.add(new Endpoint("kws" + dc + "-1.web.telegram.org", 443, true, -1));
            }
            raw.add(new Endpoint("kws" + dc + ".web.telegram.org", 443, true, -1));
        }
        int total = Math.max(1, CF_DOMAINS.length);
        int startIdx = Math.abs(LAST_WORKING_MIRROR.get()) % total;
        boolean disableTls = PixelGramConfig.wsProxyDisableTls;
        boolean preferTls = lastWorkingTlsSet ? lastWorkingTls : !disableTls;
        int prefPort = preferTls ? 443 : 80;
        int altPort = preferTls ? 80 : 443;

        int primaryCount = Math.min(8, total);
        for (int i = 0; i < primaryCount; i++) {
            int idx = (startIdx + i) % total;
            raw.add(new Endpoint("kws" + dc + "." + CF_DOMAINS[idx], prefPort, preferTls, idx));
            // Add alternate scheme on a different mirror only when user opted into plaintext ws://
            if (disableTls && (i == 1 || i == 3)) {
                int altIdx = (startIdx + i + 1) % total;
                raw.add(new Endpoint("kws" + dc + "." + CF_DOMAINS[altIdx], altPort, !preferTls, altIdx));
            }
        }
        if (!PixelGramConfig.wsProxyPreferKws) {
            if (dcIdx < 0) {
                raw.add(new Endpoint("kws" + dc + "-1.web.telegram.org", 443, true, -1));
            }
            raw.add(new Endpoint("kws" + dc + ".web.telegram.org", 443, true, -1));
        }

        List<Endpoint> healthy = new ArrayList<>(raw.size());
        List<Endpoint> cooled = new ArrayList<>(raw.size());
        for (Endpoint ep : raw) {
            if (getCooldownUntil(ep) == 0L) {
                healthy.add(ep);
            } else {
                cooled.add(ep);
            }
        }
        if (!cooled.isEmpty()) {
            Collections.sort(cooled, Comparator.comparingLong(WsProxyServer::getCooldownUntil));
        }
        healthy.addAll(cooled);
        return healthy;
    }

    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            int hi = Character.digit(hex.charAt(i), 16);
            int lo = Character.digit(hex.charAt(i + 1), 16);
            if (hi < 0 || lo < 0) {
                throw new IllegalArgumentException("Invalid hex secret");
            }
            out[i / 2] = (byte) ((hi << 4) + lo);
        }
        return out;
    }

    private static byte[] sha256(byte[] a, byte[] b) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(a);
        md.update(b);
        return md.digest();
    }

    private static Cipher createCtrCipher(byte[] key, byte[] iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CTR/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return c;
    }

    private static byte[] reverseSlice(byte[] data, int offset, int len) {
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            out[i] = data[offset + len - 1 - i];
        }
        return out;
    }

    private static void readFully(InputStream in, byte[] dst, int off, int len) throws IOException {
        int read = 0;
        while (read < len) {
            int n = in.read(dst, off + read, len - read);
            if (n < 0) {
                throw new EOFException("Unexpected EOF");
            }
            read += n;
        }
    }

    /**
     * MTProto packet splitter so normal messages/photos/handshakes map 1:1 to discrete WS binary frames.
     * Large packets (e.g. round video / file upload chunks) are streamed in place without O(n^2) buffering,
     * and exact 1:1 framing resumes cleanly right after the large packet finishes.
     */
    private static final class MsgSplitter {
        private static final int MAX_BUFFER_BYTES = 256 * 1024;
        private static final int MAX_PACKET_BYTES = 16 * 1024 * 1024;
        private final long proto;
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        private long remainingLargeBytes = 0L;
        private boolean disabled = false;

        MsgSplitter(long proto) {
            this.proto = proto;
        }

        List<byte[]> split(byte[] plain, int len) {
            List<byte[]> parts = new ArrayList<>(4);
            if (len <= 0) return parts;
            if (disabled) {
                parts.add(Arrays.copyOf(plain, len));
                return parts;
            }
            int pos = 0;
            // Continue streaming an in-progress large packet without mixing with the next packet
            if (remainingLargeBytes > 0L) {
                int take = (int) Math.min(remainingLargeBytes, len);
                parts.add(Arrays.copyOfRange(plain, 0, take));
                remainingLargeBytes -= take;
                pos += take;
                if (pos >= len) {
                    return parts;
                }
            }
            if (buf.size() + (len - pos) > MAX_BUFFER_BYTES && buf.size() == 0) {
                // No pending partial header; try reading packet header directly before falling back
                int pktLen = nextPacketLen(plain, pos, len - pos);
                if (pktLen > 0) {
                    parts.add(Arrays.copyOfRange(plain, pos, pos + pktLen));
                    pos += pktLen;
                } else {
                    int expected = peekExpectedPacketLen(plain, pos, len - pos);
                    if (expected > 0) {
                        parts.add(Arrays.copyOfRange(plain, pos, len));
                        remainingLargeBytes = expected - (len - pos);
                        return parts;
                    }
                    parts.add(Arrays.copyOfRange(plain, pos, len));
                    disabled = true;
                    return parts;
                }
            }
            if (pos < len) {
                buf.write(plain, pos, len - pos);
            }
            byte[] all = buf.toByteArray();
            int offset = 0;
            int total = all.length;

            while (offset < total) {
                int avail = total - offset;
                int pktLen = nextPacketLen(all, offset, avail);
                if (pktLen > 0) {
                    parts.add(Arrays.copyOfRange(all, offset, offset + pktLen));
                    offset += pktLen;
                    continue;
                }
                if (pktLen < 0) {
                    int expected = peekExpectedPacketLen(all, offset, avail);
                    if (expected > STREAM_CHUNK_BYTES) {
                        // Stream this large packet immediately and track exact remainder so framing resumes afterwards
                        parts.add(Arrays.copyOfRange(all, offset, total));
                        remainingLargeBytes = expected - avail;
                        offset = total;
                        break;
                    }
                    if (avail > MAX_BUFFER_BYTES) {
                        parts.add(Arrays.copyOfRange(all, offset, total));
                        offset = total;
                        disabled = true;
                    }
                    break;
                }
                // Unknown/invalid framing header: safely switch to raw stream
                parts.add(Arrays.copyOfRange(all, offset, total));
                offset = total;
                disabled = true;
                break;
            }

            if (offset > 0) {
                buf.reset();
                if (offset < total) {
                    buf.write(all, offset, total - offset);
                }
            }
            return parts;
        }

        private int peekExpectedPacketLen(byte[] plain, int offset, int avail) {
            if (avail <= 0) return -1;
            if (proto == 0xEFEFEFEFL) {
                int first = plain[offset] & 0xFF;
                int payloadLen;
                int headerLen;
                if ((first & 0x7F) == 0x7F) {
                    if (avail < 4) return -1;
                    payloadLen = ((plain[offset + 1] & 0xFF)
                            | ((plain[offset + 2] & 0xFF) << 8)
                            | ((plain[offset + 3] & 0xFF) << 16)) * 4;
                    headerLen = 4;
                } else {
                    payloadLen = (first & 0x7F) * 4;
                    headerLen = 1;
                }
                if (payloadLen <= 0 || payloadLen > MAX_PACKET_BYTES) return 0;
                return headerLen + payloadLen;
            }
            if (proto == 0xEEEEEEEEL || proto == 0xDDDDDDDDL) {
                if (avail < 4) return -1;
                long raw = ByteBuffer.wrap(plain, offset, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL;
                long payloadLen = raw & 0x7FFFFFFFL;
                if (payloadLen <= 0 || payloadLen > MAX_PACKET_BYTES) return 0;
                return 4 + (int) payloadLen;
            }
            return 0;
        }

        private int nextPacketLen(byte[] plain, int offset, int avail) {
            int expected = peekExpectedPacketLen(plain, offset, avail);
            if (expected <= 0) return expected;
            return avail < expected ? -1 : expected;
        }
    }

    private static final class Session implements Runnable {
        private final long id = SESSION_COUNTER.incrementAndGet();
        private final long startMs = SystemClock.elapsedRealtime();
        private final Socket client;
        private OutputStream clientOut;
        private volatile WsConn conn;
        private final Set<WebSocket> connectingSockets = new CopyOnWriteArraySet<>();
        private volatile boolean receivedServerData = false;
        private volatile boolean failingOver = false;
        private volatile int failoverCount = 0;
        private final AtomicBoolean closedFlag = new AtomicBoolean(false);
        private final AtomicLong txBytes = new AtomicLong(0);
        private final AtomicLong rxBytes = new AtomicLong(0);

        // Stall / zero_down tracking (guarded by activityLock)
        private final Object activityLock = new Object();
        private long txBytesOnCurrentWs = 0L;
        private long txBytesSinceLastRx = 0L;
        private long firstTxSinceLastRxMs = 0L;
        private boolean rxSeenOnCurrentWs = false;

        // Lock ordering: txLock -> stateLock (NEVER acquire txLock while holding stateLock!)
        private final Object txLock = new Object();
        private final Object rxLock = new Object();
        private final Object stateLock = new Object();
        private final List<byte[]> replayChunks = new ArrayList<>();
        private int replayBytes = 0;
        private boolean replayOverflowed = false;
        private int failoverGen = 0;

        private Cipher cltDec;
        private Cipher cltEnc;
        private Cipher relayEnc;
        private Cipher relayDec;
        private byte[] relayInit;
        private MsgSplitter plainSplitter;
        private long protoTag;
        private short dcIdx;
        private int targetDc = 2;

        Session(Socket client) {
            this.client = client;
        }

        private void resetActivityForNewWs() {
            synchronized (activityLock) {
                txBytesOnCurrentWs = 0L;
                txBytesSinceLastRx = 0L;
                firstTxSinceLastRxMs = 0L;
                rxSeenOnCurrentWs = false;
            }
        }

        private void recordTx(int len, long nowMs) {
            synchronized (activityLock) {
                txBytesOnCurrentWs += len;
                if (txBytesOnCurrentWs > 64L) {
                    if (firstTxSinceLastRxMs == 0L) {
                        firstTxSinceLastRxMs = nowMs;
                    }
                    txBytesSinceLastRx += len;
                }
            }
        }

        private void recordRx() {
            synchronized (activityLock) {
                rxSeenOnCurrentWs = true;
                txBytesSinceLastRx = 0L;
                firstTxSinceLastRxMs = 0L;
            }
        }

        void checkStall(long nowMs) {
            if (closedFlag.get() || failingOver) return;
            WsConn cur = conn;
            if (cur == null) return;
            long waitStart;
            long unackedTx;
            long onWsTx;
            boolean gotRx;
            synchronized (activityLock) {
                waitStart = firstTxSinceLastRxMs;
                unackedTx = txBytesSinceLastRx;
                onWsTx = txBytesOnCurrentWs;
                gotRx = rxSeenOnCurrentWs;
            }
            if (waitStart == 0L) return;
            long waited = nowMs - waitStart;
            if (!gotRx && onWsTx > 64L && waited >= ZERO_DOWN_TIMEOUT_MS) {
                Log.w(LOG_TAG, "#" + id + " DC" + dcIdx + " zero_down_detected "
                        + (cur.endpoint.tls ? "wss://" : "ws://") + cur.endpoint.host
                        + " waited=" + waited + "ms tx=" + onWsTx + "B");
                markEndpointFailed(cur.endpoint, false);
                cur.close("zero_down");
                return;
            }
            // Only intervene on large completely unanswered bursts (never kill quiet idle sockets / msgs_ack)
            if (gotRx && unackedTx >= BULK_STALL_MIN_TX_BYTES && waited >= BULK_STALL_TIMEOUT_MS) {
                Log.w(LOG_TAG, "#" + id + " DC" + dcIdx + " bulk_stall "
                        + (cur.endpoint.tls ? "wss://" : "ws://") + cur.endpoint.host
                        + " waited=" + waited + "ms unackedTx=" + unackedTx + "B");
                markEndpointFailed(cur.endpoint, false);
                cur.close("bulk_stall");
            }
        }

        @Override
        public void run() {
            String closeReason = "eof";
            try {
                client.setTcpNoDelay(true);
                client.setKeepAlive(true);
                client.setSendBufferSize(SOCK_BUF_BYTES);
                client.setReceiveBufferSize(SOCK_BUF_BYTES);
                client.setSoTimeout(10_000);

                InputStream in = client.getInputStream();
                clientOut = client.getOutputStream();

                byte[] handshake = new byte[64];
                readFully(in, handshake, 0, 64);
                client.setSoTimeout(0);

                byte[] prekey = Arrays.copyOfRange(handshake, 8, 40);
                byte[] iv = Arrays.copyOfRange(handshake, 40, 56);
                byte[] secretBytes = hexToBytes(PixelGramConfig.ensureSecret());

                byte[] cltDecKey = sha256(prekey, secretBytes);
                cltDec = createCtrCipher(cltDecKey, iv);
                byte[] decrypted = cltDec.update(handshake);

                protoTag = ByteBuffer.wrap(decrypted, 56, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL;
                dcIdx = ByteBuffer.wrap(decrypted, 60, 2).order(ByteOrder.LITTLE_ENDIAN).getShort();
                if (protoTag != 0xDDDDDDDDL && protoTag != 0xEEEEEEEEL && protoTag != 0xEFEFEFEFL) {
                    closeReason = "bad_proto";
                    return;
                }

                targetDc = (dcIdx != 0) ? Math.abs((int) dcIdx) : 2;
                if (targetDc < 1 || targetDc > 5) targetDc = 2;

                byte[] reversedClt = reverseSlice(handshake, 8, 48);
                byte[] cltEncKey = sha256(Arrays.copyOfRange(reversedClt, 0, 32), secretBytes);
                cltEnc = createCtrCipher(cltEncKey, Arrays.copyOfRange(reversedClt, 32, 48));
                plainSplitter = new MsgSplitter(protoTag);

                Endpoint excludeEp = null;
                boolean activated = false;
                for (int attempt = 0; attempt <= MAX_PRE_DATA_FAILOVERS && !closedFlag.get(); attempt++) {
                    WsConn connected = connectWithFailover(excludeEp);
                    if (connected == null || closedFlag.get()) {
                        closeReason = "connect_failed";
                        return;
                    }
                    if (activateConnection(connected)) {
                        activated = true;
                        break;
                    }
                    markEndpointFailed(connected.endpoint, false);
                    excludeEp = connected.endpoint;
                }
                if (!activated) {
                    closeReason = "connect_failed";
                    return;
                }

                byte[] readBuf = new byte[STREAM_CHUNK_BYTES];
                byte[] plainBuf = new byte[STREAM_CHUNK_BYTES];

                while (!closedFlag.get()) {
                    int n = in.read(readBuf);
                    if (n < 0) {
                        closeReason = "client_eof";
                        break;
                    }
                    if (n == 0) continue;

                    int pLen = cltDec.update(readBuf, 0, n, plainBuf, 0);
                    List<byte[]> plainParts = plainSplitter.split(plainBuf, pLen);
                    if (plainParts.isEmpty()) continue;

                    boolean sent = false;
                    while (!sent && !closedFlag.get()) {
                        synchronized (stateLock) {
                            long waitDeadline = SystemClock.elapsedRealtime() + 12_000L;
                            while (failingOver && !closedFlag.get()) {
                                long rem = waitDeadline - SystemClock.elapsedRealtime();
                                if (rem <= 0) break;
                                try {
                                    stateLock.wait(rem);
                                } catch (InterruptedException ie) {
                                    Thread.currentThread().interrupt();
                                    break;
                                }
                            }
                            if (closedFlag.get()) {
                                closeReason = "closed";
                                break;
                            }
                        }

                        WsConn failedToAwait = null;
                        synchronized (txLock) {
                            WsConn cur;
                            List<byte[]> encParts = new ArrayList<>(plainParts.size());
                            synchronized (stateLock) {
                                if (closedFlag.get()) {
                                    closeReason = "closed";
                                    break;
                                }
                                if (failingOver) {
                                    continue;
                                }
                                cur = conn;
                                if (cur == null) {
                                    closeReason = "ws_null";
                                    break;
                                }
                                for (byte[] p : plainParts) {
                                    if (!receivedServerData && !replayOverflowed) {
                                        if (replayBytes + p.length <= MAX_REPLAY_BYTES) {
                                            replayChunks.add(p);
                                            replayBytes += p.length;
                                        } else {
                                            replayChunks.clear();
                                            replayBytes = 0;
                                            replayOverflowed = true;
                                        }
                                    }
                                    encParts.add(relayEnc.update(p));
                                }
                            }
                            try {
                                long now = SystemClock.elapsedRealtime();
                                for (byte[] ep : encParts) {
                                    cur.ws.sendBinary(ep);
                                    txBytes.addAndGet(ep.length);
                                    recordTx(ep.length, now);
                                }
                                sent = true;
                            } catch (Throwable sendErr) {
                                boolean mayFailover;
                                synchronized (stateLock) {
                                    mayFailover = !closedFlag.get()
                                            && !receivedServerData
                                            && !replayOverflowed
                                            && failoverCount < MAX_PRE_DATA_FAILOVERS;
                                }
                                if (mayFailover) {
                                    markEndpointFailed(cur.endpoint, false);
                                    cur.close("send_err");
                                    failedToAwait = cur;
                                    sent = true;
                                } else {
                                    throw sendErr;
                                }
                            }
                        }
                        if (failedToAwait != null) {
                            synchronized (stateLock) {
                                if (!closedFlag.get() && conn == failedToAwait && !failingOver) {
                                    try {
                                        stateLock.wait(250L);
                                    } catch (InterruptedException ie) {
                                        Thread.currentThread().interrupt();
                                    }
                                }
                            }
                        }
                    }
                    if ("closed".equals(closeReason) || "ws_null".equals(closeReason)) {
                        break;
                    }
                }
            } catch (Throwable e) {
                closeReason = e.getClass().getSimpleName() + (e.getMessage() != null ? ":" + e.getMessage() : "");
            } finally {
                close(closeReason);
            }
        }

        private WebSocket buildWs(Endpoint ep, InetAddress[] resolvedAddrs, int timeoutMs) throws IOException {
            WebSocketFactory factory = new WebSocketFactory()
                    .setConnectionTimeout(timeoutMs)
                    .setSocketTimeout(WS_READ_SO_TIMEOUT_MS)
                    .setVerifyHostname(true);
            if (ep.tls) {
                factory.setServerName(ep.host);
                if (resolvedAddrs != null && resolvedAddrs.length > 0) {
                    int idx = Math.floorMod(DNS_RR_INDEX.getAndIncrement(), resolvedAddrs.length);
                    javax.net.SocketFactory defSsl = javax.net.ssl.SSLSocketFactory.getDefault();
                    if (defSsl instanceof javax.net.ssl.SSLSocketFactory) {
                        factory.setSSLSocketFactory(new FixedHostSSLSocketFactory((javax.net.ssl.SSLSocketFactory) defSsl, resolvedAddrs[idx]));
                    }
                }
            } else if (resolvedAddrs != null && resolvedAddrs.length > 0) {
                // Connect directly to a cached/timed resolved address (rotating on retries)
                int idx = Math.floorMod(DNS_RR_INDEX.getAndIncrement(), resolvedAddrs.length);
                factory.setSocketFactory(new FixedHostSocketFactory(resolvedAddrs[idx]));
            }
            return factory.createSocket(ep.url(), timeoutMs)
                    .addProtocol("binary")
                    .addHeader("User-Agent", BROWSER_USER_AGENT);
        }

        private WsConn connectSingle(Endpoint ep, int timeoutMs, List<WebSocket> waveList,
                                     AtomicReference<WsConn> winner, AtomicBoolean waveCancelled, Object raceLock) throws Exception {
            if (closedFlag.get() || (waveCancelled != null && waveCancelled.get()) || (winner != null && winner.get() != null)) {
                return null;
            }
            // Enforce timed + deduplicated DNS resolution first (IPv4 preferred)
            InetAddress[] resolvedAddrs = resolveHostWithTimeout(ep.host, timeoutMs);
            if (closedFlag.get() || (waveCancelled != null && waveCancelled.get()) || (winner != null && winner.get() != null)) {
                return null;
            }
            final WebSocket ws = buildWs(ep, resolvedAddrs, timeoutMs);
            final WsConn holder = new WsConn(ws, ep);
            ws.addListener(new WebSocketAdapter() {
                @Override
                public void onBinaryMessage(WebSocket websocket, byte[] binary) {
                    if (binary == null || binary.length == 0) {
                        return;
                    }
                    try {
                        boolean firstRx = false;
                        byte[] outData;
                        synchronized (rxLock) {
                            Cipher dec;
                            synchronized (stateLock) {
                                if (closedFlag.get() || conn != holder || holder.relayDec == null) {
                                    return;
                                }
                                dec = holder.relayDec;
                                if (!receivedServerData) {
                                    receivedServerData = true;
                                    replayChunks.clear();
                                    replayBytes = 0;
                                    firstRx = true;
                                }
                            }
                            recordRx();
                            byte[] plain = dec.update(binary);
                            outData = cltEnc.update(plain);
                            OutputStream out = clientOut;
                            if (out != null) {
                                synchronized (out) {
                                    out.write(outData);
                                    out.flush();
                                }
                            }
                        }
                        if (firstRx) {
                            markEndpointSuccess(ep);
                        }
                        rxBytes.addAndGet(outData.length);
                    } catch (Throwable e) {
                        handleUpstreamDrop(holder, "rx_" + e.getClass().getSimpleName());
                    }
                }

                @Override
                public void onDisconnected(WebSocket websocket, WebSocketFrame serverCloseFrame,
                                           WebSocketFrame clientCloseFrame, boolean closedByServer) {
                    String reason = holder.forcedCloseReason != null
                            ? holder.forcedCloseReason
                            : (closedByServer ? "ws_close_frame" : "ws_eof");
                    boolean active;
                    synchronized (stateLock) {
                        active = (conn == holder);
                        if (!active && holder.relayDec == null) {
                            holder.droppedBeforeActivateReason = reason;
                        }
                    }
                    if (active) {
                        handleUpstreamDrop(holder, reason);
                    }
                }

                @Override
                public void onError(WebSocket websocket, WebSocketException cause) {
                    String reason = holder.forcedCloseReason != null
                            ? holder.forcedCloseReason
                            : ("ws_err:" + (cause != null ? cause.getError() : "unknown"));
                    boolean active;
                    synchronized (stateLock) {
                        active = (conn == holder);
                        if (!active && holder.relayDec == null) {
                            holder.droppedBeforeActivateReason = reason;
                        }
                    }
                    if (active) {
                        handleUpstreamDrop(holder, reason);
                    }
                }
            });

            if (waveList != null) waveList.add(ws);
            connectingSockets.add(ws);
            try {
                if (closedFlag.get() || (waveCancelled != null && waveCancelled.get()) || (winner != null && winner.get() != null)) {
                    return null;
                }
                ws.connect();
                try {
                    Socket sock = ws.getSocket();
                    if (sock != null) {
                        sock.setTcpNoDelay(true);
                        sock.setKeepAlive(true);
                        sock.setSendBufferSize(SOCK_BUF_BYTES);
                        sock.setReceiveBufferSize(SOCK_BUF_BYTES);
                        sock.setSoTimeout(WS_READ_SO_TIMEOUT_MS);
                    }
                } catch (Throwable ignored) {
                }
            } finally {
                connectingSockets.remove(ws);
            }

            if (winner != null) {
                boolean took = false;
                synchronized (raceLock) {
                    if (winner.get() == null && !closedFlag.get() && (waveCancelled == null || !waveCancelled.get())) {
                        winner.set(holder);
                        took = true;
                        raceLock.notifyAll();
                    }
                }
                if (!took) {
                    holder.close((waveCancelled != null && waveCancelled.get()) ? "wave_cancelled" : "race_lost");
                    return null;
                }
            } else if (closedFlag.get() || (waveCancelled != null && waveCancelled.get())) {
                holder.close("closed");
                return null;
            }
            return holder;
        }

        private WsConn connectWithFailover(Endpoint skipEp) {
            if (!ApplicationLoader.isNetworkOnline()) {
                return null;
            }
            int baseTimeout = PixelGramConfig.wsProxyConnectTimeoutMs > 0
                    ? Math.max(2000, Math.min(8000, PixelGramConfig.wsProxyConnectTimeoutMs))
                    : DEFAULT_CONNECT_TIMEOUT_MS;
            int timeoutMs = Math.min(baseTimeout, 4000);
            List<Endpoint> candidates = buildCandidateEndpoints(targetDc, dcIdx);
            if (skipEp != null && candidates.size() > 1) {
                String skipKey = endpointKey(skipEp);
                candidates.removeIf(ep -> skipKey.equals(endpointKey(ep)));
                candidates.add(skipEp);
            }

            int idx = 0;
            while (idx < candidates.size() && !closedFlag.get()) {
                final Endpoint ep1 = candidates.get(idx++);
                final Endpoint ep2 = (idx < candidates.size()) ? candidates.get(idx++) : null;
                final long waveStart = SystemClock.elapsedRealtime();

                final Object raceLock = new Object();
                final AtomicReference<WsConn> winner = new AtomicReference<>();
                final AtomicBoolean waveCancelled = new AtomicBoolean(false);
                final AtomicBoolean secondStarted = new AtomicBoolean(false);
                final AtomicInteger pending = new AtomicInteger(1);
                final List<WebSocket> waveSockets = new java.util.concurrent.CopyOnWriteArrayList<>();

                Runnable launchEp1 = () -> {
                    long t0 = SystemClock.elapsedRealtime();
                    try {
                        WsConn c = connectSingle(ep1, timeoutMs, waveSockets, winner, waveCancelled, raceLock);
                        if (c != null) {
                            long dt = SystemClock.elapsedRealtime() - t0;
                            Log.i(LOG_TAG, "#" + id + " DC" + dcIdx + " connected " + (ep1.tls ? "wss://" : "ws://")
                                    + ep1.host + " in " + dt + "ms");
                        }
                    } catch (Throwable e) {
                        if (winner.get() == null && !waveCancelled.get()) {
                            recordConnectFailure(ep1, SystemClock.elapsedRealtime() - t0, timeoutMs, e);
                        }
                    } finally {
                        if (pending.decrementAndGet() == 0) {
                            synchronized (raceLock) { raceLock.notifyAll(); }
                        }
                    }
                };

                try {
                    RACE_EXECUTOR.execute(launchEp1);
                } catch (java.util.concurrent.RejectedExecutionException re) {
                    long t0 = SystemClock.elapsedRealtime();
                    try {
                        WsConn c = connectSingle(ep1, timeoutMs, null, null, waveCancelled, null);
                        if (c != null) {
                            Log.i(LOG_TAG, "#" + id + " DC" + dcIdx + " connected " + (ep1.tls ? "wss://" : "ws://")
                                    + ep1.host + " in " + (SystemClock.elapsedRealtime() - t0) + "ms");
                            return c;
                        }
                    } catch (Throwable e) {
                        recordConnectFailure(ep1, SystemClock.elapsedRealtime() - t0, timeoutMs, e);
                    }
                    continue;
                }

                synchronized (raceLock) {
                    while (winner.get() == null && !closedFlag.get()) {
                        long elapsed = SystemClock.elapsedRealtime() - waveStart;
                        if (ep2 != null && !secondStarted.get() && (elapsed >= RACE_STAGGER_MS || pending.get() == 0)) {
                            secondStarted.set(true);
                            pending.incrementAndGet();
                            try {
                                RACE_EXECUTOR.execute(() -> {
                                    if (closedFlag.get() || waveCancelled.get() || winner.get() != null) {
                                        if (pending.decrementAndGet() == 0) {
                                            synchronized (raceLock) { raceLock.notifyAll(); }
                                        }
                                        return;
                                    }
                                    long t0 = SystemClock.elapsedRealtime();
                                    try {
                                        WsConn c = connectSingle(ep2, timeoutMs, waveSockets, winner, waveCancelled, raceLock);
                                        if (c != null) {
                                            long dt = SystemClock.elapsedRealtime() - t0;
                                            Log.i(LOG_TAG, "#" + id + " DC" + dcIdx + " connected " + (ep2.tls ? "wss://" : "ws://")
                                                    + ep2.host + " in " + dt + "ms (race)");
                                        }
                                    } catch (Throwable e) {
                                        if (winner.get() == null && !waveCancelled.get()) {
                                            recordConnectFailure(ep2, SystemClock.elapsedRealtime() - t0, timeoutMs, e);
                                        }
                                    } finally {
                                        if (pending.decrementAndGet() == 0) {
                                            synchronized (raceLock) { raceLock.notifyAll(); }
                                        }
                                    }
                                });
                            } catch (java.util.concurrent.RejectedExecutionException re) {
                                pending.decrementAndGet();
                            }
                        }
                        if (winner.get() != null || pending.get() == 0) {
                            break;
                        }
                        long totalElapsed = SystemClock.elapsedRealtime() - waveStart;
                        long hardDeadline = timeoutMs + (ep2 != null ? RACE_STAGGER_MS : 0L) + 600L;
                        if (totalElapsed >= hardDeadline) {
                            waveCancelled.set(true);
                            for (WebSocket w : waveSockets) {
                                connectingSockets.remove(w);
                                safeCloseWebSocket(w);
                            }
                            break;
                        }
                        long waitMs = (ep2 != null && !secondStarted.get())
                                ? Math.max(10L, RACE_STAGGER_MS - totalElapsed)
                                : Math.max(10L, Math.min(500L, hardDeadline - totalElapsed));
                        try {
                            raceLock.wait(waitMs);
                        } catch (InterruptedException ie) {
                            waveCancelled.set(true);
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    if (winner.get() == null) {
                        waveCancelled.set(true);
                    }
                }

                WsConn won = winner.get();
                if (won != null) {
                    for (WebSocket w : waveSockets) {
                        if (w != won.ws) {
                            connectingSockets.remove(w);
                            safeCloseWebSocket(w);
                        }
                    }
                    // Do NOT persist working mirror yet — wait for real server bytes in onBinaryMessage!
                    return won;
                }
                for (WebSocket w : waveSockets) {
                    connectingSockets.remove(w);
                    safeCloseWebSocket(w);
                }
            }
            return null;
        }

        private void recordConnectFailure(Endpoint ep, long dt, int timeoutMs, Throwable e) {
            if (closedFlag.get()) return;
            boolean likelySleep = dt > (long) timeoutMs * 3L;
            boolean harshHttp = false;
            if (e instanceof OpeningHandshakeException) {
                StatusLine sl = ((OpeningHandshakeException) e).getStatusLine();
                int code = sl != null ? sl.getStatusCode() : 0;
                harshHttp = (code == 403 || code == 429 || code == 302 || code >= 500);
            }
            if (!likelySleep) {
                markEndpointFailed(ep, harshHttp);
            }
            Log.w(LOG_TAG, "#" + id + " DC" + dcIdx + " fail " + (ep.tls ? "wss://" : "ws://")
                    + ep.host + " (" + dt + "ms): " + e.getMessage());
        }

        private boolean activateConnection(WsConn connected) throws Exception {
            byte[] initPacket = null;
            List<byte[]> replayCopy = null;
            String dropBeforeReason = null;
            synchronized (txLock) {
                synchronized (stateLock) {
                    if (closedFlag.get()) {
                        if (conn == null) {
                            failingOver = false;
                            stateLock.notifyAll();
                        }
                        dropBeforeReason = "closed";
                    } else if (connected.droppedBeforeActivateReason != null) {
                        dropBeforeReason = connected.droppedBeforeActivateReason;
                    } else {
                        generateRelayInit(protoTag, dcIdx);
                        connected.relayDec = relayDec;
                        conn = connected;
                        resetActivityForNewWs();
                        initPacket = relayInit;
                        replayCopy = replayChunks.isEmpty() ? Collections.emptyList() : new ArrayList<>(replayChunks);
                    }
                }
                if (dropBeforeReason == null) {
                    try {
                        long now = SystemClock.elapsedRealtime();
                        connected.ws.sendBinary(initPacket);
                        txBytes.addAndGet(initPacket.length);
                        recordTx(initPacket.length, now);
                        for (byte[] p : replayCopy) {
                            byte[] enc = relayEnc.update(p);
                            connected.ws.sendBinary(enc);
                            txBytes.addAndGet(enc.length);
                            recordTx(enc.length, now);
                        }
                    } finally {
                        synchronized (stateLock) {
                            // Keep failingOver=true if another failover already replaced conn while sending
                            if (conn == connected || closedFlag.get()) {
                                failingOver = false;
                                stateLock.notifyAll();
                            }
                        }
                    }
                    return true;
                }
            }
            connected.close(dropBeforeReason);
            return false;
        }

        private void handleUpstreamDrop(WsConn failed, String reason) {
            boolean doFailover = false;
            final int myGen;
            synchronized (stateLock) {
                if (closedFlag.get() || conn != failed) {
                    return;
                }
                if (!receivedServerData && !replayOverflowed && failoverCount < MAX_PRE_DATA_FAILOVERS) {
                    failingOver = true;
                    failoverCount++;
                    myGen = ++failoverGen;
                    conn = null;
                    doFailover = true;
                } else {
                    myGen = -1;
                }
            }
            if (!doFailover) {
                close(reason);
                return;
            }
            if (!"zero_down".equals(reason) && !"send_err".equals(reason)) {
                markEndpointFailed(failed.endpoint, false);
            }
            failed.close(reason);
            Runnable failoverTask = () -> {
                Endpoint exclude = failed.endpoint;
                try {
                    while (!closedFlag.get()) {
                        WsConn next = connectWithFailover(exclude);
                        if (next == null || closedFlag.get()) {
                            break;
                        }
                        if (activateConnection(next)) {
                            return;
                        }
                        markEndpointFailed(next.endpoint, false);
                        exclude = next.endpoint;
                        synchronized (stateLock) {
                            if (failoverCount >= MAX_PRE_DATA_FAILOVERS) {
                                break;
                            }
                            failoverCount++;
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    synchronized (stateLock) {
                        if (myGen == failoverGen && conn == null) {
                            failingOver = false;
                            stateLock.notifyAll();
                        }
                    }
                }
                close(reason);
            };
            try {
                RACE_EXECUTOR.execute(failoverTask);
            } catch (java.util.concurrent.RejectedExecutionException re) {
                synchronized (stateLock) {
                    if (myGen == failoverGen && conn == null) {
                        failingOver = false;
                        stateLock.notifyAll();
                    }
                }
                close(reason);
            }
        }

        private void generateRelayInit(long protoTag, short dcIdx) throws Exception {
            byte[] rnd = new byte[64];
            while (true) {
                RANDOM.nextBytes(rnd);
                int first = rnd[0] & 0xFF;
                if (first == 0xEF) continue;
                int start = ByteBuffer.wrap(rnd, 0, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                if (start == 0x44414548 || start == 0x54534F50 || start == 0x20544547
                        || start == 0xEEEEEEEE || start == 0xDDDDDDDD) {
                    continue;
                }
                int cont = ByteBuffer.wrap(rnd, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                if (cont == 0) continue;
                break;
            }

            byte[] rEncKey = Arrays.copyOfRange(rnd, 8, 40);
            byte[] rEncIv = Arrays.copyOfRange(rnd, 40, 56);
            relayEnc = createCtrCipher(rEncKey, rEncIv);

            byte[] rev = reverseSlice(rnd, 8, 48);
            byte[] rDecKey = Arrays.copyOfRange(rev, 0, 32);
            byte[] rDecIv = Arrays.copyOfRange(rev, 32, 48);
            relayDec = createCtrCipher(rDecKey, rDecIv);

            byte[] dummy = new byte[64];
            ByteBuffer.wrap(dummy, 56, 4).order(ByteOrder.LITTLE_ENDIAN).putInt((int) protoTag);
            ByteBuffer.wrap(dummy, 60, 2).order(ByteOrder.LITTLE_ENDIAN).putShort(dcIdx);
            byte[] tail = new byte[2];
            RANDOM.nextBytes(tail);
            dummy[62] = tail[0];
            dummy[63] = tail[1];

            byte[] encDummy = relayEnc.update(dummy);
            System.arraycopy(encDummy, 56, rnd, 56, 8);
            relayInit = rnd;
        }

        void close() {
            close("closed");
        }

        private static String fmtBytes(long b) {
            return b < 10240 ? (b + "B") : ((b / 1024) + "KB");
        }

        void close(String reason) {
            if (!closedFlag.compareAndSet(false, true)) return;
            ACTIVE_SESSIONS.remove(this);
            stopWatchdogIfIdle();
            long dur = SystemClock.elapsedRealtime() - startMs;
            if (txBytes.get() > 0 || rxBytes.get() > 0 || !"eof".equals(reason)) {
                Log.i(LOG_TAG, "#" + id + " DC" + dcIdx + " closed (" + reason + ") dur=" + dur
                        + "ms tx=" + fmtBytes(txBytes.get()) + " rx=" + fmtBytes(rxBytes.get()));
            }
            synchronized (stateLock) {
                failingOver = false;
                stateLock.notifyAll();
            }
            for (WebSocket w : connectingSockets) {
                safeCloseWebSocket(w);
            }
            connectingSockets.clear();
            WsConn cur = conn;
            conn = null;
            if (cur != null) {
                cur.close(reason);
            }
            try {
                client.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
