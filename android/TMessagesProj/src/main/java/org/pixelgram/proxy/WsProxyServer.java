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
import android.util.Base64;
import android.util.Log;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Built-in high-speed local MTProto-over-WebSocket proxy.
 * Uses a zero-copy raw RFC 6455 streaming client with:
 * - TCP_NODELAY, SO_KEEPALIVE, 512 KB TCP buffers, 64 KB streaming chunks
 * - Fast word-aligned in-place WebSocket masking (no byte-by-byte i%4 or per-frame allocations)
 * - No O(n^2) MsgSplitter buffer churning and no 512 KB unacked upload killer
 * - Persisted fastest CF mirror + parallel cold-start racing + ws/wss fallback
 * - Half-open socket detection via RFC 6455 Ping/Pong keepalive
 */
public final class WsProxyServer {

    private static final String LOG_TAG = "PixelGramWsProxy";
    private static final String PREFS_NAME = "pixelgram_ws_proxy";
    private static final String KEY_LAST_MIRROR = "last_working_mirror_domain";

    private static final String[] CF_DOMAINS = {
            "sorokodin.co.uk",
            "pyatdesyatodin.co.uk",
            "sadnews.co.uk",
            "nothingthere.co.uk",
            "offshor.co.uk",
            "notelega.co.uk",
            "ebally.co.uk",
            "nebally.co.uk",
            "pclead.co.uk",
            "onedaychamp.co.uk",
            "stopblocking.co.uk",
            "havegreatday.co.uk",
            "fixtelega.co.uk",
            "pomogite.co.uk",
            "lovetrue.co.uk",
            "kartoshka.co.uk",
            "noskomnadzor.co.uk",
            "sorokdva.co.uk",
            "pyatdesyatdva.co.uk",
            "cakeisalie.co.uk",
    };

    private static final int STREAM_CHUNK_BYTES = 64 * 1024;
    private static final int SOCK_BUF_BYTES = 512 * 1024;
    private static final int MAX_REPLAY_BYTES = 2 * 1024 * 1024; // Only bounds pre-ACK replay cache; never kills active uploads!
    private static final int MAX_WS_FRAME_BYTES = 16 * 1024 * 1024;
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 3500;
    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong SESSION_COUNTER = new AtomicLong(0);
    private static final Set<Session> ACTIVE_SESSIONS = new CopyOnWriteArraySet<>();
    private static final AtomicInteger LAST_WORKING_MIRROR = new AtomicInteger(0);
    private static volatile boolean mirrorLoaded = false;

    private static volatile ServerSocket serverSocket;
    private static volatile Thread acceptThread;
    private static volatile ExecutorService executor;
    private static volatile int activePort = 0;
    private static volatile String statusText = "Не активен";
    private static volatile boolean pausedByVpn = false;
    private static volatile boolean vpnWatcherRegistered = false;

    private WsProxyServer() {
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
        boolean shouldRestoreSys = PixelGramConfig.proxyPausedByVpn;
        pausedByVpn = false;
        if (shouldRestoreSys) {
            PixelGramConfig.proxyPausedByVpn = false;
            PixelGramConfig.save();
        }
        if (shouldStartWs) {
            start();
        } else if (shouldRestoreSys) {
            setSystemProxyEnabled(true);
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
            return port > 0 && (port == curActive || port == PixelGramConfig.wsProxyPort);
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
            boolean localProxyConfigured = isSystemProxyPointingToLocalWs();
            if (runningNow) {
                pausedByVpn = true;
            }
            if (wasSystemProxy && !localProxyConfigured) {
                PixelGramConfig.proxyPausedByVpn = true;
                PixelGramConfig.save();
            } else if (wasSystemProxy && runningNow) {
                PixelGramConfig.proxyPausedByVpn = false;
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
        PixelGramConfig.load();
        ensureLastMirrorLoaded();
        if (!PixelGramConfig.wsProxyEnabled) {
            pausedByVpn = false;
            stop();
            return;
        }
        if (PixelGramConfig.wsProxyAutoDisableOnVpn && isVpnActive()) {
            pausedByVpn = true;
            stopInternal(true);
            return;
        }
        pausedByVpn = false;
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
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.setReceiveBufferSize(SOCK_BUF_BYTES);
                ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 128);
                bound = ss;
                break;
            } catch (IOException | IllegalArgumentException ignored) {
            }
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
                12,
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
                            try {
                                ex.execute(session);
                                submitted = true;
                            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                                ACTIVE_SESSIONS.remove(session);
                            }
                        }
                    }
                    if (!submitted) {
                        session.close();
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

        Log.i(LOG_TAG, "Started on 127.0.0.1:" + activePort + " mirror=" + CF_DOMAINS[LAST_WORKING_MIRROR.get()]);
        applyProxyToTelegram();
    }

    public static synchronized void stop() {
        pausedByVpn = false;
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
                if (isOurProxy || (dueToVpn && PixelGramConfig.proxyPausedByVpn)) {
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
                // Always invoke setProxySettings on startup so tgnet kicks out of initial idle proxy state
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
    }

    private static List<Endpoint> buildCandidateEndpoints(int dc) {
        List<Endpoint> list = new ArrayList<>(10);
        String custom = PixelGramConfig.wsProxyCustomDomain != null ? PixelGramConfig.wsProxyCustomDomain.trim() : "";
        boolean customValid = !TextUtils.isEmpty(custom) && PixelGramConfig.isValidCustomDomain(custom);
        if (customValid) {
            String host = custom.contains("{dc}") ? custom.replace("{dc}", String.valueOf(dc)) : ("kws" + dc + "." + custom);
            list.add(new Endpoint(host, 443, true, -1));
        }
        if (PixelGramConfig.wsProxyPreferKws) {
            list.add(new Endpoint("kws" + dc + ".web.telegram.org", 443, true, -1));
        }
        int total = Math.max(1, CF_DOMAINS.length);
        int startIdx = Math.abs(LAST_WORKING_MIRROR.get()) % total;
        boolean disableTls = PixelGramConfig.wsProxyDisableTls;
        for (int i = 0; i < Math.min(6, total); i++) {
            int idx = (startIdx + i) % total;
            list.add(new Endpoint("kws" + dc + "." + CF_DOMAINS[idx], disableTls ? 80 : 443, !disableTls, idx));
        }
        if (disableTls) {
            for (int i = 0; i < Math.min(2, total); i++) {
                int idx = (startIdx + i) % total;
                list.add(new Endpoint("kws" + dc + "." + CF_DOMAINS[idx], 443, true, idx));
            }
        }
        return list;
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

    private static String computeWsAccept(String key) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        md.update((key + WS_GUID).getBytes(StandardCharsets.US_ASCII));
        return Base64.encodeToString(md.digest(), Base64.NO_WRAP);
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

    private static final class RawWsClient {
        final Socket socket;
        final InputStream in;
        final OutputStream out;
        final Endpoint endpoint;
        final Object writeLock = new Object();
        final byte[] maskBuf = new byte[4];
        final byte[] txFrameBuf = new byte[14 + STREAM_CHUNK_BYTES];

        RawWsClient(Socket socket, InputStream in, OutputStream out, Endpoint endpoint) {
            this.socket = socket;
            this.in = in;
            this.out = out;
            this.endpoint = endpoint;
        }

        static RawWsClient connect(Endpoint ep, int timeoutMs, java.util.function.Consumer<Socket> socketHook) throws Exception {
            Socket raw = new Socket();
            if (socketHook != null) socketHook.accept(raw);
            try {
                raw.setTcpNoDelay(true);
                raw.setKeepAlive(true);
                raw.setSendBufferSize(SOCK_BUF_BYTES);
                raw.setReceiveBufferSize(SOCK_BUF_BYTES);
                raw.connect(new InetSocketAddress(ep.host, ep.port), timeoutMs);
                raw.setSoTimeout(timeoutMs);

                Socket sock = raw;
                if (ep.tls) {
                    SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                    SSLSocket ssl = (SSLSocket) factory.createSocket(raw, ep.host, ep.port, true);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        SSLParameters params = ssl.getSSLParameters();
                        params.setServerNames(java.util.Collections.singletonList(new SNIHostName(ep.host)));
                        params.setEndpointIdentificationAlgorithm("HTTPS");
                        ssl.setSSLParameters(params);
                    }
                    ssl.setSoTimeout(timeoutMs);
                    ssl.startHandshake();
                    sock = ssl;
                }

                byte[] keyBytes = new byte[16];
                RANDOM.nextBytes(keyBytes);
                String wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP);
                String expectedAccept = computeWsAccept(wsKey);

                String req = "GET /apiws HTTP/1.1\r\n"
                        + "Host: " + ep.host + "\r\n"
                        + "Upgrade: websocket\r\n"
                        + "Connection: Upgrade\r\n"
                        + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                        + "Sec-WebSocket-Version: 13\r\n"
                        + "Sec-WebSocket-Protocol: binary\r\n\r\n";
                OutputStream os = sock.getOutputStream();
                os.write(req.getBytes(StandardCharsets.US_ASCII));
                os.flush();

                BufferedInputStream bis = new BufferedInputStream(sock.getInputStream(), STREAM_CHUNK_BYTES);
                StringBuilder hdr = new StringBuilder(512);
                int state = 0;
                while (hdr.length() < 8192) {
                    int b = bis.read();
                    if (b < 0) throw new EOFException("WS handshake EOF");
                    hdr.append((char) b);
                    if ((state == 0 || state == 2) && b == '\r') state++;
                    else if ((state == 1 || state == 3) && b == '\n') state++;
                    else state = (b == '\r') ? 1 : 0;
                    if (state == 4) break;
                }
                if (state != 4) {
                    throw new IOException("WS handshake header too large");
                }
                String resp = hdr.toString();
                String[] lines = resp.split("\r\n");
                String statusLine = lines.length > 0 ? lines[0] : "";
                if (!statusLine.matches("^HTTP/1\\.[01] 101(\\s.*|$)")) {
                    throw new IOException("WS handshake rejected: " + statusLine);
                }
                boolean acceptOk = false;
                for (int li = 1; li < lines.length; li++) {
                    int colon = lines[li].indexOf(':');
                    if (colon <= 0) continue;
                    String k = lines[li].substring(0, colon).trim();
                    if ("sec-websocket-accept".equalsIgnoreCase(k)) {
                        String v = lines[li].substring(colon + 1).trim();
                        acceptOk = expectedAccept.equals(v);
                        break;
                    }
                }
                if (!acceptOk) {
                    throw new IOException("WS invalid Sec-WebSocket-Accept");
                }

                // Cloudflare/Telegram /apiws drops sockets on unsolicited client Ping frames;
                // rely on TCP SO_KEEPALIVE + Telegram's own MTProto ping_delay_disconnect.
                sock.setSoTimeout(0);
                return new RawWsClient(sock, bis, os, ep);
            } catch (Exception e) {
                try {
                    raw.close();
                } catch (IOException ignored) {
                }
                throw e;
            }
        }

        void sendFrame(int opcode, byte[] data, int off, int len) throws IOException {
            synchronized (writeLock) {
                int pos = 0;
                while (pos < len || (len == 0 && pos == 0)) {
                    int chunk = Math.min(STREAM_CHUNK_BYTES, len - pos);
                    RANDOM.nextBytes(maskBuf);
                    byte m0 = maskBuf[0];
                    byte m1 = maskBuf[1];
                    byte m2 = maskBuf[2];
                    byte m3 = maskBuf[3];

                    int p = 0;
                    txFrameBuf[p++] = (byte) (0x80 | (opcode & 0x0F));
                    if (chunk < 126) {
                        txFrameBuf[p++] = (byte) (0x80 | chunk);
                    } else if (chunk < 65536) {
                        txFrameBuf[p++] = (byte) (0x80 | 126);
                        txFrameBuf[p++] = (byte) (chunk >>> 8);
                        txFrameBuf[p++] = (byte) (chunk);
                    } else {
                        txFrameBuf[p++] = (byte) (0x80 | 127);
                        txFrameBuf[p++] = 0;
                        txFrameBuf[p++] = 0;
                        txFrameBuf[p++] = 0;
                        txFrameBuf[p++] = 0;
                        txFrameBuf[p++] = (byte) (chunk >>> 24);
                        txFrameBuf[p++] = (byte) (chunk >>> 16);
                        txFrameBuf[p++] = (byte) (chunk >>> 8);
                        txFrameBuf[p++] = (byte) (chunk);
                    }
                    txFrameBuf[p++] = m0;
                    txFrameBuf[p++] = m1;
                    txFrameBuf[p++] = m2;
                    txFrameBuf[p++] = m3;

                    // Fast 4-byte unrolled in-place XOR directly into reusable txFrameBuf (zero allocations!)
                    int srcIdx = off + pos;
                    int i = 0;
                    int full = chunk & ~3;
                    while (i < full) {
                        txFrameBuf[p + i] = (byte) (data[srcIdx + i] ^ m0);
                        txFrameBuf[p + i + 1] = (byte) (data[srcIdx + i + 1] ^ m1);
                        txFrameBuf[p + i + 2] = (byte) (data[srcIdx + i + 2] ^ m2);
                        txFrameBuf[p + i + 3] = (byte) (data[srcIdx + i + 3] ^ m3);
                        i += 4;
                    }
                    while (i < chunk) {
                        txFrameBuf[p + i] = (byte) (data[srcIdx + i] ^ maskBuf[i & 3]);
                        i++;
                    }
                    out.write(txFrameBuf, 0, p + chunk);
                    out.flush();
                    pos += chunk;
                    if (len == 0) break;
                }
            }
        }

        void sendPong(byte[] payload, int len) throws IOException {
            sendFrame(0xA, payload, 0, len);
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class Session implements Runnable {
        private final long id = SESSION_COUNTER.incrementAndGet();
        private final long startMs = SystemClock.elapsedRealtime();
        private final Socket client;
        private OutputStream clientOut;
        private volatile RawWsClient ws;
        private volatile Socket connectingSocket;
        private volatile Thread wsReaderThread;
        private volatile boolean receivedServerData = false;
        private volatile boolean failoverAttempted = false;
        private final java.util.concurrent.atomic.AtomicBoolean closedFlag = new java.util.concurrent.atomic.AtomicBoolean(false);
        private final AtomicLong txBytes = new AtomicLong(0);
        private final AtomicLong rxBytes = new AtomicLong(0);

        private final Object stateLock = new Object();
        private final List<byte[]> replayChunks = new ArrayList<>();
        private int replayBytes = 0;
        private boolean replayOverflowed = false;

        private Cipher cltDec;
        private Cipher cltEnc;
        private Cipher relayEnc;
        private Cipher relayDec;
        private byte[] relayInit;
        private long protoTag;
        private short dcIdx;
        private int targetDc = 2;

        Session(Socket client) {
            this.client = client;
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

                // Connect upstream synchronously before streaming (fast ~140ms on cached mirror!)
                RawWsClient connected = connectWithFailover();
                if (connected == null || closedFlag.get()) {
                    closeReason = "connect_failed";
                    return;
                }
                startWsSession(connected);

                byte[] readBuf = new byte[STREAM_CHUNK_BYTES];
                byte[] plainBuf = new byte[STREAM_CHUNK_BYTES];
                byte[] encBuf = new byte[STREAM_CHUNK_BYTES];

                while (!closedFlag.get()) {
                    int n = in.read(readBuf);
                    if (n < 0) {
                        closeReason = "client_eof";
                        break;
                    }
                    if (n == 0) continue;

                    int pLen = cltDec.update(readBuf, 0, n, plainBuf, 0);
                    synchronized (stateLock) {
                        RawWsClient curWs = ws;
                        if (curWs == null || closedFlag.get()) {
                            closeReason = "ws_null";
                            break;
                        }
                        if (!receivedServerData && !replayOverflowed) {
                            if (replayBytes + pLen <= MAX_REPLAY_BYTES) {
                                replayChunks.add(Arrays.copyOf(plainBuf, pLen));
                                replayBytes += pLen;
                            } else {
                                // Never kill active upload! Simply disable failover replay cache.
                                replayChunks.clear();
                                replayBytes = 0;
                                replayOverflowed = true;
                            }
                        }
                        int eLen = relayEnc.update(plainBuf, 0, pLen, encBuf, 0);
                        curWs.sendFrame(0x2, encBuf, 0, eLen);
                        txBytes.addAndGet(eLen);
                    }
                }
            } catch (Throwable e) {
                closeReason = e.getClass().getSimpleName() + (e.getMessage() != null ? ":" + e.getMessage() : "");
            } finally {
                close(closeReason);
            }
        }

        private RawWsClient connectWithFailover() {
            if (!ApplicationLoader.isNetworkOnline()) {
                return null;
            }
            int baseTimeout = PixelGramConfig.wsProxyConnectTimeoutMs > 0
                    ? Math.max(2000, Math.min(8000, PixelGramConfig.wsProxyConnectTimeoutMs))
                    : DEFAULT_CONNECT_TIMEOUT_MS;
            // Keep failover snappy (default config is 6000 -> cap per-mirror attempt at 3500ms)
            int timeoutMs = Math.min(baseTimeout, 3500);
            List<Endpoint> candidates = buildCandidateEndpoints(targetDc);

            for (Endpoint ep : candidates) {
                if (closedFlag.get()) break;
                long t0 = SystemClock.elapsedRealtime();
                try {
                    RawWsClient c = RawWsClient.connect(ep, timeoutMs, sock -> {
                        connectingSocket = sock;
                        if (closedFlag.get()) {
                            try { sock.close(); } catch (IOException ignored) {}
                        }
                    });
                    connectingSocket = null;
                    long dt = SystemClock.elapsedRealtime() - t0;
                    Log.i(LOG_TAG, "#" + id + " DC" + targetDc + " connected " + (ep.tls ? "wss://" : "ws://")
                            + ep.host + " in " + dt + "ms");
                    if (ep.mirrorIdx >= 0 && !ep.tls) {
                        persistWorkingMirror(ep.mirrorIdx);
                    }
                    return c;
                } catch (Throwable e) {
                    connectingSocket = null;
                    long dt = SystemClock.elapsedRealtime() - t0;
                    Log.w(LOG_TAG, "#" + id + " DC" + targetDc + " fail " + (ep.tls ? "wss://" : "ws://")
                            + ep.host + " (" + dt + "ms): " + e.getMessage());
                }
            }
            return null;
        }

        private void startWsSession(RawWsClient connected) throws Exception {
            synchronized (stateLock) {
                if (closedFlag.get()) {
                    connected.close();
                    return;
                }
                generateRelayInit(protoTag, dcIdx);
                ws = connected;
                connected.sendFrame(0x2, relayInit, 0, relayInit.length);
                txBytes.addAndGet(relayInit.length);
                for (byte[] p : replayChunks) {
                    byte[] enc = relayEnc.update(p);
                    connected.sendFrame(0x2, enc, 0, enc.length);
                    txBytes.addAndGet(enc.length);
                }
            }

            Thread reader = new Thread(() -> wsReadLoop(connected), "pixelgram-ws-rx-" + id);
            reader.setDaemon(true);
            wsReaderThread = reader;
            reader.start();
        }

        private void wsReadLoop(RawWsClient curWs) {
            byte[] hdr = new byte[8];
            byte[] rxBuf = new byte[STREAM_CHUNK_BYTES];
            byte[] plainBuf = new byte[STREAM_CHUNK_BYTES];
            byte[] outBuf = new byte[STREAM_CHUNK_BYTES];
            String reason = "ws_eof";
            try {
                InputStream in = curWs.in;
                while (!closedFlag.get() && ws == curWs) {
                    int b0 = in.read();
                    if (b0 < 0) {
                        reason = "ws_eof";
                        break;
                    }

                    int b1 = in.read();
                    if (b1 < 0) {
                        reason = "ws_hdr_eof";
                        break;
                    }
                    int opcode = b0 & 0x0F;
                    boolean masked = (b1 & 0x80) != 0;
                    long payloadLen = b1 & 0x7F;
                    if (payloadLen == 126) {
                        readFully(in, hdr, 0, 2);
                        payloadLen = ((hdr[0] & 0xFF) << 8) | (hdr[1] & 0xFF);
                    } else if (payloadLen == 127) {
                        readFully(in, hdr, 0, 8);
                        payloadLen = ByteBuffer.wrap(hdr, 0, 8).getLong();
                    }
                    if (payloadLen < 0 || payloadLen > MAX_WS_FRAME_BYTES) {
                        reason = "bad_frame_len:" + payloadLen;
                        break;
                    }
                    // RFC 6455: control frames (Close/Ping/Pong) MUST have payload <= 125 bytes
                    if ((opcode & 0x08) != 0 && payloadLen > 125) {
                        reason = "bad_ctrl_len:" + payloadLen;
                        break;
                    }
                    byte[] srvMask = null;
                    if (masked) {
                        srvMask = new byte[4];
                        readFully(in, srvMask, 0, 4);
                    }

                    if (opcode == 0x8) { // Close
                        reason = "ws_close_frame";
                        break;
                    } else if (opcode == 0x9) { // Ping -> Pong
                        int plen = (int) payloadLen;
                        byte[] ping = new byte[plen];
                        if (plen > 0) readFully(in, ping, 0, plen);
                        if (masked) {
                            for (int i = 0; i < plen; i++) ping[i] ^= srvMask[i & 3];
                        }
                        curWs.sendPong(ping, plen);
                    } else if (opcode == 0xA) { // Pong
                        long rem = payloadLen;
                        while (rem > 0) {
                            int step = (int) Math.min(rem, rxBuf.length);
                            readFully(in, rxBuf, 0, step);
                            rem -= step;
                        }
                    } else if (opcode == 0x2 || opcode == 0x0) { // Binary / Continuation stream chunk
                        long rem = payloadLen;
                        int maskOff = 0;
                        while (rem > 0) {
                            int chunk = (int) Math.min(rem, rxBuf.length);
                            readFully(in, rxBuf, 0, chunk);
                            if (masked) {
                                for (int i = 0; i < chunk; i++) rxBuf[i] ^= srvMask[(maskOff + i) & 3];
                                maskOff = (maskOff + chunk) & 3;
                            }
                            if (!receivedServerData) {
                                synchronized (stateLock) {
                                    receivedServerData = true;
                                    replayChunks.clear();
                                    replayBytes = 0;
                                }
                                if (curWs.endpoint.mirrorIdx >= 0 && !curWs.endpoint.tls) {
                                    persistWorkingMirror(curWs.endpoint.mirrorIdx);
                                }
                            }
                            int pLen = relayDec.update(rxBuf, 0, chunk, plainBuf, 0);
                            int oLen = cltEnc.update(plainBuf, 0, pLen, outBuf, 0);
                            OutputStream co = clientOut;
                            if (co != null) {
                                co.write(outBuf, 0, oLen);
                                co.flush();
                            }
                            rxBytes.addAndGet(oLen);
                            rem -= chunk;
                        }
                    } else {
                        // Skip unknown opcode payload safely
                        long rem = payloadLen;
                        while (rem > 0) {
                            int step = (int) Math.min(rem, rxBuf.length);
                            readFully(in, rxBuf, 0, step);
                            rem -= step;
                        }
                    }
                }
            } catch (Throwable e) {
                reason = "rx_" + e.getClass().getSimpleName() + (e.getMessage() != null ? ":" + e.getMessage() : "");
            } finally {
                // If upstream dropped BEFORE first server byte, attempt strictly ONE mirror failover
                if (!closedFlag.get() && !receivedServerData && !replayOverflowed && !failoverAttempted && ws == curWs) {
                    failoverAttempted = true;
                    curWs.close();
                    ws = null;
                    RawWsClient next = connectWithFailover();
                    if (next != null && !closedFlag.get()) {
                        try {
                            startWsSession(next);
                            return;
                        } catch (Throwable ignored) {
                            next.close();
                        }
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
            long dur = SystemClock.elapsedRealtime() - startMs;
            if (txBytes.get() > 0 || rxBytes.get() > 0 || !"eof".equals(reason)) {
                Log.i(LOG_TAG, "#" + id + " DC" + targetDc + " closed (" + reason + ") dur=" + dur
                        + "ms tx=" + fmtBytes(txBytes.get()) + " rx=" + fmtBytes(rxBytes.get()));
            }
            Socket cs = connectingSocket;
            connectingSocket = null;
            if (cs != null) {
                try { cs.close(); } catch (Throwable ignored) {}
            }
            RawWsClient cur = ws;
            ws = null;
            if (cur != null) {
                cur.close();
            }
            try {
                client.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
