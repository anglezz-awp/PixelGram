package org.pixelgram.proxy;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.text.TextUtils;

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
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Built-in local MTProto-over-WebSocket proxy (ported 1:1 from PixelGram's pixelgram_ws_proxy.cpp / Flowseal tg-ws-proxy).
 */
public final class WsProxyServer {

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

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong SESSION_COUNTER = new AtomicLong(0);
    private static final Set<Session> ACTIVE_SESSIONS = new CopyOnWriteArraySet<>();
    private static volatile int lastWorkingMirror = 0;

    private static volatile ServerSocket serverSocket;
    private static volatile Thread acceptThread;
    private static volatile ExecutorService executor;
    private static volatile int activePort = 0;
    private static volatile String statusText = "Не активен";
    private static volatile boolean pausedByVpn = false;
    private static volatile boolean vpnWatcherRegistered = false;

    private WsProxyServer() {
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

    private static void restoreAfterVpnPause() {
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

    private static void handleVpnStateChanged(boolean vpnActive) {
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
            if (runningNow) {
                pausedByVpn = true;
            }
            if (wasSystemProxy) {
                PixelGramConfig.proxyPausedByVpn = true;
                PixelGramConfig.save();
            }
            if (runningNow) {
                stopInternal(true);
            } else if (wasSystemProxy) {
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
                ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 64);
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
                4,
                64,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(64),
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

        applyProxyToTelegram();
    }

    public static synchronized void stop() {
        pausedByVpn = false;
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
            s.close();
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
                ProxySettings settings = ProxySettings.builder()
                        .setAddress("127.0.0.1")
                        .setPort(port)
                        .setUser("")
                        .setPassword("")
                        .setSecret(secret)
                        .setType(ProxySettings.Type.MTPROTO)
                        .build();

                SharedConfig.ProxyInfo existingLocal = null;
                for (SharedConfig.ProxyInfo p : SharedConfig.proxyList) {
                    if ("127.0.0.1".equals(p.settings.getAddress())
                            && p.settings.getType() == ProxySettings.Type.MTPROTO
                            && p.settings.getPort() == port
                            && secret.equals(p.settings.getSecret())) {
                        existingLocal = p;
                        break;
                    }
                }
                if (existingLocal != null) {
                    SharedConfig.deleteProxy(existingLocal);
                }
                SharedConfig.ProxyInfo info = SharedConfig.addProxy(new SharedConfig.ProxyInfo(settings));
                SharedConfig.currentProxy = info;
                SharedConfig.saveProxyList();

                MessagesController.getGlobalMainSettings().edit()
                        .putBoolean("proxy_enabled", true)
                        .putString("proxy_ip", "127.0.0.1")
                        .putInt("proxy_port", port)
                        .putString("proxy_user", "")
                        .putString("proxy_pass", "")
                        .putString("proxy_secret", secret)
                        .apply();

                ConnectionsManager.setProxySettings(true, settings);
            } catch (Throwable e) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("WsProxy applyProxy error", e);
                }
            }
        });
    }

    private static String getWsUrl(int dc, int mirrorIndex) {
        String custom = PixelGramConfig.wsProxyCustomDomain != null ? PixelGramConfig.wsProxyCustomDomain.trim() : "";
        boolean customValid = !TextUtils.isEmpty(custom) && PixelGramConfig.isValidCustomDomain(custom);
        String host;
        boolean isCfMirror = false;
        if (customValid && mirrorIndex == 0) {
            host = custom.contains("{dc}") ? custom.replace("{dc}", String.valueOf(dc)) : ("kws" + dc + "." + custom);
            isCfMirror = false; // Never downgrade arbitrary custom domains to plaintext ws://
        } else if (PixelGramConfig.wsProxyPreferKws && mirrorIndex == 0) {
            host = "kws" + dc + ".web.telegram.org";
        } else {
            int cfIdx = PixelGramConfig.wsProxyPreferKws ? mirrorIndex - 1 : mirrorIndex;
            if (customValid) cfIdx--;
            if (cfIdx >= 0 && cfIdx < CF_DOMAINS.length) {
                host = "kws" + dc + "." + CF_DOMAINS[cfIdx];
                isCfMirror = true;
            } else {
                host = "kws" + dc + ".web.telegram.org";
            }
        }
        boolean disableTls = PixelGramConfig.wsProxyDisableTls && isCfMirror;
        return (disableTls ? "ws://" : "wss://") + host + ":" + (disableTls ? 80 : 443) + "/apiws";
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

    private static final class MsgSplitter {
        private static final int MAX_BUFFER_BYTES = 1024 * 1024;
        private static final int MAX_PACKET_BYTES = 16 * 1024 * 1024;
        private final long proto;
        private final ByteArrayOutputStream cipherBuf = new ByteArrayOutputStream();
        private final ByteArrayOutputStream plainBuf = new ByteArrayOutputStream();
        private boolean disabled = false;

        MsgSplitter(long proto) {
            this.proto = proto;
        }

        List<byte[]> split(byte[] cipher, byte[] plain) {
            List<byte[]> parts = new ArrayList<>();
            if (cipher.length == 0) return parts;
            if (disabled) {
                parts.add(cipher);
                return parts;
            }
            if (cipherBuf.size() + cipher.length > MAX_BUFFER_BYTES) {
                byte[] existing = cipherBuf.toByteArray();
                cipherBuf.reset();
                plainBuf.reset();
                if (existing.length > 0) parts.add(existing);
                parts.add(cipher);
                disabled = true;
                return parts;
            }
            cipherBuf.write(cipher, 0, cipher.length);
            plainBuf.write(plain, 0, plain.length);

            byte[] cAll = cipherBuf.toByteArray();
            byte[] pAll = plainBuf.toByteArray();
            int offset = 0;
            int len = cAll.length;

            while (offset < len) {
                int pktLen = nextPacketLen(pAll, offset, len - offset);
                if (pktLen < 0) break;
                if (pktLen == 0) {
                    parts.add(Arrays.copyOfRange(cAll, offset, len));
                    offset = len;
                    disabled = true;
                    break;
                }
                parts.add(Arrays.copyOfRange(cAll, offset, offset + pktLen));
                offset += pktLen;
            }

            if (offset > 0) {
                cipherBuf.reset();
                plainBuf.reset();
                if (offset < len) {
                    cipherBuf.write(cAll, offset, len - offset);
                    plainBuf.write(pAll, offset, len - offset);
                }
            }
            return parts;
        }

        private int nextPacketLen(byte[] plain, int offset, int avail) {
            if (avail <= 0) return -1;
            if (proto == 0xEFEFEFEFL) {
                int first = plain[offset] & 0xFF;
                int headerLen;
                int payloadLen;
                if (first == 0x7F || first == 0xFF) {
                    if (avail < 4) return -1;
                    int raw = (plain[offset + 1] & 0xFF)
                            | ((plain[offset + 2] & 0xFF) << 8)
                            | ((plain[offset + 3] & 0xFF) << 16);
                    payloadLen = raw * 4;
                    headerLen = 4;
                } else {
                    payloadLen = (first & 0x7F) * 4;
                    headerLen = 1;
                }
                if (payloadLen <= 0 || payloadLen > MAX_PACKET_BYTES) return 0;
                return avail < headerLen + payloadLen ? -1 : headerLen + payloadLen;
            }
            if (proto == 0xEEEEEEEEL || proto == 0xDDDDDDDDL) {
                if (avail < 4) return -1;
                long raw = ByteBuffer.wrap(plain, offset, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL;
                long payloadLen = raw & 0x7FFFFFFFL;
                if (payloadLen <= 0 || payloadLen > MAX_PACKET_BYTES) return 0;
                return avail < 4 + payloadLen ? -1 : 4 + (int) payloadLen;
            }
            return 0;
        }
    }

    private static final class Session implements Runnable {
        private final long id = SESSION_COUNTER.incrementAndGet();
        private final Socket client;
        private OutputStream clientOut;
        private volatile WebSocket webSocket;
        private volatile boolean wsConnected = false;
        private volatile boolean receivedServerData = false;
        private volatile boolean closed = false;
        private final AtomicInteger mirrorAttempts = new AtomicInteger(0);
        private final int startMirror = lastWorkingMirror;
        private int currentMirrorIdx = lastWorkingMirror;
        private static final int MAX_UNACKED_BYTES = 512 * 1024;
        private final List<byte[]> unackedPlainFrames = new ArrayList<>();
        private int unackedBytes = 0;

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

        @Override
        public void run() {
            try {
                client.setTcpNoDelay(true);
                client.setSoTimeout(10_000);
                InputStream in = client.getInputStream();
                clientOut = client.getOutputStream();

                byte[] handshake = new byte[64];
                int readTotal = 0;
                while (readTotal < 64) {
                    int n = in.read(handshake, readTotal, 64 - readTotal);
                    if (n < 0) {
                        close();
                        return;
                    }
                    readTotal += n;
                }
                client.setSoTimeout(120_000);

                byte[] prekey = Arrays.copyOfRange(handshake, 8, 40);
                byte[] iv = Arrays.copyOfRange(handshake, 40, 56);
                byte[] secretBytes = hexToBytes(PixelGramConfig.ensureSecret());

                byte[] cltDecKey = sha256(prekey, secretBytes);
                cltDec = createCtrCipher(cltDecKey, iv);
                byte[] decrypted = cltDec.update(handshake);

                protoTag = ByteBuffer.wrap(decrypted, 56, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL;
                dcIdx = ByteBuffer.wrap(decrypted, 60, 2).order(ByteOrder.LITTLE_ENDIAN).getShort();
                if (protoTag != 0xDDDDDDDDL && protoTag != 0xEEEEEEEEL && protoTag != 0xEFEFEFEFL) {
                    close();
                    return;
                }

                targetDc = (dcIdx != 0) ? Math.abs((int) dcIdx) : 2;
                if (targetDc < 1 || targetDc > 5) targetDc = 2;

                byte[] reversedClt = reverseSlice(handshake, 8, 48);
                byte[] cltEncKey = sha256(Arrays.copyOfRange(reversedClt, 0, 32), secretBytes);
                cltEnc = createCtrCipher(cltEncKey, Arrays.copyOfRange(reversedClt, 32, 48));

                generateRelayInit(protoTag, dcIdx);
                plainSplitter = new MsgSplitter(protoTag);
                connectWebSocket();

                byte[] buf = new byte[16384];
                while (!closed) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    if (n == 0) continue;

                    byte[] chunk = Arrays.copyOf(buf, n);
                    byte[] plain = cltDec.update(chunk);
                    List<byte[]> plainParts = plainSplitter.split(plain, plain);
                    synchronized (unackedPlainFrames) {
                        for (byte[] p : plainParts) {
                            if (!receivedServerData) {
                                if (unackedBytes + p.length > MAX_UNACKED_BYTES) {
                                    close();
                                    return;
                                }
                                unackedPlainFrames.add(p);
                                unackedBytes += p.length;
                            }
                            WebSocket ws = webSocket;
                            if (wsConnected && ws != null && ws.isOpen()) {
                                byte[] encPart = relayEnc.update(p);
                                ws.sendBinary(encPart);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                close();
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

        private void connectWebSocket() {
            if (closed) return;
            if (!ApplicationLoader.isNetworkOnline()) {
                close();
                return;
            }
            int totalMirrors = Math.max(1, CF_DOMAINS.length);
            int idx = (startMirror + mirrorAttempts.get()) % totalMirrors;
            currentMirrorIdx = idx;
            String url = getWsUrl(targetDc, idx);
            int baseTimeout = Math.max(2000, Math.min(6000, PixelGramConfig.wsProxyConnectTimeoutMs));
            int timeoutMs = mirrorAttempts.get() == 0 ? Math.min(3500, baseTimeout) : baseTimeout;
            try {
                WebSocket ws = new WebSocketFactory()
                        .setConnectionTimeout(timeoutMs)
                        .createSocket(url)
                        .addProtocol("binary");

                ws.addListener(new WebSocketAdapter() {
                    @Override
                    public void onConnected(WebSocket websocket, Map<String, List<String>> headers) {
                        if (closed || websocket != webSocket) {
                            websocket.disconnect();
                            return;
                        }
                        synchronized (unackedPlainFrames) {
                            try {
                                wsConnected = true;
                                websocket.sendBinary(relayInit);
                                for (byte[] plainPart : unackedPlainFrames) {
                                    websocket.sendBinary(relayEnc.update(plainPart));
                                }
                            } catch (Throwable t) {
                                handleWsFailure(websocket);
                            }
                        }
                    }

                    @Override
                    public void onBinaryMessage(WebSocket websocket, byte[] binary) {
                        if (closed || websocket != webSocket || binary == null || binary.length == 0) return;
                        try {
                            if (!receivedServerData) {
                                synchronized (unackedPlainFrames) {
                                    receivedServerData = true;
                                    lastWorkingMirror = currentMirrorIdx;
                                    unackedPlainFrames.clear();
                                    unackedBytes = 0;
                                }
                            }
                            byte[] plain = relayDec.update(binary);
                            byte[] outData = cltEnc.update(plain);
                            OutputStream out = clientOut;
                            if (out != null) {
                                synchronized (out) {
                                    out.write(outData);
                                    out.flush();
                                }
                            }
                        } catch (Throwable ignored) {
                            close();
                        }
                    }

                    @Override
                    public void onDisconnected(WebSocket websocket, WebSocketFrame serverCloseFrame, WebSocketFrame clientCloseFrame, boolean closedByServer) {
                        handleWsFailure(websocket);
                    }

                    @Override
                    public void onError(WebSocket websocket, WebSocketException cause) {
                        handleWsFailure(websocket);
                    }
                });
                wsConnected = false;
                webSocket = ws;
                ws.connectAsynchronously();
            } catch (Throwable t) {
                handleWsFailure(null);
            }
        }

        private void handleWsFailure(WebSocket failedWs) {
            if (closed) return;
            if (failedWs != null && failedWs != webSocket) return;
            wsConnected = false;
            if (!ApplicationLoader.isNetworkOnline()) {
                close();
                return;
            }
            int maxAttempts = Math.min(8, CF_DOMAINS.length);
            if (!receivedServerData && mirrorAttempts.incrementAndGet() < maxAttempts) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException ignored) {
                }
                if (closed) return;
                synchronized (unackedPlainFrames) {
                    try {
                        generateRelayInit(protoTag, dcIdx);
                    } catch (Throwable ignored) {
                        close();
                        return;
                    }
                }
                connectWebSocket();
            } else {
                close();
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            ACTIVE_SESSIONS.remove(this);
            WebSocket ws = webSocket;
            webSocket = null;
            if (ws != null) {
                try {
                    ws.disconnect();
                } catch (Throwable ignored) {
                }
            }
            try {
                client.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
